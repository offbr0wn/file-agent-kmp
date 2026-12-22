---
name: clean-architecture-mvi
description: Use when adding or changing any Android feature, screen, ViewModel, repository or UI text in this repo, so the code follows the project's Clean Architecture and MVI patterns.
---

# Clean Architecture + MVI in File Agent

The Android app (`androidApp/`) is split into one MVI ViewModel per feature. Follow these rules for every change, and copy the existing features rather than inventing a new shape.

Paths below are relative to `androidApp/src/main/kotlin/dev/fileagent/app/`.

The Mac and Windows app (`desktopApp/`, package `dev.fileagent.desktop`) follows the same rules, with its own
`ArchitectureTest`. `MviViewModel`, `UndoHistory` and everything about files that both apps use live in `shared/`:
`commonMain` for plain Kotlin, `jvmSharedMain` for code that needs `java.io`. Desktop text is in
`desktopApp/src/main/composeResources/values/strings.xml`.

## Layers

| Layer | Where | Knows about |
|---|---|---|
| UI (Compose) | `ui/` | State, intents, `XxxUi` holders. Never a ViewModel or repository. |
| Presentation | `<feature>/<Feature>ViewModel.kt` | Its contract and interfaces. Never an `Activity`, `Context` or Compose. |
| Domain/data contracts | `<feature>/<Feature>Data.kt` or `<Feature>Repository.kt` | Interfaces plus plain data classes. |
| Data implementations | same files, `Graph*` / `Hosted*` classes | `AppGraph`, Android, network, disk. |
| Shared engine | `shared/` (KMP) | Agent, plans, file systems. No Android. |

The app's root package holds only app wiring and Android entry points: `AppGraph`, `FileAgentApp`, `MainActivity`, `AgentService`, `AutoTidyWorker`, crash reports, and shared types (`Choices.kt`, `Places.kt`). `ArchitectureTest` lists the allowed root files. Engines and clients live in their feature package: `account/` (`HostedAccount`, `Store`, `GoogleSignIn`), `ai/` (`LocalAi`, `Models`, `LocalToolCalls`), `backup/` (`CloudBackup`), `chat/` (`AgentRunner`, `ChatStore`, `MediaLook`, `PictureClues`), `nas/` (`NasScanner`), `update/` (`UpdateInfo`), `data/` (`Vault`). Put new ones there too.

Code the phone and the computer app both use has no Android in it and lives in `shared/src/jvmSharedMain/kotlin/dev/fileagent/app/`, in the same feature packages: the chat engine (`chat/AgentRunner`, `ChatStore`, `ReplyBlocks`), the AI choices and clients (`Providers.kt`, `ai/AiRepository`, `ai/ProviderLlm`, `ai/Models`) and the account (`account/HostedAccount`, `AccountRepository`). It saves through `data/SavedValues` and locks secrets with `data/SecretLock`; each app brings its own.

Dependencies point inward: UI → ViewModel → interfaces ← implementations. `AppGraph` is the only place that wires implementations together.

## A feature, file by file

Use `settings/` or `ai/` as the template.

1. **`<Feature>Contract.kt`**: one immutable `data class <Feature>State`, a `sealed interface <Feature>Intent` (everything the user can do), and a `sealed interface <Feature>Effect` for one-off actions (close, open a link, need an Activity). Use `Nothing` when there are no effects. Example: `ai/AiContract.kt`.
2. **`<Feature>Data.kt` / `<Feature>Repository.kt`**: interfaces for all I/O (disk, network, prefs, system services), plus the app implementations. Examples: `settings/SettingsData.kt` (`PreferenceStore` / `GraphPreferences`), `chat/ChatData.kt` (`ChatSession`, `ChatFiles`, `MemoryStore`).
3. **`<Feature>ViewModel.kt`**: extends `mvi/MviViewModel<S, I, E>`.
   - Take interfaces in the constructor, plus `io: CoroutineDispatcher = Dispatchers.IO` for blocking work.
   - The only entry point is `override fun onIntent(intent)`, with a `when` over every intent.
   - Change state only with `setState { copy(...) }`. Read it with `current`.
   - Send one-off actions with `sendEffect(...)`.
   - Put pure validation the UI needs before sending an intent in the companion. Examples: `ChatViewModel.placeProblem`, `AccountViewModel.keyProblem`.
   - Add `companion object { val Factory = viewModelFactory { initializer { ... AppGraph.get(app) ... } } }`.
4. **`ui/<Feature>Ui.kt`**: `class <Feature>Ui(val state: <Feature>State, val onIntent: (<Feature>Intent) -> Unit)`. Screens take this, never the ViewModel. Example: `ui/AiUi.kt`.
5. **Screen**: create the ViewModel with `viewModel(factory = X.Factory)` in a route or in `ui/AgentScreen.kt`. Collect state with `collectAsStateWithLifecycle()`, build the `Ui` holder, and collect effects in a `LaunchedEffect`. Example: `AccountEffects` in `ui/AccountUi.kt`.
6. **Register shared state on `AppGraph`** when two features need the same source of truth, as a `by lazy` repository exposing a `StateFlow`. Examples: `accountRepository`, `aiRepository`, `placesRepository`, `undoHistory`.

