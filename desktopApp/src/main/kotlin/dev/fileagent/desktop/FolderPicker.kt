package dev.fileagent.desktop

import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.JFileChooser
import javax.swing.UIManager
import javax.swing.filechooser.FileNameExtensionFilter

/** The computer's own "choose a folder" window. Null when the person cancels. */
fun pickFolder(parent: Frame, os: HostOs, title: String): String? {
    if (os == HostOs.Mac) {
        System.setProperty("apple.awt.fileDialogForDirectories", "true")
        try {
            val dialog = FileDialog(parent, title, FileDialog.LOAD)
            dialog.isVisible = true
            return dialog.file?.let { File(dialog.directory, it).path }
        } finally {
            System.setProperty("apple.awt.fileDialogForDirectories", "false")
        }
    }
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    val chooser = JFileChooser().apply {
        dialogTitle = title
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
    }
    return if (chooser.showOpenDialog(parent) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.path else null
}

private val pictureTypes = arrayOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

/** The computer's own "choose a file" window, for pictures. Null when the person cancels. */
fun pickPicture(parent: Frame, os: HostOs, title: String): String? {
    if (os == HostOs.Mac) {
        val dialog = FileDialog(parent, title, FileDialog.LOAD)
        dialog.setFilenameFilter { _, name -> name.substringAfterLast('.').lowercase() in pictureTypes }
        dialog.isVisible = true
        return dialog.file?.let { File(dialog.directory, it).path }
    }
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    val chooser = JFileChooser().apply {
        dialogTitle = title
        fileFilter = FileNameExtensionFilter(pictureTypes.joinToString { "*.$it" }, *pictureTypes)
    }
    return if (chooser.showOpenDialog(parent) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.path else null
}
