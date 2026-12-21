package dev.fileagent.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards the Clean Architecture + MVI rules in `.claude/skills/clean-architecture-mvi/SKILL.md`,
 * so drift fails the PR instead of piling up. Each failure says what to do instead.
 */
class ArchitectureTest {
    private val main = listOf(File("src/main/kotlin/dev/fileagent/app"), File("androidApp/src/main/kotlin/dev/fileagent/app"))
        .first { it.isDirectory }
    private val tests = File(main.path.replace("src/main/", "src/test/"))

    private fun kotlin(dir: File = main) = dir.walk().filter { it.isFile && it.extension == "kt" }.toList()

    private fun File.rel() = relativeTo(main).path

    private val viewModels = kotlin().filter { it.name.endsWith("ViewModel.kt") && it.parentFile.name != "mvi" }

    private fun assertNone(rule: String, problems: List<String>) =
        assertTrue("$rule\n  " + problems.joinToString("\n  "), problems.isEmpty())

    @Test
    fun viewModelsUseMvi() = assertNone(
        "Every ViewModel extends MviViewModel<State, Intent, Effect> and has a <Feature>Contract.kt beside it:",
        viewModels.flatMap { f ->
            val feature = f.name.removeSuffix("ViewModel.kt")
            listOfNotNull(
                f.rel().takeUnless { "MviViewModel<" in f.readText() },
                "${f.rel()} (no ${feature}Contract.kt)".takeUnless { File(f.parentFile, "${feature}Contract.kt").exists() },
            )
        },
    )

    @Test
    fun viewModelsHaveNoContextOrCompose() = assertNone(
        "No Context, Resources or Compose in a ViewModel. Send an effect, or inject a small interface (see files/FilesText.kt):",
        viewModels.flatMap { f ->
            f.readLines().filter { line ->
                line.startsWith("import android.content.") || line.startsWith("import android.app.Application") ||
                    line.startsWith("import androidx.compose.")
            }.map { "${f.rel()}: $it" }
        },
    )

    @Test
    fun viewModelsHaveTests() = assertNone(
        "Every ViewModel gets a unit test in src/test/.../<feature>/:",
        viewModels.filterNot { File(tests, it.rel().replace("ViewModel.kt", "ViewModelTest.kt")).exists() }.map { it.rel() },
    )

    @Test
    fun screensDontReachIntoData() = assertNone(
        "Screens take state + onIntent (XxxUi holders), never AppGraph or a repository:",
        kotlin(File(main, "ui")).flatMap { f ->
            f.readLines().filter { "AppGraph" in it || Regex("""\b\w+Repository\b""").containsMatchIn(it) }
                .map { "${f.rel()}: ${it.trim()}" }
        },
    )

    @Test
    fun screensUseStringResources() = assertNone(
        "User-visible text lives in res/values/strings.xml (stringResource), not in Text(\"...\"):",
        kotlin(File(main, "ui")).flatMap { f ->
            f.readLines().filter { Regex("""\bText\(\s*"[A-Za-z]""").containsMatchIn(it) }.map { "${f.rel()}: ${it.trim()}" }
        },
    )

    @Test
    fun rootHoldsOnlyWiring() = assertNone(
        "The root package holds app wiring, Android entry points and shared enums only. Put new classes in a feature package:",
        main.listFiles()!!.filter { it.isFile && it.extension == "kt" && it.name !in ROOT_FILES }.map { it.name },
    )

    @Test
    fun filesStaySmall() = assertNone(
        "Split files past about $MAX_LINES lines (one screen or sheet per file, shared widgets in ui/Widgets.kt):",
        kotlin().mapNotNull { f -> f.readLines().size.takeIf { it > MAX_LINES }?.let { "${f.rel()}: $it lines" } },
    )

    private companion object {
        const val MAX_LINES = 650

        val ROOT_FILES = setOf(
            "AgentService.kt", "AppGraph.kt", "AutoTidyWorker.kt", "Choices.kt", "CrashReports.kt", "CurrentActivity.kt",
            "FileAgentApp.kt", "FilesAccess.kt", "Labels.kt", "MainActivity.kt", "Places.kt", "Providers.kt",
        )
    }
}
