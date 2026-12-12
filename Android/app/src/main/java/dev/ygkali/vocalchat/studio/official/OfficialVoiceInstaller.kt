package dev.ygkali.vocalchat.studio.official

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import androidx.core.content.ContextCompat
import dev.ygkali.vocalchat.ImportedVoice
import dev.ygkali.vocalchat.VoiceBoxBackendService
import dev.ygkali.vocalchat.VoiceCheckpointSource
import dev.ygkali.vocalchat.bridge.ModelRef
import dev.ygkali.vocalchat.bridge.ReferenceExample
import dev.ygkali.vocalchat.core.i18n.UiText
import dev.ygkali.vocalchat.core.i18n.userText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Variant every official voice pack targets (matches official-models.json / v2ProPlus pipeline). */
private const val OFFICIAL_VARIANT = "v2ProPlus"

/** Merged download+import progress for one official role, surfaced to the settings UI. */
data class OfficialVoiceInstallState(
    val phase: OfficialVoiceInstaller.Phase? = null,
    val percent: Int? = null,
    val message: UiText? = null,
    val error: UiText? = null,
)

/**
 * M6 official voices: download (OfficialVoiceDownloads, 0-70%) then import the unpacked weights +
 * prompt reference through VoiceBoxBackendService.importVoiceCheckpoint (70-100%). The pipeline
 * runs on an internal scope so leaving the settings page does not cancel a running install; the
 * page only observes [states] and calls [cancel]. Already-installed roles short-circuit to
 * success (idempotent); force=true re-imports over the existing character id (覆盖式).
 */
