package dev.fileagent.desktop

/** These are the unticked files. One tick for all of [group]: off when everything in it is ticked, otherwise on. */
fun <T> Set<T>.tickGroup(group: Collection<T>): Set<T> = if (group.none { it in this }) this + group else this - group.toSet()
