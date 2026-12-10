package dev.ygkali.voicephone.bridge

enum class ExecutionBackend(val label: String) {
    CPU("CPU"),
    WEBGPU("CPU + GPU"),
}
