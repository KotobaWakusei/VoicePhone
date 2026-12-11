package dev.ygkali.vocalchat

fun interface BackendServiceListener {
    fun onStateChanged(state: BackendServiceState)
}
