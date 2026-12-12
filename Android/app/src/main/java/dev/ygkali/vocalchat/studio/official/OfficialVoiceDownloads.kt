package dev.ygkali.vocalchat.studio.official

import android.content.Context
import dev.ygkali.vocalchat.R
import dev.ygkali.vocalchat.core.ModelDownload
import dev.ygkali.vocalchat.core.ModelDownloadFile
import dev.ygkali.vocalchat.core.downloadModelFiles
import dev.ygkali.vocalchat.core.i18n.UiText
import dev.ygkali.vocalchat.core.i18n.userText
import dev.ygkali.vocalchat.core.regularFileAttributes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import java.io.File
import java.util.zip.ZipFile

/** Per-role download state: running percent, the unpacked reference wav names, or an error. */
data class OfficialVoiceDownloadState(
    val percent: Int? = null,
    val references: List<String>? = null,
    val error: UiText? = null,
)

/**
 * Official voice pack downloads (github release voicephone-voices-v1). One role downloads at a
 * time; files land in filesDir/official-voices/<id>/ and references.zip unpacks into references/.
 * Reuses core downloadModelFiles: multi-source, sha256 verified, file-granular resume.
 * Call downloadRole from a scope.launch so cancel() can stop exactly this download.
 */
class OfficialVoiceDownloads(
    context: Context,
    val catalog: OfficialVoiceCatalog = OfficialVoiceCatalog.load(context),
) {
    private val appContext = context.applicationContext
    private val root get() = File(appContext.filesDir, OfficialVoiceCatalog.DOWNLOAD_ROOT)

    private val queue = Mutex()
    private var activeJob: Job? = null
    private var activeRole: String? = null

    private val _states = MutableStateFlow(emptyMap<String, OfficialVoiceDownloadState>())
    val states: StateFlow<Map<String, OfficialVoiceDownloadState>> = _states.asStateFlow()

    fun state(roleId: String) = _states.value[roleId]

    fun roleDirectory(roleId: String) = File(root, roleId)
    fun referenceDirectory(roleId: String) = File(roleDirectory(roleId), OfficialVoiceCatalog.REFERENCES_DIRECTORY)

    /** Reference wav names on disk, or an empty list when the role is not unpacked. */
    fun referenceNames(roleId: String) =
        referenceDirectory(roleId).listFiles { file: File -> file.isFile && file.name.endsWith(".wav", ignoreCase = true) }
            ?.map { it.name }?.sorted().orEmpty()

    /** Roles whose weights and references are fully on disk (for the "downloaded" UI badge). */
    fun installedRoles(): Set<String> = catalog.roles.filter { isInstalled(it) }.map { it.id }.toSet()

    fun isInstalled(roleId: String): Boolean = catalog.role(roleId)?.let(::isInstalled) == true

    private fun isInstalled(role: OfficialVoiceRole): Boolean {
        val target = roleDirectory(role.id)
        return role.assets.all { File(target, it.file).isInstalled(it.download()) } &&
            referenceNames(role.id).isNotEmpty()
    }

    private fun File.isInstalled(source: ModelDownload) = regularFileAttributes()?.size() == source.bytes

    /** Downloads one role to completion. Suspends until finished; safe to call again to repair. */
    suspend fun downloadRole(roleId: String) {
        val role = requireNotNull(catalog.role(roleId)) { "Unknown official voice role: $roleId" }
        val job = coroutineContext.job
        queue.withLock {
            if (isInstalled(role)) {
                _states.update { it + (roleId to OfficialVoiceDownloadState(references = referenceNames(roleId))) }
                return
            }
            activeJob = job
            activeRole = roleId
            _states.update { it + (roleId to OfficialVoiceDownloadState(percent = 0)) }
            try {
                val references = withContext(Dispatchers.IO) { install(role, job) }
                _states.update { it + (roleId to OfficialVoiceDownloadState(references = references)) }
            } catch (failure: CancellationException) {
                _states.update { it - roleId }
                throw failure
            } catch (failure: Exception) {
                val error = failure.userText() ?: UiText(R.string.download_failed)
                _states.update { it + (roleId to OfficialVoiceDownloadState(error = error)) }
            } finally {
                activeJob = null
                activeRole = null
                withContext(NonCancellable) { cleanTemporaryFiles(role) }
            }
        }
    }

    /** Stops the active download (optionally only a given role). Partial files resume on retry. */
    fun cancel(roleId: String? = null) {
        val job = activeJob ?: return
        if (roleId == null || activeRole == roleId) job.cancel(CancellationException("official voice download cancelled"))
    }

    private suspend fun install(role: OfficialVoiceRole, job: Job): List<String> {
        val target = roleDirectory(role.id).canonicalFile
        check(target.isDirectory || target.mkdirs()) { "Could not create ${target.path}" }
        val files = role.assets.map { asset ->
            ModelDownloadFile(asset.download(), File(target, asset.file))
        }
        val missing = files.filterNot { it.target.isInstalled(it.source) }
        try {
            downloadModelFiles(missing, checkCancelled = { job.ensureActive() }) { _, _, percent ->
                _states.update { current ->
                    current + (role.id to (current[role.id]?.copy(percent = percent) ?: OfficialVoiceDownloadState(percent = percent)))
                }
            }
            val zip = role.referencesZip ?: return emptyList()
            return unpackReferences(File(target, zip.file), role.id)
        } finally {
            missing.forEach { (_, file) -> File(file.parentFile, ".${file.name}.download").delete() }
        }
    }

    private fun unpackReferences(zip: File, roleId: String): List<String> {
        val directory = referenceDirectory(roleId)
        check(directory.isDirectory || directory.mkdirs()) { "Could not create ${directory.path}" }
        val canonical = directory.canonicalPath + File.separator
        ZipFile(zip).use { archive ->
            val entries = archive.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                val output = File(directory, entry.name)
                check(output.canonicalPath.startsWith(canonical)) { "Unsafe archive entry: ${entry.name}" }
                output.parentFile?.mkdirs()
                archive.getInputStream(entry).use { input -> output.outputStream().use(input::copyTo) }
            }
        }
        return referenceNames(roleId)
    }

    private fun cleanTemporaryFiles(role: OfficialVoiceRole) {
        val target = roleDirectory(role.id)
        role.assets.forEach { asset ->
            val file = File(target, asset.file)
            File(file.parentFile, ".${file.name}.download").delete()
        }
    }
}
