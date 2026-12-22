package dev.fileagent.desktop

import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.JFileChooser
import javax.swing.UIManager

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
