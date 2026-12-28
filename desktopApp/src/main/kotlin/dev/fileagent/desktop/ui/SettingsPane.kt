package dev.fileagent.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fileagent.app.Provider
import dev.fileagent.desktop.ai.AiIntent
import dev.fileagent.desktop.ai.AiState
import dev.fileagent.desktop.ai.KeyProblem
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.ai_and_plan
import dev.fileagent.desktop.res.ai_file_agent_sub
import dev.fileagent.desktop.res.app_page
import dev.fileagent.desktop.res.back
import dev.fileagent.desktop.res.checking_key
import dev.fileagent.desktop.res.could_not_lock
import dev.fileagent.desktop.res.folders
import dev.fileagent.desktop.res.forward
import dev.fileagent.desktop.res.get_key_at
import dev.fileagent.desktop.res.key_is_saved
import dev.fileagent.desktop.res.key_stays
import dev.fileagent.desktop.res.key_stays_other
import dev.fileagent.desktop.res.not_a_key
import dev.fileagent.desktop.res.not_accepted
import dev.fileagent.desktop.res.not_an_address
import dev.fileagent.desktop.res.other
import dev.fileagent.desktop.res.other_company
import dev.fileagent.desktop.res.own_key
import dev.fileagent.desktop.res.own_key_sub
import dev.fileagent.desktop.res.paste_key
import dev.fileagent.desktop.res.save_key
import dev.fileagent.desktop.res.settings
import dev.fileagent.desktop.res.web_address
import dev.fileagent.desktop.res.web_address_hint
import dev.fileagent.desktop.res.who_answers
import dev.fileagent.desktop.res.your_company_key
import dev.fileagent.desktop.res.your_messages
import dev.fileagent.desktop.update.UpdateIntent
import org.jetbrains.compose.resources.stringResource

/** Settings, in the middle of the window, so the chat stays in view. */
@Composable
fun SettingsPane(ui: AppUi, onFolders: () -> Unit, modifier: Modifier = Modifier) {
    val onAi = ui.onAi
    val appPage = ui.update.supported && ui.update.pageOpen
    Column(modifier.fillMaxHeight().background(Desk.colors.page)) {
        Row(
            Modifier.fillMaxWidth().height(51.dp).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(Icons.Back, stringResource(Res.string.back), { onAi(AiIntent.CloseSettings) })
            IconButton(Icons.Forward, stringResource(Res.string.forward), {}, enabled = false)
            Line(stringResource(Res.string.settings), deskText(16, FontWeight.Bold), Modifier.padding(horizontal = 6.dp))
        }
        Hairline()
        Row(
            Modifier.height(52.dp).padding(horizontal = 46.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab(stringResource(Res.string.folders), false, onFolders)
            Tab(stringResource(Res.string.ai_and_plan), !appPage) { ui.onUpdate(UpdateIntent.ClosePage) }
            if (ui.update.supported) Tab(stringResource(Res.string.app_page), appPage) { ui.onUpdate(UpdateIntent.OpenPage) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 632.dp).padding(28.dp, 8.dp, 28.dp, 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (appPage) {
                    AppPage(ui.update, ui.onUpdate)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Section(stringResource(Res.string.who_answers)) { WhoAnswers(ui.ai, onAi) }
                        ThisComputerNote(ui.ai)
                    }
                    Section(stringResource(Res.string.your_messages)) { YourMessages(ui.account, ui.onAccount) }
                }
            }
        }
    }
}

@Composable
private fun Tab(label: String, on: Boolean, onClick: () -> Unit) {
    val c = Desk.colors
    Box(
        Modifier.height(32.dp).clip(CircleShape).background(if (on) c.text else c.page).clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = on }.padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Line(label, deskText(13, FontWeight.SemiBold), color = if (on) c.card else c.textSub) }
}

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    GroupLabel(title, Modifier.padding(horizontal = 4.dp))
    CardBox(content = content)
}

