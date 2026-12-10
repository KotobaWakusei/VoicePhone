package dev.ygkali.voicephone

fun interface BackendServiceListener {
    fun onStateChanged(state: BackendServiceState)
}
