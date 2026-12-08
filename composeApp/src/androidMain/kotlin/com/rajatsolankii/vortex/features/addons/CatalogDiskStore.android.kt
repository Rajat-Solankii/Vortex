package com.rajatsolankii.vortex.features.addons

import android.content.Context
import java.io.File

internal actual object CatalogDiskStore {
    private var dir: File? = null

    fun initialize(context: Context) {
        dir = File(context.filesDir, "catalog_cache").apply { mkdirs() }
    }

    actual fun read(name: String): String? =
        dir?.let { File(it, name) }?.takeIf { it.exists() }?.readText()

    actual fun write(name: String, value: String) {
        val folder = dir ?: return
        val tmp = File(folder, "$name.tmp")
        tmp.writeText(value)
        tmp.renameTo(File(folder, name))
    }
}