class OfficialVoiceInstaller(
    context: Context,
    private val downloads: OfficialVoiceDownloads = OfficialVoiceDownloads(context),
) {
    enum class Phase { DOWNLOAD, IMPORT }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _states = MutableStateFlow(emptyMap<String, OfficialVoiceInstallState>())
    val states: StateFlow<Map<String, OfficialVoiceInstallState>> = _states.asStateFlow()

    private val jobs = HashMap<String, Job>()
    private val results = HashMap<String, CompletableDeferred<Result<ImportedVoice>>>()
    private val connections = ArrayList<ServiceConnection>()

    /** Fired once per successful import; the page wires StudioViewModel.refreshResources() here. */
    var onInstalled: (() -> Unit)? = null

    val catalog get() = downloads.catalog

    fun installedRoles(): Set<String> = downloads.installedRoles()

    fun isInstalled(roleId: String): Boolean = downloads.isInstalled(roleId)

    fun state(roleId: String): OfficialVoiceInstallState? = _states.value[roleId]

    /**
     * Downloads then imports one official role; suspends until the import settles. Concurrent
     * calls for the same role join the running pipeline; an already-installed role returns
     * success immediately unless [force] re-runs the import (覆盖式重新导入).
     */
    suspend fun installRole(roleId: String, force: Boolean = false): Result<ImportedVoice> {
        val deferred = synchronized(this) {
            results.getOrPut(roleId) {
                val pending = CompletableDeferred<Result<ImportedVoice>>()
                jobs[roleId] = scope.launch { runInstall(roleId, force, pending) }
                pending
            }
        }
        return deferred.await()
    }

    /** Stops a running install: a real cancel during download; the service import keeps running. */
    fun cancel(roleId: String? = null) {
        downloads.cancel(roleId)
        val targets = synchronized(this) { jobs.keys.filter { roleId == null || it == roleId }.toList() }
        targets.forEach { id -> jobs[id]?.cancel(CancellationException("official voice install cancelled")) }
    }

    private suspend fun runInstall(
        roleId: String,
        force: Boolean,
        deferred: CompletableDeferred<Result<ImportedVoice>>,
    ) {
        val role = downloads.catalog.role(roleId)
        if (role == null) {
            deferred.complete(Result.failure(IllegalArgumentException("Unknown official voice role: $roleId")))
            return
        }
        try {
            if (!force && downloads.isInstalled(roleId)) {
                clearState(roleId)
                deferred.complete(Result.success(ImportedVoice(ModelRef("gptsovits", OFFICIAL_VARIANT, roleId), role.displayName)))
                return
            }
            setState(roleId, OfficialVoiceInstallState(Phase.DOWNLOAD, 0))
            val mirror = scope.launch { mirrorDownloadPercent(roleId) }
            try {
                downloads.downloadRole(roleId) // suspends to completion; failures land in downloads.states
            } finally {
                mirror.cancel()
            }
            val downloadState = downloads.state(roleId)
            val downloadFailure = downloadState?.error
                ?: if (downloads.referenceNames(roleId).isEmpty()) UiText.literal("参考音频缺失，请重新下载") else null
            if (downloadFailure != null) {
                fail(roleId, deferred, downloadFailure)
                return
            }
            setState(roleId, OfficialVoiceInstallState(Phase.IMPORT, 70))
            import(roleId, role, deferred)
        } catch (timeout: TimeoutCancellationException) {
            fail(roleId, deferred, UiText.literal("连接语音引擎超时，请稍后重试"))
        } catch (cancelled: CancellationException) {
            _states.update { it + (roleId to OfficialVoiceInstallState(error = UiText.literal("已取消"))) }
            deferred.complete(Result.failure(IllegalStateException("official voice install cancelled")))
        } catch (failure: Exception) {
            fail(roleId, deferred, failure.userText()
                ?: UiText.literal("安装失败：${failure.message?.take(120) ?: failure.javaClass.simpleName}"))
        } finally {
            synchronized(this) {
                jobs.remove(roleId)
                results.remove(roleId)
            }
            unbindAll()
        }
    }

    /** Mirrors OfficialVoiceDownloads percent (0-100) into the merged install percent (0-70). */
    private suspend fun mirrorDownloadPercent(roleId: String) {
        downloads.states.collect { byRole ->
            val percent = byRole[roleId]?.percent ?: return@collect
            _states.update { current ->
                val existing = current[roleId] ?: return@update current
                if (existing.phase != Phase.DOWNLOAD) return@update current
                current + (roleId to existing.copy(percent = percent.coerceIn(0, 100) * 70 / 100))
            }
        }
    }

    /** Feeds the unpacked weights + prompt reference to the backend service's import worker. */
    private suspend fun import(
        roleId: String,
        role: OfficialVoiceRole,
        deferred: CompletableDeferred<Result<ImportedVoice>>,
    ) {
        val gpt = role.assets.firstOrNull { it.file.endsWith(".ckpt") }
            ?: return fail(roleId, deferred, UiText.literal("音色包缺少 GPT 权重，请重新下载"))
        val sovits = role.assets.firstOrNull { it.file.endsWith(".pth") }
            ?: return fail(roleId, deferred, UiText.literal("音色包缺少 SoVITS 权重，请重新下载"))
        val meta = role.reference
            ?: return fail(roleId, deferred, UiText.literal("音色包缺少参考音频台词，请更新应用后重试"))
        val directory = downloads.roleDirectory(roleId)
        val gptFile = File(directory, gpt.file)
        val sovitsFile = File(directory, sovits.file)
        val promptFile = File(downloads.referenceDirectory(roleId), meta.zipEntry)
        if (!gptFile.isFile || !sovitsFile.isFile || !promptFile.isFile) {
            return fail(roleId, deferred, UiText.literal("音色包文件缺失，请重新下载"))
        }
        val service = connectService()
        val source = VoiceCheckpointSource.GptSoVits(
            gpt = Uri.fromFile(gptFile),
            sovits = Uri.fromFile(sovitsFile),
            reference = ReferenceExample(promptFile, meta.transcript, meta.language),
            replace = null,
            gptFilename = gpt.file,
            sovitsFilename = sovits.file,
            install = ModelRef("gptsovits", OFFICIAL_VARIANT, roleId),
            architectureHint = OFFICIAL_VARIANT,
        )
        val outcome = CompletableDeferred<Result<ImportedVoice>>()
        var attempt = 0
        while (true) {
            val accepted = service.importVoiceCheckpoint(
                role.displayName,
                source,
                onProgress = { message, percent ->
                    _states.update { current ->
                        val existing = current[roleId] ?: return@update current
                        val merged = percent?.let { 70 + it.coerceIn(0, 100) * 30 / 100 } ?: existing.percent
                        current + (roleId to existing.copy(phase = Phase.IMPORT, percent = merged, message = message, error = null))
                    }
                },
                onComplete = { result -> outcome.complete(result) },
            )
            if (accepted) break
            attempt += 1
            if (attempt >= BUSY_RETRIES) {
                return fail(roleId, deferred, UiText.literal("导入引擎忙，请稍后重试"))
            }
            _states.update { current ->
                val existing = current[roleId] ?: return@update current
                current + (roleId to existing.copy(message = UiText.literal("导入引擎忙，稍候自动重试")))
            }
            delay(BUSY_RETRY_DELAY_MS)
        }
        val result = outcome.await()
        result.onSuccess {
            clearState(roleId)
            onInstalled?.invoke()
        }.onFailure { failure ->
            fail(roleId, deferred, failure.userText()
                ?: UiText.literal("导入失败：${failure.message?.take(120) ?: failure.javaClass.simpleName}"))
            return
        }
        deferred.complete(result)
    }

    /** Binds the backend service (starting its foreground instance first) and waits for connection. */
    private suspend fun connectService(): VoiceBoxBackendService = withTimeout(CONNECT_TIMEOUT_MS) {
        suspendCancellableCoroutine { continuation ->
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    val service = (binder as VoiceBoxBackendService.LocalBinder).getService()
                    if (continuation.isActive) continuation.resume(service)
                }

                override fun onServiceDisconnected(name: ComponentName?) = Unit
            }
            val intent = VoiceBoxBackendService.serviceIntent(appContext)
            ContextCompat.startForegroundService(appContext, intent)
            val bound = appContext.bindService(intent, connection, Context.BIND_AUTO_CREATE)
            if (bound) {
                synchronized(this@OfficialVoiceInstaller) { connections += connection }
            } else if (continuation.isActive) {
                continuation.resumeWithException(IllegalStateException("无法绑定语音引擎服务"))
            }
        }
    }

    private fun unbindAll() {
        val stale = synchronized(this) { connections.toList().also { connections.clear() } }
        stale.forEach { runCatching { appContext.unbindService(it) } }
    }

    private fun setState(roleId: String, state: OfficialVoiceInstallState) {
        _states.update { it + (roleId to state) }
    }

    private fun clearState(roleId: String) {
        _states.update { it - roleId }
    }

    private fun fail(roleId: String, deferred: CompletableDeferred<Result<ImportedVoice>>, error: UiText) {
        _states.update { it + (roleId to OfficialVoiceInstallState(error = error)) }
        deferred.complete(Result.failure(IllegalStateException(error.resolve(appContext.resources))))
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000L
        const val BUSY_RETRY_DELAY_MS = 3_000L
        const val BUSY_RETRIES = 3
    }
}
