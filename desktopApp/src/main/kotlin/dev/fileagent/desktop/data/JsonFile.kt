package dev.fileagent.desktop.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * One value saved as a small JSON file. Written to the side first and then swapped in, so a
 * crash half way through a save never leaves a broken file.
 */
class JsonFile<T>(private val file: File, private val serializer: KSerializer<T>, private val default: T) {
    fun load(): T = runCatching { json.decodeFromString(serializer, file.readText()) }.getOrDefault(default)

    fun save(value: T) {
        file.parentFile.mkdirs()
        val next = File(file.parentFile, "${file.name}.new")
        next.writeText(json.encodeToString(serializer, value))
        Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
