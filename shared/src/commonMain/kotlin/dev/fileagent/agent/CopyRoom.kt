package dev.fileagent.agent

import dev.fileagent.fs.FileSystemGateway
import dev.fileagent.fs.join

/** Bytes in the file at [path], or in everything inside a folder. */
internal fun FileSystemGateway.sizeOf(path: String): Long {
    val e = info(path) ?: return 0
    return if (e.isDir) list(path).sumOf { sizeOf(it.path) } else e.sizeBytes
}

/**
 * Bytes a copy of [from] to [to] would write. Files already there with the same name and size are skipped by the
 * copy, so they need no room: a copy that was stopped can be finished without room for all of it again.
 */
internal fun FileSystemGateway.bytesToCopy(from: String, to: String): Long {
    val entry = info(from) ?: return 0
    val there = if (to == from) null else info(to)
    return when {
        there == null || there.isDir != entry.isDir -> sizeOf(from)
        entry.isDir -> {
            // Read once, not once for each file: this can be a NAS.
            val names = list(to).associateBy { it.name }
            list(from).sumOf { child ->
                val same = names[child.name]
                when {
                    same == null -> sizeOf(child.path)
                    child.isDir -> bytesToCopy(child.path, join(to, child.name))
                    !same.isDir && same.sizeBytes == child.sizeBytes -> 0L
                    else -> child.sizeBytes
                }
            }
        }
        there.sizeBytes == entry.sizeBytes -> 0
        else -> entry.sizeBytes
    }
}
