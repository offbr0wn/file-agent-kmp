package dev.fileagent.desktop.chat

import dev.fileagent.app.chat.ChatContext
import dev.fileagent.app.data.SavedValues
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** What is kept from one chat to the next: the folders last used, and the facts the AI was asked to remember. */
class ChatMemory(private val saved: SavedValues) {
    /** Folders a new chat starts with: the last chat's choice, or the first of [all]. */
    fun chatPlaces(all: List<String>): List<String> = read("last_chat_places").filter { it in all }.ifEmpty { all.take(1) }

    fun choosePlaces(names: List<String>) = write("last_chat_places", names)

    /** The facts a chat about [places] should hear. */
    fun factsFor(places: List<String>, all: List<String>): List<String> = ChatContext.factsFor(read("memory"), places, all)

    @Synchronized
    fun remember(fact: String) {
        val said = fact.trim()
        if (said.isNotEmpty()) {
            write(
                "memory",
                (
                    read("memory").filterNot {
                        it.equals(said, ignoreCase = true)
                    } + said
                    ).takeLast(MOST_FACTS),
            )
        }
    }

    private fun read(name: String): List<String> = runCatching {
        Json.decodeFromString(texts, saved.get(name) ?: "[]")
    }.getOrDefault(emptyList())

    private fun write(name: String, list: List<String>) = saved.put(name to Json.encodeToString(texts, list))

    private companion object {
        const val MOST_FACTS = 50
        val texts = ListSerializer(String.serializer())
    }
}