## Rules

- **No Activity or Context in a ViewModel.** Anything that needs one becomes an effect. `AccountEffect.WithActivity(block)` is run by the screen with `context.findActivity()`.
- **Screens are dumb.** They take state + `onIntent` (and, at most, a read-only lookup like `ChatUi.localFileFor`). No business logic, no repositories, no `AppGraph`.
- **One ViewModel per feature.** Don't grow one ViewModel to cover several screens. If a feature needs another's data, share a repository, not a ViewModel.
- **Long file work** goes through `data/FileWorkRunner` (foreground service), and undo goes through `data/UndoHistory`.
- **Enums over strings** for any fixed set of values. Keep a `key` for what's saved so old preferences still load. Examples: `ThemeMode`, `ReplyStyle`, `ModelStatus` in `Choices.kt`, `PlaceType`, `HostedPlan`, `MediaKind`. `ChatKind`, `ChatStatus` (chat JSON; a result note's undo link is `ChatItem.undoAt`).
- **All user-visible text lives in `res/values/strings.xml`.** That covers labels, dialogs, toasts and content descriptions.
  - Use `stringResource(R.string.x, args)` in composables and `pluralStringResource` for counts.
  - Text needed inside a click handler or coroutine is read into a `val` at the top of the composable first.
  - Name keys `<screen>_<meaning>`. Reuse an existing key for the same word.
  - Strings the code compares against (for example note text the chat parses) stay in code until they get a type.
- **No user-visible text in ViewModels or data classes.** State carries facts (a percent, `failed`, a nullable server reason) and the screen picks the string. Examples: `Viewing.percent`, `UpdateStep.Failed`.
  - Refusals and reasons are enums or sealed types, not strings: `SignInReason`, `LocalProblem`, `NameProblem`, `FilesNote`, `FilesError`. Validation helpers return a Boolean or an enum (`keyLooksRight`, `placeNameOk`, `nameProblem`).
  - When a ViewModel must hand text to something outside the screen (the "working" notification), inject a small text interface backed by strings.xml, and let the screen use the same class. Examples: `files/FilesText.kt` (`FilesText` / `ResourceFilesText`), `chat/ChatText.kt` (plan progress `ApplyProgress` and its notification).
  - Chat replies and notes the app writes into a chat are chat content: they are saved with the chat and some are matched when tapped (Quick sort, Find copies). They stay in code until they get a type.
- **Waiting and motion.** A button whose action is running gets `PillButton(loading = true)` with a "doing" label (Backing up…), and its state says which action runs (`BackupState.task`, `BinState.running`), not just `busy`. Lists that are loading show `SkeletonRows`, the AI thinking shows `ThinkingDots`. Animations use `SuiMotion` (`Ease`, `PAGE`, `MOVE`, `FADE`) from `ui/Motion.kt`.
- **Small files.** One screen or sheet per file in `ui/`, and split a file once it passes about 600 lines (as `ChatThread`, `FilesScreen` and `SettingsScreen` were). Colours, type and spacing live in `ui/Theme.kt`, shared widgets in `ui/Widgets.kt`, icons in `ui/SuiIcons.kt`.

## Tests

Every ViewModel gets a unit test in `androidApp/src/test/kotlin/dev/fileagent/app/<feature>/`.

- Write small fakes for the interfaces. Don't use mocking libraries.
- Use `StandardTestDispatcher` with `Dispatchers.setMain` and pass the same dispatcher as `io`.
- Send intents with a helper that calls `advanceUntilIdle()`, then assert on `vm.state.value` and on the fakes.
- Only add Robolectric (`@Config(sdk = [35], application = Application::class)`) when Android classes can't be avoided.
- Examples: `chat/ChatViewModelTest.kt`, `ai/AiViewModelTest.kt`.

## Automatic check

`androidApp/src/test/kotlin/dev/fileagent/app/ArchitectureTest.kt` runs with the unit tests on every PR. It fails when a ViewModel isn't on `MviViewModel` or has no Contract or test, a ViewModel imports Context/Resources/Compose, a screen touches `AppGraph` or a repository, a screen has `Text("literal")`, a new file lands in the root package, or a file passes 650 lines. Fix the code, don't loosen the test, unless the rule itself changes (then update this skill too).

## Before pushing

Run `./gradlew ktlintFormat` first. A Tidy bot commit blocks auto-merge.

Then run:

```
./gradlew ktlintCheck :androidApp:testGithubDebugUnitTest :androidApp:testPlayDebugUnitTest \
  :androidApp:verifyRoborazziGithubDebug :androidApp:assembleGithubDebug :androidApp:assemblePlayDebug --continue
```

Keep refactors behaviour-preserving and in small PRs. Change behaviour in a separate PR.
