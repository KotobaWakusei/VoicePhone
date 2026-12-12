package dev.ygkali.vocalchat.studio

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.ygkali.vocalchat.AppSettingsRepository.ThemeMode
import dev.ygkali.vocalchat.AppSettingsRepository.AsrProvider
import dev.ygkali.vocalchat.AppSettingsRepository.AsrLocalType
import dev.ygkali.vocalchat.R
import dev.ygkali.vocalchat.core.DeviceFacts
import dev.ygkali.vocalchat.core.i18n.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsPage(vm: StudioViewModel, openAbout: () -> Unit, openProject: () -> Unit,
    openStorage: () -> Unit, modifier: Modifier) {
    val resources = LocalResources.current
    Column(modifier.fillMaxHeight()) {
        PageHeader(stringResource(R.string.settings))
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)) {
            SettingsGroup(stringResource(R.string.settings_general)) {
                ThemeSetting(vm.theme, vm::changeTheme)
                Row(Modifier.fillMaxWidth().clickable(onClick = openStorage).heightIn(min = 56.dp)
                    .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.storage_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable(onClick = openAbout).heightIn(min = 56.dp).padding(start = 16.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.about), style = MaterialTheme.typography.titleMedium)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StarInvitation(openProject, Modifier.widthIn(max = 176.dp))
                }
            }
            SettingsGroup(stringResource(R.string.settings_acceleration)) {
                SettingsSwitch(stringResource(R.string.gpu_acceleration), vm.gpuEnabled,
                    vm::setGpu, enabled = !vm.busy,
                    detail = stringResource(R.string.gpu_acceleration_support))
                val context = LocalContext.current
                val device = remember(context) { DeviceFacts.read(context) }
                val hexagon by produceState<Int?>(null) {
                    value = withContext(Dispatchers.IO) { DeviceFacts.hexagonArch }
                }
                val npuStatus = hexagon?.let { architecture ->
                    stringResource(if (architecture > 0) R.string.npu_device_detected else R.string.npu_device_unconfirmed)
                }
                val platform = listOf(device.soc, device.model).firstOrNull {
                    it.isNotBlank() && !it.equals(Build.UNKNOWN, ignoreCase = true)
                }
                val architecture = hexagon?.takeIf { it > 0 }?.let { stringResource(R.string.npu_hexagon_version, it) }
                val deviceDetail = listOfNotNull(npuStatus, platform, architecture).joinToString(" · ")
                SettingsSwitch(stringResource(R.string.device_acceleration), vm.deviceAccelerationEnabled,
                    vm::setDeviceAcceleration, enabled = vm.canUseDeviceAcceleration && !vm.busy,
                    detail = listOf(stringResource(R.string.device_acceleration_support), deviceDetail)
                        .filter { it.isNotBlank() }.joinToString("\n"))
            }
            SettingsGroup(stringResource(R.string.settings_local_service)) {
                SettingsSwitch(stringResource(R.string.local_api), vm.apiEnabled, vm::setApi,
                    detail = stringResource(R.string.local_api_support))
                AdvancedPortSection(vm)
            }
            SettingsGroup(stringResource(R.string.llm_api)) {
                GroupDescription(stringResource(R.string.llm_api_description))
                OutlinedTextField(vm.llmApiUrl, vm::editLlmApiUrl,
                    label = { Text(stringResource(R.string.llm_url)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                OutlinedTextField(vm.llmApiKey, vm::editLlmApiKey,
                    label = { Text(stringResource(R.string.llm_key)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                OutlinedTextField(vm.llmModel, vm::editLlmModel,
                    label = { Text(stringResource(R.string.llm_model)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { vm.saveLlmSettings(); vm.testLlmEndpoint() },
                        enabled = !vm.llmTestBusy) {
                        if (vm.llmTestBusy) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text(stringResource(R.string.llm_test))
                        }
                    }
                    vm.llmTestResult?.let { result ->
                        Text(result.resolve(resources), style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f))
                    }
                }
            }
            SettingsGroup(stringResource(R.string.asr_settings)) {
                GroupDescription(stringResource(R.string.asr_provider_description))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = vm.asrProvider == AsrProvider.LOCAL,
                        onClick = { vm.changeAsrProvider(AsrProvider.LOCAL) },
                        label = { Text(stringResource(R.string.asr_provider_local)) })
                    FilterChip(selected = vm.asrProvider == AsrProvider.CLOUD,
                        onClick = { vm.changeAsrProvider(AsrProvider.CLOUD) },
                        label = { Text(stringResource(R.string.asr_provider_cloud)) })
                }
                if (vm.asrProvider == AsrProvider.LOCAL) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = vm.asrLocalType == AsrLocalType.STREAMING,
                            onClick = { vm.changeAsrLocalType(AsrLocalType.STREAMING) },
                            label = { Text(stringResource(R.string.asr_local_streaming)) })
                        FilterChip(selected = vm.asrLocalType == AsrLocalType.SENSEVOICE,
                            onClick = { vm.changeAsrLocalType(AsrLocalType.SENSEVOICE) },
                            label = { Text(stringResource(R.string.asr_local_sensevoice)) })
                    }
                    OutlinedTextField(vm.asrLocalModelDir, vm::editAsrLocalModelDir,
                        label = { Text(stringResource(R.string.asr_local_model_dir)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp))
                    OutlinedTextField(vm.asrTokensPath, vm::editAsrTokensPath,
                        label = { Text(stringResource(R.string.asr_tokens_path)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                } else {
                    OutlinedTextField(vm.asrCloudUrl, vm::editAsrCloudUrl,
                        label = { Text(stringResource(R.string.asr_cloud_url)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp))
                    OutlinedTextField(vm.asrCloudKey, vm::editAsrCloudKey,
                        label = { Text(stringResource(R.string.llm_key)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                    OutlinedTextField(vm.asrCloudModel, vm::editAsrCloudModel,
                        label = { Text(stringResource(R.string.asr_cloud_model)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                }
                TextButton(onClick = vm::saveAsrSettings,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) {
                    Text(stringResource(R.string.asr_save))
                }
            }
            SettingsGroup(stringResource(R.string.call_assistant)) {
                GroupDescription(stringResource(R.string.call_assistant_description))
                CallAssistantSection(vm)
            }
        }
    }
}

/** 卡片顶部的「人话」说明：这条设置组是干什么的。 */
@Composable
private fun GroupDescription(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp))
}

/** 本地 API 端口这类高级项：默认收起，点「高级」展开。 */
@Composable
private fun AdvancedPortSection(vm: StudioViewModel) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val resources = LocalResources.current
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, label = "advanced_chevron")
    Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.heightIn(min = 48.dp)
        .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.settings_advanced), Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(Icons.Default.ArrowDropDown, null,
            Modifier.size(20.dp).rotate(chevron),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()) {
        OutlinedTextField(vm.apiPort, vm::editPort, label = { Text(stringResource(R.string.port)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = vm.apiPortError != null,
            trailingIcon = {
                IconButton(onClick = vm::applyPort) {
                    Icon(Icons.Default.Check, stringResource(R.string.save_port), Modifier.size(20.dp))
                }
            },
            supportingText = vm.apiPortError?.let { error -> ({
                DismissErrorAfterTimeout(error, vm::clearPortError)
                Text(error.resolve(resources))
            }) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp))
    }
}

@Composable
private fun CallAssistantSection(vm: StudioViewModel) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> vm.onMicPermissionResult(granted) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (vm.callActive) {
                    vm.stopCall()
                } else {
                    vm.saveLlmSettings(); vm.saveAsrSettings()
                    if (vm.asrProvider == AsrProvider.LOCAL &&
                        ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        permission.launch(android.Manifest.permission.RECORD_AUDIO)
                    } else {
                        vm.startCall()
                    }
                }
            }) {
                Text(stringResource(if (vm.callActive) R.string.call_stop else R.string.call_start))
            }
            Text(vm.callState?.resolve(resources).orEmpty(),
                style = MaterialTheme.typography.bodyMedium)
        }
        vm.callLastReply?.let { reply ->
            Text(reply, style = MaterialTheme.typography.bodySmall, maxLines = 4)
        }
    }
}

