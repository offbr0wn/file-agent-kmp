package dev.fileagent.desktop.data

import dev.fileagent.app.data.SavedValues
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

/** The app's settings, all in one small file. */
class ValuesFile(path: File) : SavedValues {
    private val file = JsonFile(path, MapSerializer(String.serializer(), String.serializer()), emptyMap())
    private var values: Map<String, String> = file.load()

    @Synchronized
    override fun get(name: String): String? = values[name]

    @Synchronized
    override fun put(vararg values: Pair<String, String?>) {
        val changed = values.fold(this.values) { all, (name, value) -> if (value == null) all - name else all + (name to value) }
        if (changed == this.values) return
        file.save(changed)
        this.values = changed
    }
}
