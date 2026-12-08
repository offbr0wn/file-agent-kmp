package dev.fileagent.app.data

import java.io.File

/** Files from other apps, for tests: [known] answers describe; copies land in "From other apps". */
class FakeIncomingFiles : IncomingFiles {
    val known = mutableMapOf<String, IncomingFile>()
    val copied = mutableListOf<IncomingFile>()
    val foldersAdded = mutableListOf<String>()
    var failCopies = false

    override fun describe(uris: List<String>) = uris.map { known[it] ?: IncomingFile(it, it.substringAfterLast('/')) }

    override suspend fun viewCopy(file: IncomingFile, onProgress: (Int) -> Unit): File {
        onProgress(50)
        return File("/cache/incoming/${file.name}")
    }

    override fun saveCopies(files: List<IncomingFile>): List<IncomingFile> {
        if (failCopies) error("No room")
        copied += files
        return files.map { IncomingFile("file:///copies/${it.name}", it.name, it.size, "From other apps/${it.name}", IncomingFiles.COPIES_FOLDER) }
    }

    override fun addFolders(files: List<IncomingFile>): List<IncomingFile> = files.map { f ->
        if (f.placePath != null || f.folder == null) {
            f
        } else {
            foldersAdded += f.folder
            f.copy(placePath = "${f.folder.substringAfterLast('/')}/${f.name}")
        }
    }
}
