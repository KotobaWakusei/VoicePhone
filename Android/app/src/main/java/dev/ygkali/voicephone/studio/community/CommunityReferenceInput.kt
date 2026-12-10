package dev.ygkali.voicephone.studio.community

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import dev.ygkali.voicephone.R
import dev.ygkali.voicephone.studio.PreviewState
import dev.ygkali.voicephone.studio.ReferencePlayback
import dev.ygkali.voicephone.studio.StudioCard
import dev.ygkali.voicephone.studio.StudioViewModel

@Composable
internal fun CommunityReferenceInput(vm: StudioViewModel, path: String, name: String, durationMs: Long,
    references: CommunityReferences? = null) {
    val resources = LocalResources.current
    val enabled = !vm.busy && !vm.fileBusy
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(resources.getString(R.string.reference_audio), style = MaterialTheme.typography.titleMedium)
        if (references != null && (references.options.size > 1 || references.selected == null)) {
            val options = references.options
            val labels = remember(options) {
                options.map { reference -> reference.transcript.ifBlank { reference.path.substringAfterLast('/') } }
            }
            val selectedIndex = options.indexOfFirst { it == references.selected }
            StudioCard(Modifier.fillMaxWidth()) {
                CommunityChoiceRow(
                    value = labels.getOrNull(selectedIndex) ?: resources.getString(R.string.community_choose_reference),
                    placeholder = selectedIndex == -1,
                    options = labels,
                    selectedIndex = selectedIndex,
                    enabled = enabled,
                    valueMaxLines = 1,
                    separateItems = true,
                    onSelect = { vm.selectCommunityReference(options[it]) },
                )
            }
        }
        if (path.isNotBlank()) {
            ReferencePlayback(vm.preview.takeIf { it.path == path } ?: PreviewState(), name, durationMs,
                enabled, onToggle = { vm.audio.toggle(path) })
        }
        if (vm.fileBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}