private val ThemeMode.label get() = when (this) {
    ThemeMode.SYSTEM -> R.string.theme_system
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
}

/** 主题预览色点：跟随系统=明暗渐变，浅/深=对应底色。 */
@Composable
private fun ThemeDot(mode: ThemeMode) {
    val light = Color(0xFFFFFBFE)
    val dark = Color(0xFF313033)
    val base = Modifier.size(16.dp).clip(CircleShape).border(
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
    when (mode) {
        ThemeMode.SYSTEM -> Box(base.background(Brush.horizontalGradient(listOf(light, dark))))
        ThemeMode.LIGHT -> Box(base.background(light))
        ThemeMode.DARK -> Box(base.background(dark))
    }
}

/** 主题从下拉改为三选一分段控件，每个选项带预览色点。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeSetting(theme: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.appearance), style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ThemeMode.entries.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = theme == mode,
                    onClick = { onSelect(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = ThemeMode.entries.size),
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ThemeDot(mode)
                            Text(stringResource(mode.label), style = MaterialTheme.typography.bodyMedium)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        SectionLabel(title)
        StudioCard(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
internal fun SettingsSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true,
    detail: String? = null, horizontalPadding: Dp = 16.dp) {
    Row(Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
        .heightIn(min = 56.dp).padding(horizontal = horizontalPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
