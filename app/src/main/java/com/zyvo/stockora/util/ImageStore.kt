package com.zyvo.stockora.util

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.UUID

object ImageStore {
    fun save(context: Context, uri: Uri): String? = runCatching {
        val dir = File(context.filesDir, "product_images").apply { mkdirs() }
        val file = File(dir, "${UUID.randomUUID()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        } ?: error("Could not read the selected image")
        file.absolutePath
    }.getOrNull()

    fun modelFor(path: String?): Any? {
        if (path.isNullOrBlank()) return null
        return if (path.startsWith("http")) path else File(path)
    }
}
