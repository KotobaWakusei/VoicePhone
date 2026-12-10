package dev.ygkali.voicephone.studio

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.ygkali.voicephone.AppSettingsRepository.ThemeMode
import dev.ygkali.voicephone.AppSettingsRepository.AsrProvider
import dev.ygkali.voicephone.AppSettingsRepository.AsrLocalType
import dev.ygkali.voicephone.R
import dev.ygkali.voicephone.core.DeviceFacts
import dev.ygkali.voicephone.core.i18n.UiText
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
                    vm::setGpu, enabled = !vm.busy)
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
                    detail = deviceDetail.ifEmpty { null })
            }
            SettingsGroup(stringResource(R.string.settings_local_service)) {
                SettingsSwitch(stringResource(R.string.local_api), vm.apiEnabled, vm::setApi,
                    detail = if (vm.apiEnabled) stringResource(R.string.local_api_description) else null)
                if (vm.apiEnabled) {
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
            SettingsGroup(stringResource(R.string.llm_api)) {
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
            SettingsGroup(stringResource(R.string.llm_api)) {
                CallAssistantSection(vm)
            }
        }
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

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        SectionLabel(title)
        StudioCard(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun ThemeSetting(theme: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { expanded = true }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.appearance), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Box {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(theme.label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(Icons.Default.ArrowDropDown, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded, { expanded = false }, shape = MaterialTheme.shapes.medium) {
                ThemeMode.entries.forEach { mode ->
                    DropdownMenuItem(text = { Text(stringResource(mode.label)) }, onClick = {
                        expanded = false
                        onSelect(mode)
                    }, modifier = Modifier.semantics { selected = theme == mode },
                        trailingIcon = { if (theme == mode) Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) })
                }
            }
        }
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
