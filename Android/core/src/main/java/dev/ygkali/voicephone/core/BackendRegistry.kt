package dev.ygkali.voicephone.core

import dev.ygkali.voicephone.bridge.CharacterModel

class BackendRegistry(val providers: List<InstalledBackend>) {
    private val byId = providers.associateBy { it.id }.also { require(it.size == providers.size) }

    fun provider(id: String) = byId.getValue(id)
    fun provider(model: CharacterModel) = provider(model.ref.backendId)
    fun findReferenceExample(model: CharacterModel) = provider(model).findReferenceExample(model)
}
