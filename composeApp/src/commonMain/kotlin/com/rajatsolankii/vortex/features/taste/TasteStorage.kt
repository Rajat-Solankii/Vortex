package com.rajatsolankii.vortex.features.taste

/** Raw key/value storage for setup and taste state. Keys are scoped by the caller. */
internal expect object TasteStorage {
    fun load(key: String): String?
    fun save(key: String, value: String?)
}
