package dev.ygkali.vocalchat.core

import dev.ygkali.vocalchat.bridge.ModelRef
import dev.ygkali.vocalchat.core.i18n.UiText

data class OfficialDownloadState(val voice: ModelRef? = null, val label: UiText? = null, val percent: Int? = null,
    val running: Boolean = false, val finished: Boolean = false, val error: UiText? = null, val packageId: String? = null,
    val requestId: String? = null, val cancelRequested: Boolean = false)
