package dev.ygkali.voicephone.studio.creation.gptsovits

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import dev.ygkali.voicephone.R
import dev.ygkali.voicephone.bridge.OptionControl
import dev.ygkali.voicephone.studio.creation.AdvancedSettingsPanel
import dev.ygkali.voicephone.studio.creation.CreationModel
import dev.ygkali.voicephone.studio.creation.CreationSettings
import dev.ygkali.voicephone.studio.creation.NumericSynthesisSettings
import dev.ygkali.voicephone.studio.creation.SegmentedChoice
import dev.ygkali.voicephone.studio.creation.SheetSection
import dev.ygkali.voicephone.studio.creation.numericOverrides
import dev.ygkali.voicephone.studio.languageName

internal object GptSovitsCreation : CreationModel {
    override val automaticOutputLanguage = "auto"

    override fun hiddenOptions(variant: String?, controls: List<OptionControl>, streaming: Boolean): Set<String> =
        if (variant == "v4" && controls.any { it.name == SAMPLING_STEPS }) emptySet() else setOf(SAMPLING_STEPS)

    @Composable
    override fun Panels(settings: CreationSettings, enabled: Boolean) {
        val languages = settings.languages
        if (languages.isEmpty()) return
        val language = settings.outputLanguage
        val resources = LocalResources.current
        val manual = language != automaticOutputLanguage
        val controls = settings.optionControls
        val tuned = numericOverrides(controls, settings.options)
        val summary = listOfNotNull(
            languageName(resources, language).takeIf { manual },
            resources.getString(R.string.settings_adjusted, tuned).takeIf { tuned > 0 },
        ).joinToString(" · ").ifEmpty { null }
        AdvancedSettingsPanel(settings, summary, enabled, onReset = settings::resetOptionsAndLanguage) {
            controls.firstOrNull { it.name == SAMPLING_STEPS }?.let { steps ->
                SheetSection(stringResource(R.string.settings_acoustic)) {
                    NumericSynthesisSettings(listOf(steps), settings.options, settings::changeOptions)
                }
            }
            SheetSection(stringResource(R.string.output_language)) {
                val choices = listOf(automaticOutputLanguage to stringResource(R.string.output_language_auto)) +
                    languages.map { it to languageName(resources, it) }
                SegmentedChoice(choices, language, onSelect = settings::changeLanguage)
            }
            val shared = controls.filterNot { it.name == SAMPLING_STEPS }
            if (shared.isNotEmpty()) SheetSection(stringResource(R.string.settings_synthesis)) {
                NumericSynthesisSettings(shared, settings.options, settings::changeOptions)
            }
        }
    }

    private const val SAMPLING_STEPS = "samplingSteps"
}
