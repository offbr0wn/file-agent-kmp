package dev.fileagent.app.data

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Saves [text] next to this file first, then swaps it in. Writing straight into the file empties it
 * before the new text is in, so a full phone, or the app closing right then, would lose what was saved before.
 */
fun File.writeWhole(text: String) {
    val next = File(parentFile, "$name.new")
    try {
        next.writeText(text)
        Files.move(next.toPath(), toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } finally {
        next.delete()
    }
}
