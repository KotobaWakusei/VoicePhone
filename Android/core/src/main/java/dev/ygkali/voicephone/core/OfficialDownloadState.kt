package dev.ygkali.voicephone.core

import dev.ygkali.voicephone.bridge.ModelRef
import dev.ygkali.voicephone.core.i18n.UiText

data class OfficialDownloadState(val voice: ModelRef? = null, val label: UiText? = null, val percent: Int? = null,
    val running: Boolean = false, val finished: Boolean = false, val error: UiText? = null, val packageId: String? = null,
    val requestId: String? = null, val cancelRequested: Boolean = false)
