package dev.fileagent.desktop

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The phone app's Clean Architecture + MVI rules (see `.claude/skills/clean-architecture-mvi/SKILL.md`), for the desktop app. */
class ArchitectureTest {
    private val main = listOf(File("src/main/kotlin/dev/fileagent/desktop"), File("desktopApp/src/main/kotlin/dev/fileagent/desktop"))
        .first { it.isDirectory }
    private val tests = File(main.invariantSeparatorsPath.replace("src/main/", "src/test/"))

    private fun kotlin(dir: File = main) = dir.walk().filter { it.isFile && it.extension == "kt" }.toList()

    private fun File.rel() = relativeTo(main).invariantSeparatorsPath

    private val viewModels = kotlin().filter { it.name.endsWith("ViewModel.kt") }

    private fun assertNone(rule: String, problems: List<String>) =
        assertTrue("$rule\n  " + problems.joinToString("\n  "), problems.isEmpty())

    @Test
    fun viewModelsUseMviAndHaveTests() = assertNone(
        "Every ViewModel extends MviViewModel, has a <Feature>Contract.kt beside it, a test, and no Compose or disk access:",
        viewModels.flatMap { f ->
            val text = f.readText()
            listOfNotNull(
                "${f.rel()}: not MVI".takeUnless { "MviViewModel<" in text },
                "${f.rel()}: no contract".takeUnless { File(f.path.replace("ViewModel.kt", "Contract.kt")).exists() },
                "${f.rel()}: no test".takeUnless { File(tests, f.rel().replace("ViewModel.kt", "ViewModelTest.kt")).exists() },
                "${f.rel()}: Compose or files".takeIf { "import androidx.compose." in text || "import java.io." in text },
            )
        },
    )

    @Test
    fun screensOnlyDrawState() = assertNone(
        "Screens take state and onIntent, never the graph, a ViewModel or a repository, and their words live in strings.xml:",
        kotlin(File(main, "ui")).flatMap { f ->
            f.readLines().filter { Regex("""\b\w+(Graph|Repository|ViewModel)\b|\b(Text|Line)\(\s*"[A-Za-z]""").containsMatchIn(it) }
                .map { "${f.rel()}: ${it.trim()}" }
        },
    )

    @Test
    fun filesStaySmall() = assertNone(
        "Split files past about 650 lines:",
        kotlin().filter { it.readLines().size > 650 }.map { it.rel() },
    )
}
