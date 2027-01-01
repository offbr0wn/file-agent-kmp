package dev.fileagent.app.ui

import dev.fileagent.app.account.HostedPlan
import dev.fileagent.app.account.HostedState
import dev.fileagent.app.backup.BackupState
import dev.fileagent.app.chat.ChatItem
import dev.fileagent.app.chat.ChatKind
import dev.fileagent.app.chat.ChatStatus
import dev.fileagent.app.update.UpdateInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.fileagent.app.AppFont
import dev.fileagent.app.account.AccountState
import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.PlaceType
import dev.fileagent.app.files.FilesState
import dev.fileagent.fs.FileEntry
import dev.fileagent.app.Provider
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.chat.HomeStats
import dev.fileagent.app.chat.SharedChoice
import dev.fileagent.app.ThemeMode
import dev.fileagent.app.bin.BinGroup
import dev.fileagent.app.bin.BinItem
import dev.fileagent.app.bin.BinNote
import dev.fileagent.app.bin.BinSource
import dev.fileagent.app.bin.BinState
import dev.fileagent.app.update.UpdateStep
import dev.fileagent.app.MediaKind
import dev.fileagent.app.data.IncomingFile
import dev.fileagent.app.viewer.Viewing
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshot tests for the building blocks of the app.
 *
 * Each test draws one piece of UI and compares it with the approved picture in src/test/snapshots.
 * A pull request fails if the picture changed. When a change is on purpose, run the
 * "Tidy branch" workflow (or ./gradlew recordRoborazziGithubDebug) to save the new pictures.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class ComponentSnapshotTest {
    @get:Rule
    val compose = createComposeRule()

    private fun snap(
        name: String,
        dark: Boolean = false,
        font: AppFont = AppFont.Original,
        glass: GlassLook = GlassLook(),
        content: @Composable () -> Unit,
    ) {
        compose.setContent {
            SuiTheme(if (dark) ThemeMode.Dark else ThemeMode.Light, font, glass) {
                Surface { Column { content() } }
            }
        }
        compose.onRoot().captureRoboImage("src/test/snapshots/$name.png")
    }

    /** The files card with real pictures: one bright, one dark and one busy, so a tick has to show on all of them. */
    private fun snapPhotos(name: String, dark: Boolean = false) {
        val paths = listOf("HDD 1/Photos/Snow.png", "HDD 1/Photos/Night.png", "HDD 1/Photos/Beach.png")
        val colours = listOf(0xFFF4F7FA to 0xFFDCE6EE, 0xFF1B2440 to 0xFF0B0F1C, 0xFF7FB4E8 to 0xFFE8C98F)
        val pictures = paths.zip(colours).associate { (path, colour) ->
            val picture = android.graphics.Bitmap.createBitmap(480, 480, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(picture)
            canvas.drawColor(colour.first.toInt())
            canvas.drawRect(0f, 300f, 480f, 480f, android.graphics.Paint().apply { color = colour.second.toInt() })
            val file = java.io.File.createTempFile("photo", ".png").apply { deleteOnExit() }
            file.outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            // Robolectric has to open its first picture on the test's own thread; the card reads them on another.
            android.graphics.BitmapFactory.decodeFile(file.path)
            path to file
        }
        compose.setContent {
            SuiTheme(if (dark) ThemeMode.Dark else ThemeMode.Light) {
                CompositionLocalProvider(LocalNasThumbs provides { pictures[it] }) {
                    Surface { FilesGrid(ChatUi({}, { emptyList() }, { null }), "Photos from the NAS", paths, setOf(paths[2]), true) {} }
                }
            }
        }
        // The pictures are read off the main thread: wait for all three.
        compose.waitUntil(10_000) {
            paths.all { path ->
                compose.onAllNodesWithContentDescription(path.substringAfterLast('/'), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
        }
        compose.onRoot().captureRoboImage("src/test/snapshots/$name.png")
    }

    @Test
    fun chatPhotos() = snapPhotos("chat_photos")

    @Test
    fun chatPhotosDark() = snapPhotos("chat_photos_dark", dark = true)

    @Test
    fun styleSheet() = snap("style_sheet") { StylePicker(dev.fileagent.app.AppStyle.Glass, false, {}, {}) }

    @Test
    fun styleSheetDark() = snap("style_sheet_dark", dark = true) { StylePicker(dev.fileagent.app.AppStyle.Glass, true, {}, {}) }

    @Test
    fun chatTopBar() = snap("chat_top_bar") {
        TopBar("Clean up my Downloads", onMenu = {}, onHome = {}, onRename = {})
    }

    @Test
    fun chatTopBarDark() = snap("chat_top_bar_dark", dark = true) {
        TopBar("Clean up my Downloads", onMenu = {}, onHome = {}, onRename = {})
    }

    @Test
    fun fontPicker() = snap("font_picker") { FontPicker(AppFont.Original, onPick = {}) }

    @Test
    fun fontPickerNunitoDark() = snap("font_picker_nunito_dark", dark = true, font = AppFont.Nunito) {
        FontPicker(AppFont.Nunito, onPick = {})
    }

    @Test
    fun chatBubblesManrope() = snap("chat_bubbles_manrope", font = AppFont.Manrope) { BubblePair() }

    @Test
    fun onboardingAccess() = snap("onboarding_access") {
        BoldAccess(granted = false, onGrant = {}, step = 2)
    }

    @Test
    fun onboardingAccessGranted() = snap("onboarding_access_granted") {
        BoldAccess(granted = true, onGrant = {}, step = 2)
    }

    private val planPrices = mapOf(dev.fileagent.app.account.Product.Plus to "£4.99", dev.fileagent.app.account.Product.TopUp to "£2.99")

    @Test
    fun planPanel() = snap("plan_panel") {
        Box(Modifier.padding(24.dp)) {
            PlanPanel(HostedState(signedUp = true, monthlyLeft = 10), planPrices, payNote = null, canBuy = true, onIntent = {})
        }
    }

    @Test
    fun planPanelDark() = snap("plan_panel_dark", dark = true) {
        Box(Modifier.padding(24.dp)) {
            PlanPanel(HostedState(signedUp = true, monthlyLeft = 9), planPrices, payNote = null, canBuy = true, onIntent = {})
        }
    }

    private fun backupUi(backup: BackupState) =
        AccountUi(AccountState(hosted = HostedState(signedUp = true, signedIn = true), backup = backup), onIntent = {})

    @Test
    fun backupFreeDark() = snap("backup_free_dark", dark = true) {
        CloudBackupSection(backupUi(BackupState()), onTurnOff = {}, onDeleteBackup = {})
    }

    @Test
    fun backupPaused() = snap("backup_paused") {
        val backup = BackupState(on = true, paused = true, used = 750_000, quota = 1L shl 30)
        CloudBackupSection(backupUi(backup), onTurnOff = {}, onDeleteBackup = {})
    }

    @Test
    fun mainTabsChat() = snap("main_tabs_chat") {
        MainTabsBar(MainTab.Chat, onSelect = {})
    }

    @Test
    fun mainTabsFilesDark() = snap("main_tabs_files_dark", dark = true) {
        MainTabsBar(MainTab.Files, onSelect = {})
    }

    private val foldersReply = "**Seal** takes over half of Download.\n" +
        "::folders 6.3 GB · in Download · 858 files | Download/Seal 3.6 GB · 412 files | Download/Videos 2.2 GB · 38 files | " +
        "Download/Telegram 130 MB · 214 files | Download/Photos 75 MB · 96 files | Download/Documents 18 MB · 41 files | " +
        "+Loose files 260 MB · 57 files"

    @Test
    fun chatFolderSizes() = snap("chat_folder_sizes") {
        CompositionLocalProvider(LocalFolderOpener provides {}) { ReplyContent(foldersReply) }
    }

    @Test
    fun chatFolderSizesDark() = snap("chat_folder_sizes_dark", dark = true) {
        CompositionLocalProvider(LocalFolderOpener provides {}) { ReplyContent(foldersReply + " | !Couldn't open 2 folders") }
    }

    @Test
    fun chatResultUndo() = snap("chat_result_undo") { NoteRow("Moved 4", onUndo = {}) }

    @Test
    fun chatResultUndoDark() = snap("chat_result_undo_dark", dark = true) { NoteRow("3 in bin", onUndo = {}) }

    @Test
    fun chatUserBubble() = snap("chat_user_bubble") {
        UserBubble("Sort my Downloads folder by type, please")
    }

    @Test
    fun homeGreeting() = snap("home_greeting") { Greeting(listOf("Download"), hour = 15) }

    @Test
    fun homeGreetingDark() = snap("home_greeting_dark", dark = true) { Greeting(listOf("Download"), hour = 9) }

    @Test
    fun homeGreetingLongName() = snap("home_greeting_long") { Greeting(listOf("WhatsApp Documents backup"), hour = 21) }

    @Test
    fun homeGreetingTwoFolders() = snap("home_greeting_two") { Greeting(listOf("Download", "no name"), hour = 19) }

    @Test
    fun homeGreetingManyFoldersDark() = snap("home_greeting_many_dark", dark = true) {
        Greeting(listOf("Download", "no name", "Screenshots", "WhatsApp Documents backup"), hour = 15)
    }

    @Test
    fun homeQuickTidy() = snap("home_quick_tidy") { QuickTidy(HomeStats(toSort = 42, installers = 3, duplicates = 12, bigFiles = 5)) }

    @Test
    fun homeQuickTidyDark() = snap("home_quick_tidy_dark", dark = true) {
        QuickTidy(HomeStats(toSort = 42, installers = 3, duplicates = 12, bigFiles = 5))
    }

    @Test
    fun homeQuickTidyNoCounts() = snap("home_quick_tidy_none") { QuickTidy(HomeStats(toSort = 0, installers = 0, duplicates = 0, bigFiles = 0)) }

    @Composable
    private fun QuickTidy(stats: HomeStats) = Box(Modifier.background(LocalSui.current.canvas).padding(16.dp)) {
        QuickTidyList(stats, onSpace = {})
    }

    @Composable
    private fun Greeting(places: List<String>, hour: Int) = Box(Modifier.background(LocalSui.current.canvas).padding(16.dp)) {
        HomeGreeting(places, hour, onFolders = {})
    }

    @Test
    fun quickSortRow() = snap("quick_sort_row") { QuickSortRow("Sort Downloads", "84 files · free, no AI") {} }

    @Test
    fun quickSortRowDark() = snap("quick_sort_row_dark", dark = true) {
        QuickSortRow("Sort a very long folder name that will not fit", "Free, no AI needed") {}
    }

    @Test
    fun chatBubbles() = snap("chat_bubbles") { BubblePair() }

    @Test
    fun chatBubblesDark() = snap("chat_bubbles_dark", dark = true) { BubblePair() }

    @Composable
    private fun BubblePair() = Column(
        Modifier.background(LocalSui.current.canvas).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        UserBubble("What's taking up the most space?")
        AssistantText(
            "Your Seal folder is the biggest. These videos take 1.3 GB.\n" +
                "::sizes Fold 8 Experience.webm 396.9 MB | iPhone Duo.webm 247.7 MB\n" +
                "::choices Bin them | Keep them",
            speak = null,
            onChoice = {},
        )
    }

    @Test
    fun filesPlacesHidden() = snap("files_places_hidden") { PlacesHome(show = false) }

    @Test
    fun filesPlacesHiddenDark() = snap("files_places_hidden_dark", dark = true) { PlacesHome(show = false) }

    @Test
    fun filesPlacesShown() = snap("files_places_shown") { PlacesHome(show = true) }

    /** Files home in a chat with Download and Documents ticked: DCIM and the NAS are hidden until Show. */
    @Composable
    private fun PlacesHome(show: Boolean) = Box(Modifier.height(640.dp).background(LocalSui.current.canvas)) {
        val names = listOf("Download", "DCIM", "Documents", "HDD 1")
        FilesHome(
            FilesState(
                entries = names.map { FileEntry(it, it, isDir = true, sizeBytes = 0, modifiedMillis = 0) },
                placeNames = names,
                scope = listOf("Download", "Documents"),
                counts = mapOf("Download" to 1204, "DCIM" to 3880, "Documents" to 312, "HDD 1" to 18402),
                showUnticked = show,
            ),
            places = names.map { PlaceConfig(it, if (it == "HDD 1") PlaceType.Smb else PlaceType.Local, host = "nas") },
            nasOffline = emptySet(),
            onIntent = {},
            onView = {},
            localFile = { null },
        )
    }

    @Test
    fun chatReplyCard() = snap("chat_reply_card") { ReplyCardChat() }

    @Test
    fun chatReplyCardDark() = snap("chat_reply_card_dark", dark = true) { ReplyCardChat() }

    /** One clean reply card: number, words, the plan line, then a footer with the steps and buttons. */
    @Composable
    private fun ReplyCardChat() = Column(
        Modifier.background(LocalSui.current.canvas).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val steps = ChatItem(ChatKind.Activity, (1..97).joinToString("\n") { "Step $it" }, ChatStatus.Done)
        UserBubble("Tidy the whole Download folder")
        AssistantText(
            "::stat 84 moves | into 4 folders\n" +
                "Loose PDFs, photos, Telegram images and videos go into their own folders. Nothing has moved yet.",
            speak = {},
            onReport = { _, _ -> },
            steps = steps,
            plan = ReplyPlan(ChatStatus.Pending, reviewing = false, enabled = true, onReview = {}, onDiscard = {}),
        )
        UserBubble("Delete any APK files")
        AssistantText(
            "There are no APK files anywhere in Download, so there's nothing to delete.\n" +
                "::tags Searched all of Download | 0 APKs found\n" +
                "::choices Show folder sizes | Search another folder",
            speak = {},
            onReport = { _, _ -> },
            onChoice = {},
            steps = steps.copy(text = (1..6).joinToString("\n") { "Step $it" }),
        )
    }

    @Test
    fun chatAlreadyTidy() = snap("chat_already_tidy") { AlreadyTidyChat() }

    @Test
    fun chatAlreadyTidyDark() = snap("chat_already_tidy_dark", dark = true) { AlreadyTidyChat() }

    @Composable
    private fun AlreadyTidyChat() = Column(
        Modifier.background(LocalSui.current.canvas).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        UserBubble("Quick sort Download")
        AssistantText(
            dev.fileagent.app.chat.ChatReplies.tidyReply(
                "Download",
                dev.fileagent.rules.TidyCheck(
                    filesInFolders = 148,
                    moreThan = false,
                    folders = 6,
                    hidden = 0,
                    sortedBefore = true,
                    kinds = listOf("Images" to 92, "Documents" to 31, "Videos" to 17, "Other" to 8),
                ),
            ),
            speak = {},
            onReport = { _, _ -> },
            onChoice = {},
        )
    }

    @Test
    fun composerFolderChip() = snap("composer_folder_chip") {
        Composer(ChatState(chatPlaces = listOf("Download")), "Ask File Agent", onSend = { _, _ -> }, onFolders = {}, onSwitchModel = {})
    }

    @Test
    fun composerFolderChipDark() = snap("composer_folder_chip_dark", dark = true) {
        Composer(ChatState(chatPlaces = listOf("Download")), "Ask File Agent", onSend = { _, _ -> }, onFolders = {}, onSwitchModel = {})
    }

    @Test
    fun chatRichReply() = snap("chat_rich_reply") {
        RichText(
            "Here's the plan:\n" +
                "- Move **12 photos** to Pictures\n" +
                "- Move 3 PDFs to Documents\n" +
                "- Leave the rest where it is",
        )
    }

    @Test
    fun chatReplyBlocks() = snap("chat_reply_blocks") { ReplyContent(SAMPLE_BLOCKS) }

    @Test
    fun chatReplyBlocksDark() = snap("chat_reply_blocks_dark", dark = true) { ReplyContent(SAMPLE_BLOCKS, onChoice = {}) }

    @Test
    fun chatRichReplyDark() = snap("chat_rich_reply_dark", dark = true) {
        RichText("**Done.** 15 files moved.\n- 12 photos\n- 3 PDFs")
    }

    @Test
    fun chatError() = snap("chat_error") {
        ErrorRow("You've used all your free messages this month.", onNewChat = {})
    }

    @Test
    fun chatErrorLimitDark() = snap("chat_error_limit_dark", dark = true) {
        ErrorRow(
            "AI error 429: Quota exceeded for metric: generate_content_free_tier_requests, limit: 20. Please retry in 10h2m15s.",
            onNewChat = {},
            providerName = "Gemini",
        )
    }

    @Test
    fun chatErrorKey() = snap("chat_error_key") {
        ErrorRow("AI error 401: Incorrect API key provided", onNewChat = {}, providerName = "Gemini")
    }

    @Test
    fun chatStepsLine() = snap("chat_steps_line") {
        Steps(ChatItem(ChatKind.Activity, "Looked in Download\nRead 48 file names\nGrouped them by type\nMade a plan for 31 files", ChatStatus.Done))
    }

    @Test
    fun chatNote() = snap("chat_note") {
        NoteRow("Moved 15 files. You can undo this from the bin.", onEmptyBin = {})
    }

    @Test
    fun settingsRows() = snap("settings_rows") {
        SettingRow("Theme", "System", onClick = {})
        SettingRow("AI", "File Agent AI", onClick = {})
        SettingRow("Version", "1.0.153", chevron = false)
    }

    @Test
    fun settingsRowsDark() = snap("settings_rows_dark", dark = true) {
        SettingRow("Theme", "Dark", onClick = {})
        SettingRow("Version", "1.0.153", chevron = false)
    }

    @Test
    fun settingsAccountSignedOut() = snap("settings_account_signed_out") {
        SettingsAccountSection(AccountUi(AccountState(hosted = HostedState(signedUp = true)), onIntent = {}), onDelete = {})
    }

    @Test
    fun settingsAccountSignedOutDark() = snap("settings_account_signed_out_dark", dark = true) {
        SettingsAccountSection(AccountUi(AccountState(hosted = HostedState(signedUp = true)), onIntent = {}), onDelete = {})
    }

    @Test
    fun settingsAccountSignedIn() = snap("settings_account_signed_in") {
        SettingsAccountSection(AccountUi(AccountState(hosted = HostedState(signedUp = true, signedIn = true)), onIntent = {}), onDelete = {})
    }

    @Test
    fun settingsAccountHostedTopUps() = snap("settings_account_hosted_top_ups") {
        SettingsAccountCard(
            AccountUi(AccountState(hosted = HostedState(signedUp = true, signedIn = true, email = "sam@gmail.com", monthlyLeft = 7, packLeft = 1360)), onIntent = {}),
            Provider.Hosted,
        )
    }

    @Test
    fun settingsAccountHostedFreeDark() = snap("settings_account_hosted_free_dark", dark = true) {
        SettingsAccountCard(
            AccountUi(AccountState(hosted = HostedState(signedUp = true, signedIn = true, email = "sam@gmail.com", monthlyLeft = 8)), onIntent = {}),
            Provider.Hosted,
        )
    }

    @Test
    fun settingsAccountOwnKeyFree() = snap("settings_account_own_key_free") {
        SettingsAccountCard(
            AccountUi(AccountState(hosted = HostedState(signedUp = true, signedIn = true, email = "sam@gmail.com", monthlyLeft = 8)), onIntent = {}),
            Provider.DeepSeek,
        )
    }

    @Test
    fun settingsAccountOwnKeyPlusDark() = snap("settings_account_own_key_plus_dark", dark = true) {
        SettingsAccountCard(
            AccountUi(
                AccountState(
                    hosted = HostedState(signedUp = true, signedIn = true, email = "sam@gmail.com", plan = HostedPlan.Plus, monthlyLeft = 712),
                ),
                onIntent = {},
            ),
            Provider.DeepSeek,
        )
    }

    @Test
    fun sheetHeader() = snap("sheet_header") {
        SheetHeader("Folders", sub = "Pick what File Agent can tidy", onBack = {})
    }

    @Test
    fun welcomeTitle() = snap("welcome_title") {
        WelcomeTitle("Pick your AI", "You can change this later in Settings.")
    }

    @Test
    fun crashNote() = snap("crash_note") {
        CrashNote("File Agent closed unexpectedly last time. Sorry about that.", onClose = {})
    }

    @Test
    fun providerPicker() = snap("provider_picker") {
        ProviderPicker(Provider.Claude, hasKey = { it == Provider.Claude || it == Provider.OpenAI }) {}
    }

    @Test
    fun providerPickerOpen() {
        compose.setContent {
            SuiTheme(ThemeMode.Light) {
                Surface {
                    ProviderPicker(Provider.Claude, hasKey = { it == Provider.Claude || it == Provider.OpenAI }, startOpen = true) {}
                }
            }
        }
        compose.waitForIdle()
        captureScreenRoboImage("src/test/snapshots/provider_picker_open.png")
    }

    @Test
    fun appUpdateUpToDate() = snap("app_update_up_to_date") {
        AppUpdateSection("1.0.158", UpdateStep.UpToDate, autoCheck = true, restartsToInstall = true, onIntent = {})
    }

    @Test
    fun appSectionRate() = snap("app_section_rate") {
        AppUpdateSection("1.0.158", UpdateStep.UpToDate, autoCheck = true, restartsToInstall = true, onIntent = {}, onRate = {})
    }

    @Test
    fun appSectionRateDark() = snap("app_section_rate_dark", dark = true) {
        AppUpdateSection("1.0.158", UpdateStep.UpToDate, autoCheck = true, restartsToInstall = true, onIntent = {}, onRate = {})
    }

    @Test
    fun appUpdateAvailableDark() = snap("app_update_available_dark", dark = true) {
        AppUpdateSection("1.0.158", UpdateStep.Available(UpdateInfo(171)), autoCheck = true, restartsToInstall = true, onIntent = {})
    }

    @Test
    fun appUpdateDownloading() = snap("app_update_downloading") {
        AppUpdateSection("1.0.158", UpdateStep.Downloading(UpdateInfo(171), 42), autoCheck = false, restartsToInstall = true, onIntent = {})
    }

    @Test
    fun appUpdateReadyPlay() = snap("app_update_ready_play") {
        AppUpdateSection("1.0.158", UpdateStep.Ready(UpdateInfo(171)), autoCheck = true, restartsToInstall = true, onIntent = {})
    }

    @Test
    fun appUpdateReadyGithubDark() = snap("app_update_ready_github_dark", dark = true) {
        AppUpdateSection("1.0.158", UpdateStep.Ready(UpdateInfo(171)), autoCheck = true, restartsToInstall = false, onIntent = {})
    }

    @Test
    fun updateNotice() = snap("update_notice") {
        UpdateNotice("1.0.171", onLater = {}, onUpdate = {})
    }

    private companion object {
        const val SAMPLE_BLOCKS = "Found **2** big files.\n" +
            "::stat 3.3 GB | in 2 big files\n" +
            "::bar Videos 1 | Archives 1\n" +
            "::sizes Wedding.mp4 2.1 GB | Backup.zip 1.2 GB\n" +
            "::done 3 of 4 moved | 1 skipped\n" +
            "::warn Can't reach the NAS | Last seen 2 hours ago\n" +
            "::tags Nothing deleted | Undo any time\n" +
            "::file Download/boarding-pass.pdf | 2 Dec · 240 KB\n" +
            "::choices Bin both | Keep them"
    }

    private val binGroups = listOf(
        BinGroup(
            1_764_864_660_000,
            BinSource.Chat,
            7,
            listOf("IMG_2041 (1).jpg", "IMG_2041 (2).jpg", "Trip video copy.mp4", "CV final (1).pdf", "CV final (2).pdf").map {
                BinItem("Download", "FileAgent Bin/1764864660000/$it", it, 3_300_000, 1_764_864_660_000)
            },
        ),
        BinGroup(
            1_764_581_400_000,
            BinSource.Files,
            4,
            listOf(BinItem("NAS", "FileAgent Bin/1764581400000/Documents/Old invoice.pdf", "Documents/Old invoice.pdf", 98_000, 1_764_581_400_000)),
        ),
    )

    @Test
    fun binList() = snap("bin_list") {
        BinScreen(BinUi(BinState(binGroups)) {}, { null }) {}
    }

    @Test
    fun binPickedDark() = snap("bin_picked_dark", dark = true) {
        val picked = binGroups[0].items.take(2).map { it.placePath }.toSet()
        BinScreen(BinUi(BinState(binGroups, picked)) {}, { null }) {}
    }

    @Test
    fun binPutBack() = snap("bin_put_back") {
        BinScreen(BinUi(BinState(binGroups.drop(1), note = BinNote.PutBack(5, "Download", 0))) {}, { null }) {}
    }

    // Glass (beta): frosted cards, floating title bar and glass Delete bar, so the glass look is checked too.
    @Test
    fun binListGlass() = snap("bin_list_glass", glass = GlassLook(on = true)) {
        BinScreen(BinUi(BinState(binGroups)) {}, { null }) {}
    }

    @Test
    fun binPickedGlassDark() = snap("bin_picked_glass_dark", dark = true, glass = GlassLook(on = true)) {
        val picked = binGroups[0].items.take(2).map { it.placePath }.toSet()
        BinScreen(BinUi(BinState(binGroups, picked)) {}, { null }) {}
    }

    @Test
    fun binEmptyDark() = snap("bin_empty_dark", dark = true) {
        BinScreen(BinUi(BinState(emptyList())) {}, { null }) {}
    }

    // The bar shown while files are picked: the red Bin label must stay readable on its own button.
    @Composable
    private fun PickBar() = Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PickAction(Icons.Outlined.DriveFileMove, "Move or copy") {}
        PickAction(Icons.Outlined.FolderZip, "Zip") {}
        PickAction(Icons.Outlined.DeleteOutline, "Bin", danger = true) {}
    }

    @Test
    fun filesPickBar() = snap("files_pick_bar") { PickBar() }

    @Test
    fun filesPickBarDark() = snap("files_pick_bar_dark", dark = true) { PickBar() }

    @Test
    fun filesPickBarGlassDark() = snap("files_pick_bar_glass_dark", dark = true, glass = GlassLook(on = true)) { PickBar() }

    private val renamePlan = dev.fileagent.agent.Plan(
        "rename",
        "Rename",
        listOf("Cyan", "Pink", "Ember", "Sunset", "Emerald").mapIndexed { i, colour ->
            val n = i + 5
            dev.fileagent.agent.PlannedAction.Move("Pictures/Ripple wallpaper pack/$n.jpg", "Pictures/Ripple wallpaper pack/Ripple $colour 0$n.jpg", "name")
        },
    )

    @Test
    fun planCardRename() = snap("plan_card_rename") {
        PlanCard(ChatUi({}, { emptyList() }, { null }), renamePlan, renamePlan.actions.indices.toSet(), true, null, false, {})
    }

    @Test
    fun planCardRenameDark() = snap("plan_card_rename_dark", dark = true) {
        PlanCard(ChatUi({}, { emptyList() }, { null }), renamePlan, renamePlan.actions.indices.toSet(), true, null, false, {})
    }

    /** More than five rows: the first four, then "Show 3 more". */
    @Test
    fun planCardLongDark() = snap("plan_card_long_dark", dark = true) {
        val more = listOf(10, 11).map { n ->
            dev.fileagent.agent.PlannedAction.Move("Pictures/Ripple wallpaper pack/$n.jpg", "Pictures/Ripple wallpaper pack/Ripple Slate $n.jpg", "name")
        }
        val long = renamePlan.copy(actions = renamePlan.actions + more)
        PlanCard(ChatUi({}, { emptyList() }, { null }), long, long.actions.indices.toSet(), true, null, false, {})
    }

    @Test
    fun planCardUpdated() = snap("plan_card_updated") {
        PlanCard(ChatUi({}, { emptyList() }, { null }), renamePlan, renamePlan.actions.indices.toSet(), true, null, false, {}, updated = true)
    }

    @Test
    fun planCardUpdatedDark() = snap("plan_card_updated_dark", dark = true) {
        PlanCard(ChatUi({}, { emptyList() }, { null }), renamePlan, renamePlan.actions.indices.toSet(), true, null, false, {}, updated = true)
    }

    private val quickSortPlan = dev.fileagent.agent.Plan(
        "Quick sort Download",
        "Sort Download",
        listOf(
            dev.fileagent.agent.PlannedAction.Mkdir("Download/Sorted/Images", "new"),
            dev.fileagent.agent.PlannedAction.Move("Download/IMG_2041.jpg", "Download/Sorted/Images/IMG_2041.jpg", "image"),
            dev.fileagent.agent.PlannedAction.Move("Download/Boarding pass.pdf", "Download/Sorted/Documents/Boarding pass.pdf", "doc"),
            dev.fileagent.agent.PlannedAction.Move("Download/Screenshot_1203.png", "Download/Sorted/Images/Screenshot_1203.png", "image"),
        ),
    )

    private val oneFilePlan = dev.fileagent.agent.Plan(
        "Quick sort Download",
        "Sort Download",
        listOf(dev.fileagent.agent.PlannedAction.Move("Download/2119b777-4e65-4f4b-9c9b-eac4ba252019.jpg", "Download/Sorted/Images/2119b777-4e65-4f4b-9c9b-eac4ba252019.jpg", "image")),
    )

    @Test
    fun planCardGrouped() = snap("plan_card_grouped") {
        PlanCard(ChatUi({}, { emptyList() }, { null }), quickSortPlan, quickSortPlan.actions.indices.toSet(), true, null, false, {})
    }

    @Test
    fun planCardGroupedDark() = snap("plan_card_grouped_dark", dark = true) {
        PlanCard(ChatUi({}, { emptyList() }, { null }), quickSortPlan, setOf(1, 2), true, null, false, {})
    }

    @Test
    fun planCardOneFile() = snap("plan_card_one_file") {
        PlanCard(ChatUi({}, { emptyList() }, { null }), oneFilePlan, setOf(0), true, null, false, {})
    }

    private val zipPlan = dev.fileagent.agent.Plan(
        "zip the ripple folder",
        "Zip Ripple",
        listOf(dev.fileagent.agent.PlannedAction.Zip(listOf("Download/Ripple wallpaper pack"), "Download/Ripple wallpaper pack.zip", "asked")),
    )

    private val unzipPlan = dev.fileagent.agent.Plan(
        "unzip the backup",
        "Unzip backup",
        listOf(dev.fileagent.agent.PlannedAction.Unzip("Download/Backup-2023.zip", "Download/Backup-2023", "asked")),
    )

    @Test
    fun planCardZip() = snap("plan_card_zip") {
        PlanCard(ChatUi({}, { emptyList() }, { null }), zipPlan, setOf(0), true, null, false, {})
    }

    @Test
    fun planCardZipProgressDark() = snap("plan_card_zip_progress_dark", dark = true) {
        PlanCard(
            ChatUi({}, { emptyList() }, { null }),
            zipPlan,
            setOf(0),
            false,
            "Zipping Ripple wallpaper pack · 38%",
            false,
            {},
            applyingFraction = 0.38f,
            canStop = true,
        )
    }

    private val copyPlan = dev.fileagent.agent.Plan(
        "copy my camera photos to the nas",
        "Copy photos to NAS",
        listOf("IMG_2031.jpg", "IMG_2032.jpg", "IMG_2033.jpg").map {
            dev.fileagent.agent.PlannedAction.Copy("DCIM/Camera/$it", "HDD 1/Photos/2026/$it", "backup")
        },
    )

    @Test
    fun planCardCopy() = snap("plan_card_copy") {
        PlanCard(ChatUi({}, { emptyList() }, { null }), copyPlan, copyPlan.actions.indices.toSet(), true, null, false, {})
    }

    @Test
    fun planCardCopyProgressDark() = snap("plan_card_copy_progress_dark", dark = true) {
        PlanCard(
            ChatUi({}, { emptyList() }, { null }),
            copyPlan,
            copyPlan.actions.indices.toSet(),
            false,
            "Copying 3 files · 62%",
            false,
            {},
            applyingFraction = 0.62f,
            canStop = true,
        )
    }

    @Test
    fun filesCopyHere() = snap("files_copy_here") { CopyHere() }

    @Test
    fun filesCopyHereDark() = snap("files_copy_here_dark", dark = true) { CopyHere() }

    /** Files held to go somewhere: the Move / Copy switch, with Copy picked, above "Copy 3 here". */
    @Composable
    private fun CopyHere() = Box(Modifier.height(640.dp).background(LocalSui.current.canvas)) {
        FilesScreen(
            FilesState(
                path = "HDD 1/Photos",
                entries = listOf("2024", "2025", "2026").map { FileEntry("HDD 1/Photos/$it", it, isDir = true, sizeBytes = 0, modifiedMillis = 0) },
                clip = listOf("DCIM/Camera/IMG_2031.jpg", "DCIM/Camera/IMG_2032.jpg", "DCIM/Camera/IMG_2033.jpg"),
                clipMode = dev.fileagent.app.files.ClipMode.Copy,
                placeNames = listOf("DCIM", "HDD 1"),
            ),
            places = listOf(PlaceConfig("DCIM", PlaceType.Local), PlaceConfig("HDD 1", PlaceType.Smb, host = "nas")),
            nasOffline = emptySet(),
            onIntent = {},
            onView = {},
            localFile = { null },
        )
    }

    @Test
    fun planCardUnzipDark() = snap("plan_card_unzip_dark", dark = true) {
        PlanCard(ChatUi({}, { emptyList() }, { null }), unzipPlan, setOf(0), true, null, false, {})
    }

    private val sharedPhotos = listOf(
        IncomingFile("content://x/1", "IMG_2041.jpg", 3_100_000, null, "WhatsApp/Media"),
        IncomingFile("content://x/2", "IMG_2040.jpg", 2_800_000, null, "WhatsApp/Media"),
        IncomingFile("content://x/3", "IMG_2033.jpg", 3_400_000, null, "WhatsApp/Media"),
    )

    private fun sharedChat(dark: Boolean = false) = snap(if (dark) "shared_chat_dark" else "shared_chat", dark) {
        val s = ChatState(hasApiKey = true, shared = sharedPhotos)
        Box(Modifier.height(700.dp)) {
            SharedIntro(s, bottom = 0.dp)
            Box(Modifier.align(androidx.compose.ui.Alignment.BottomCenter)) {
                Composer(s, "Ask File Agent", onSend = { _, _ -> }, onFolders = {}, onSwitchModel = {})
            }
        }
    }

    @Test
    fun sharedChatLight() = sharedChat()

    @Test
    fun sharedChatDark() = sharedChat(dark = true)

    /** One shared photo reads "this photo", never "these 1 photo". */
    @Test
    fun sharedChatOne() = snap("shared_chat_one") {
        val s = ChatState(hasApiKey = true, shared = sharedPhotos.take(1))
        Box(Modifier.height(700.dp)) {
            SharedIntro(s, bottom = 0.dp)
            Box(Modifier.align(androidx.compose.ui.Alignment.BottomCenter)) {
                Composer(s, "Ask File Agent", onSend = { _, _ -> }, onFolders = {}, onSwitchModel = {})
            }
        }
    }

    @Test
    fun sharedAskOneDark() = snap("shared_ask_one_dark", dark = true) {
        Box(Modifier.height(640.dp)) {
            SharedAsk(ChatUi({}, { emptyList() }, { null }), ChatState(shared = sharedPhotos.take(1), sharedAsk = "Zip this"), bottom = 0.dp)
        }
    }

    private fun sharedAsk(dark: Boolean = false) = snap(if (dark) "shared_ask_dark" else "shared_ask", dark) {
        Box(Modifier.height(640.dp)) {
            SharedAsk(ChatUi({}, { emptyList() }, { null }), ChatState(shared = sharedPhotos, sharedAsk = "Zip these"), bottom = 0.dp)
        }
    }

    @Test
    fun sharedAskWorkingDark() = snap("shared_ask_working_dark", dark = true) {
        Box(Modifier.height(640.dp)) {
            SharedAsk(
                ChatUi({}, { emptyList() }, { null }),
                ChatState(shared = sharedPhotos, sharedAsk = "Zip these", sharedWorking = SharedChoice.AddFolder),
                bottom = 0.dp,
            )
        }
    }

    @Test
    fun sharedAskLight() = sharedAsk()

    @Test
    fun sharedAskDark() = sharedAsk(dark = true)

    @Test
    fun viewerFromAnotherApp() = snap("viewer_from_another_app") {
        val f = IncomingFile("content://x/1", "lease-2026.docx", 1_200_000)
        Box(Modifier.height(640.dp)) {
            ViewerScreen(
                Viewing(f.uri, f.name, MediaKind.Other, java.io.File("/nope/lease-2026.docx"), external = f),
                onIntent = {},
                mediaSource = { null },
            )
        }
    }

    private val deletePlan = dev.fileagent.agent.Plan(
        "Clean up Download",
        "Clean up",
        listOf("IMG_2041 (1).jpg", "Boarding pass.pdf", "Trip video copy.mp4", "old-app.apk").map {
            dev.fileagent.agent.PlannedAction.Delete("Download/$it", "copy")
        },
    )

    @Test
    fun planCardDelete() = snap("plan_card_delete") {
        PlanCard(ChatUi({}, { emptyList() }, { null }), deletePlan, deletePlan.actions.indices.toSet(), true, null, false, {})
    }

    @Test
    fun planCardDeleteDark() = snap("plan_card_delete_dark", dark = true) {
        PlanCard(ChatUi({}, { emptyList() }, { null }), deletePlan, setOf(1, 2, 3), true, null, false, {})
    }

    private fun viewerBinPick(name: String, ticked: Boolean) = snap(name) {
        Box(Modifier.height(480.dp)) {
            ViewerScreen(
                Viewing("Download/old-app.apk", "old-app.apk", MediaKind.Other, java.io.File("/nope/old-app.apk"), fromPlan = true),
                onIntent = {},
                binPick = BinPick(ticked, enabled = true) {},
                mediaSource = { null },
            )
        }
    }

    @Test
    fun viewerTickedForBin() = viewerBinPick("viewer_ticked_for_bin", ticked = true)

    @Test
    fun viewerKeepingFile() = viewerBinPick("viewer_keeping_file", ticked = false)

    private val month = 30L * 24 * 60 * 60 * 1000
    private fun spaceFile(path: String, size: Long, modified: Long = 0) = FileEntry(path, path.substringAfterLast('/'), false, size, modified)
    private val spacePlan = dev.fileagent.app.chat.FreeSpaceFind(
        "Download",
        scanned = 858,
        copies = listOf(
            dev.fileagent.app.chat.CopySet(
                spaceFile("Download/IMG_2031.jpg", 4_300_000),
                listOf(spaceFile("Download/IMG_2031 (1).jpg", 4_300_000), spaceFile("Download/Photos/IMG_2031.jpg", 4_300_000)),
            ),
            dev.fileagent.app.chat.CopySet(spaceFile("Download/Videos/Holiday.mp4", 222_000_000), listOf(spaceFile("Download/Holiday.mp4", 222_000_000))),
        ),
        bigOld = listOf(
            spaceFile("Download/Seal_backup_2025.zip", 860_000_000, 676 * month - month / 2),
            spaceFile("Download/Ubuntu-24.04.iso", 503_000_000, 672 * month - month / 2),
            spaceFile("Download/Screen recording 0412.mp4", 325_000_000, 677 * month - month / 2),
        ),
        installers = listOf(spaceFile("Download/WhatsApp.apk", 120_000_000), spaceFile("Download/Seal-1.9.apk", 90_000_000)),
    ).toPlan()

    @Test
    fun chatFreeSpace() = snap("chat_free_space") {
        FreeSpaceCard(ChatUi({}, { emptyList() }, { null }), spacePlan, spacePlan.actions.indices.toSet(), enabled = true, applying = null)
    }

    @Test
    fun chatFreeSpaceDark() = snap("chat_free_space_dark", dark = true) {
        // One big old file unticked: its group says "2 of 3 ticked" and the total drops.
        FreeSpaceCard(ChatUi({}, { emptyList() }, { null }), spacePlan, spacePlan.actions.indices.toSet() - 5, enabled = true, applying = null)
    }

    @Test
    fun chatFreeSpaceChecking() = snap("chat_free_space_checking") {
        SpaceChecking(
            dev.fileagent.app.chat.SpaceCheck(
                "Download",
                dev.fileagent.app.chat.SpaceKind.entries.toSet(),
                dev.fileagent.app.chat.SpaceProgress(files = 858, listed = true, lookAlikes = 42, compared = 31),
            ),
        )
    }

    private val tidyReport = dev.fileagent.app.autotidy.TidyReport(
        1,
        listOf(
            dev.fileagent.app.autotidy.TidyGroup("Download", 14, listOf("Documents" to 6, "Images" to 5, "APKs" to 3)),
            dev.fileagent.app.autotidy.TidyGroup("Screenshots", 9, listOf("2026-12" to 9)),
        ),
    )
    private val tidyFolders = listOf(dev.fileagent.app.autotidy.TidyFolder("Download"), dev.fileagent.app.autotidy.TidyFolder("Screenshots", true))

    @Test
    fun autoTidyCard() = snap("auto_tidy_card") {
        AutoTidyCard(AutoTidyUi(dev.fileagent.app.autotidy.AutoTidyState(folders = tidyFolders, report = tidyReport)) {}) {}
    }

    @Test
    fun autoTidyCardUndoneDark() = snap("auto_tidy_undone_dark", dark = true) {
        AutoTidyCard(AutoTidyUi(dev.fileagent.app.autotidy.AutoTidyState(undone = 23)) {}) {}
    }

    @Test
    fun autoTidySheet() = snap("auto_tidy_sheet") {
        AutoTidyPanel(
            AutoTidyUi(
                dev.fileagent.app.autotidy.AutoTidyState(
                    folders = tidyFolders,
                    rows = listOf(
                        dev.fileagent.app.autotidy.TidyFolderRow("Download", on = true, byMonth = false),
                        dev.fileagent.app.autotidy.TidyFolderRow("Screenshots", on = true, byMonth = true),
                        dev.fileagent.app.autotidy.TidyFolderRow("Documents", on = false, byMonth = false),
                    ),
                ),
            ) {},
            month = "2026-12", // not today's: the saved picture would go out of date every month
        )
    }

    @Test
    fun autoTidySheetOffDark() = snap("auto_tidy_sheet_off_dark", dark = true) {
        AutoTidyPanel(
            AutoTidyUi(
                dev.fileagent.app.autotidy.AutoTidyState(
                    rows = listOf("Download", "Documents", "Pictures").map { dev.fileagent.app.autotidy.TidyFolderRow(it, on = false, byMonth = false) },
                ),
            ) {},
        )
    }
}