@Composable
private fun WhoAnswers(state: AiState, onIntent: (AiIntent) -> Unit) {
    AiRow(Icons.Logo, Provider.Hosted.label, stringResource(Res.string.ai_file_agent_sub), null, state.provider == Provider.Hosted) {
        onIntent(AiIntent.UseFileAgent)
    }
    Hairline()
    AiRow(Icons.Key, stringResource(Res.string.own_key), stringResource(Res.string.own_key_sub), null, state.provider.ownKey) {
        onIntent(AiIntent.UseOwnKey)
    }
    if (state.keyOpen) OwnKey(state, onIntent)
    if (state.localFits) {
        Hairline()
        ThisComputerSetting(state, onIntent)
    }
}

/** The companies with a button of their own. The rest are under Other. */
private val main = listOf(Provider.Claude, Provider.OpenAI, Provider.Gemini, Provider.DeepSeek)

@Composable
private fun OwnKey(state: AiState, onIntent: (AiIntent) -> Unit) {
    val c = Desk.colors
    val company = state.keyProvider
    val custom = company == Provider.Custom
    // A key belongs to one company, so the box is empty again for the next one, and once it is saved.
    var key by remember(company, state.keySaved) { mutableStateOf("") }
    var address by remember(company, state.address) { mutableStateOf(state.address) }
    val save = { onIntent(AiIntent.SaveKey(key, address)) }
    Column(Modifier.padding(64.dp, 4.dp, 16.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            main.forEach { ChoiceChip(it.label, it == company) { onIntent(AiIntent.PickCompany(it)) } }
            OtherChip(company, onIntent)
        }
        if (custom) {
            Field(stringResource(Res.string.web_address), address, stringResource(Res.string.web_address_hint), {
                address = it
            }, save, enabled = !state.saving)
        }
        Field(
            stringResource(Res.string.your_company_key, company.label),
            key,
            stringResource(if (state.keySaved) Res.string.key_is_saved else Res.string.paste_key),
            { key = it },
            save,
            secret = true,
            enabled = !state.saving,
        )
        state.problem?.let { Small(problemText(it, company.label), color = c.onChip) }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(
                stringResource(if (state.saving) Res.string.checking_key else Res.string.save_key),
                save,
                c.primary,
                c.onPrimary,
                height = 40.dp,
                enabled = !state.saving && key.isNotBlank(),
            )
            if (company.keySite.isNotEmpty()) {
                WordButton(stringResource(Res.string.get_key_at, company.keySite.substringBefore('/')), {
                    onIntent(AiIntent.GetKey)
                }, c.onChip)
            }
        }
        Small(if (custom) stringResource(Res.string.key_stays_other) else stringResource(Res.string.key_stays, company.label))
    }
}

@Composable
private fun OtherChip(company: Provider, onIntent: (AiIntent) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val other = stringResource(Res.string.other)
    Box {
        ChoiceChip(if (company in main) other else company.label, company !in main) { open = true }
        DropdownMenu(open, { open = false }, containerColor = Desk.colors.card) {
            Provider.entries.filter { it.ownKey && it !in main }.forEach { choice ->
                DropdownMenuItem(
                    text = {
                        Line(
                            if (choice ==
                                Provider.Custom
                            ) {
                                stringResource(Res.string.other_company)
                            } else {
                                choice.label
                            },
                            deskText(13, FontWeight.Medium),
                        )
                    },
                    onClick = {
                        open = false
                        onIntent(AiIntent.PickCompany(choice))
                    },
                )
            }
        }
    }
}

@Composable
private fun problemText(problem: KeyProblem, company: String): String = when (problem) {
    KeyProblem.NotAKey -> stringResource(Res.string.not_a_key)
    KeyProblem.NotAnAddress -> stringResource(Res.string.not_an_address)
    KeyProblem.NotAccepted -> stringResource(Res.string.not_accepted, company)
    KeyProblem.CouldNotLock -> stringResource(Res.string.could_not_lock)
}
