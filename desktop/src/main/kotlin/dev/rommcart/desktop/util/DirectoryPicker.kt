package dev.rommcart.desktop.util

import java.io.File
import javax.swing.JFileChooser
import javax.swing.SwingUtilities

/** Native folder chooser backed by Swing's JFileChooser (directories only). */
object DirectoryPicker {
    fun pick(title: String, initial: String?): String? = choose(title, initial, JFileChooser.DIRECTORIES_ONLY)
}

/** Native file chooser (files only), for selecting emulator executables. */
object FilePicker {
    fun pick(title: String, initial: String?): String? = choose(title, initial, JFileChooser.FILES_ONLY)
}

private fun choose(title: String, initial: String?, mode: Int): String? {
    var result: String? = null
    val task = Runnable {
        val chooser = JFileChooser().apply {
            fileSelectionMode = mode
            dialogTitle = title
            isMultiSelectionEnabled = false
            initial?.let { p ->
                val f = File(p)
                when {
                    f.isDirectory -> currentDirectory = f
                    f.parentFile != null -> currentDirectory = f.parentFile
                }
            }
        }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            result = chooser.selectedFile?.absolutePath
        }
    }
    if (SwingUtilities.isEventDispatchThread()) task.run() else SwingUtilities.invokeAndWait(task)
    return result
}
