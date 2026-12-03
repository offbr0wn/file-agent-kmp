package dev.fileagent.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.ModelStatus
import dev.fileagent.app.Provider
import dev.fileagent.app.R
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.account.AccountViewModel
import dev.fileagent.app.ai.AiIntent

/** Most models a sheet lists at once; longer lists get a search box. */
private const val MODEL_LIST_MAX = 12

/** A dropdown of the bring-your-own-key AI providers. Ones with a saved key say so. */
@Composable
private fun ProviderPicker(selected: Provider, hasKey: (Provider) -> Boolean, onPick: (Provider) -> Unit) {
    val c = LocalSui.current
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = SuiSpace.row).clip(SuiShape.control)
                .border(1.dp, c.stroke, SuiShape.control).clickable { open = true }
                .padding(horizontal = SuiSpace.inner, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.ai_provider), style = SuiType.bodySm, color = c.textSoft)
                Text(selected.label, style = SuiType.label, color = c.text)
            }
            Icon(Icons.Outlined.ExpandMore, stringResource(R.string.ai_choose_provider), tint = c.textSub)
        }
        DropdownMenu(open, { open = false }, containerColor = c.card) {
            Provider.ownKeyProviders.forEach { p ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(p.label, style = SuiType.label, color = c.text)
                            val note = when {
                                hasKey(p) -> stringResource(R.string.ai_key_saved)
                                p == Provider.Custom -> stringResource(R.string.ai_any_openai_compatible_server)
                                else -> p.keySite.substringBefore('/')
                            }
                            Text(note, style = SuiType.bodySm, color = c.textSoft)
                        }
                    },
                    trailingIcon = { RoundTick(p == selected) },
                    onClick = {
                        open = false
                        if (p != selected) onPick(p)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeySheet(ai: AiUi, account: AccountUi, onClose: () -> Unit) {
    val s = ai.state
    val c = LocalSui.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var provider by remember(s.active.provider) { mutableStateOf(s.active.provider) }
    var key by remember { mutableStateOf("") }
    var model by remember(provider) { mutableStateOf(s.modelFor(provider)) }
    var showOther by remember(provider) { mutableStateOf(false) }
    var baseUrl by remember { mutableStateOf(s.customBaseUrl) }
    var search by remember(provider) { mutableStateOf("") }
    val hasKey = s.hasKey(provider)
    val fetched = s.modelsFor(provider)
    // Keep a typed model in the list so it shows as picked.
    val all = if (model.isBlank() || fetched.any { it.id == model }) fetched else fetched + s.modelInfo(provider, model)
    // Long lists (OpenRouter has hundreds) get a search box; show the picked one plus the first matches.
    val models = if (all.size <= MODEL_LIST_MAX) {
        all
    } else {
        val q = search.trim()
        val hits = all.filter { q.isEmpty() || it.name.contains(q, true) || it.id.contains(q, true) }.take(MODEL_LIST_MAX)
        (all.filter { it.id == model && it !in hits } + hits)
    }
    // A fresh list that doesn't have the built-in pick: follow the model the app switched to.
    LaunchedEffect(s.modelLists[provider]) {
        val live = s.modelLists[provider] ?: return@LaunchedEffect
        if (live.none { it.id == model } && (model.isBlank() || provider.defaults.any { it.id == model })) {
            model = s.modelFor(provider)
        }
    }

    // Ask the provider for its models: on open, and once a new key looks complete.
    LaunchedEffect(provider) { if (hasKey) ai.onIntent(AiIntent.RefreshModels(provider)) }
    LaunchedEffect(provider, key, baseUrl) {
        // Other servers may take short keys; the rest are long, so wait until it looks pasted in full.
        val ready = if (provider == Provider.Custom) key.isNotBlank() && baseUrl.isNotBlank() else key.trim().length >= 20
        if (ready) {
            kotlinx.coroutines.delay(700)
            if (provider == Provider.Custom) ai.onIntent(AiIntent.SetCustomBaseUrl(baseUrl))
            ai.onIntent(AiIntent.RefreshModels(provider, key.trim()))
        }
    }

    // Swiping the sheet away still keeps a key that was typed in.
    val dismiss = {
        if (provider.ownKey) ai.onIntent(AiIntent.KeepKey(provider, key))
        if (provider == Provider.Custom && baseUrl.isNotBlank()) ai.onIntent(AiIntent.SetCustomBaseUrl(baseUrl))
        onClose()
    }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheet, containerColor = c.card, shape = SheetShape) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = SuiSpace.page + 4.dp).padding(bottom = SuiSpace.section),
            verticalArrangement = Arrangement.spacedBy(SuiSpace.section),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.settings_ai), style = SuiType.title, color = c.text)
                Text(stringResource(R.string.ai_pick_how_file_agent_thinks), style = SuiType.bodySm, color = c.textSoft)
            }
            // Three ways to get AI: ours (paid), your own key, or on the phone.
            Column {
                AiChoice(
                    Icons.Outlined.AutoAwesome,
                    stringResource(R.string.welcome_file_agent_ai),
                    stringResource(R.string.ai_no_setup_monthly_plan_or),
                    provider == Provider.Hosted,
                ) {
                    provider = Provider.Hosted
                    account.onIntent(AccountIntent.Refresh(create = true))
                }
                ListDivider(inset = 40.dp + SuiSpace.inner)
                AiChoice(
                    Icons.Outlined.Key,
                    stringResource(R.string.welcome_your_own_key),
                    stringResource(R.string.ai_claude_openai_gemini_and_more),
                    provider.ownKey,
                ) {
                    if (!provider.ownKey) {
                        provider = s.ownKeyProvider
                        key = ""
                    }
                }
                ListDivider(inset = 40.dp + SuiSpace.inner)
                AiChoice(
                    Icons.Outlined.PhoneAndroid,
                    stringResource(R.string.ai_on_phone),
                    stringResource(R.string.ai_free_and_private_big_download),
                    provider == Provider.Local,
                ) {
                    provider = Provider.Local
                }
            }
            if (provider == Provider.Hosted) {
                HostedPanel(account)
                PillButton(
                    stringResource(R.string.ai_use_file_agent_ai),
                    {
                        ai.onIntent(AiIntent.SetModel(provider, model))
                        ai.onIntent(AiIntent.SaveKey(provider))
                        onClose()
                    },
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = account.state.hosted.signedUp,
                )
            } else if (provider == Provider.Local) {
                LocalAiPanel(ai)
                PillButton(
                    stringResource(R.string.use_on_phone_ai),
                    {
                        ai.onIntent(AiIntent.SetModel(provider, model))
                        ai.onIntent(AiIntent.SaveKey(provider))
                        onClose()
                    },
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = s.localModel.status == ModelStatus.Ready,
                )
            } else {
                ProviderPicker(provider, hasKey = { s.hasKey(it) }) {
                    ai.onIntent(AiIntent.KeepKey(provider, key)) // switching provider keeps what was typed
                    provider = it
                    key = ""
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (provider == Provider.Custom) {
                        Field(baseUrl, { baseUrl = it }, stringResource(R.string.ai_server_address_e_g_https))
                    }
                    val ending = s.keyEnding(provider)
                    val keyLabel = if (hasKey) {
                        if (ending.isNotEmpty()) {
                            stringResource(
                                R.string.ai_key_saved_ending,
                                ending,
                            )
                        } else {
                            stringResource(R.string.ai_key_saved_replace)
                        }
                    } else {
                        stringResource(R.string.ai_api_key, provider.label)
                    }
                    Field(key, { key = it }, keyLabel, secret = true)
                    Text(
                        if (provider == Provider.Custom) {
                            stringResource(R.string.ai_any_server_that_works_like)
                        } else {
                            stringResource(R.string.ai_get_a_key_at, provider.keySite)
                        },
                        style = SuiType.bodySm,
                        color = c.textSoft,
                    )
                    if (s.modelsFailed && !s.modelsLoading && (key.isNotBlank() || hasKey)) {
                        val what = if (provider == Provider.Custom) stringResource(R.string.ai_key_and_address) else "key"
                        Text(stringResource(R.string.ai_couldn_t_load_the_models, what), style = SuiType.bodySm, color = c.errorDark)
                    }
                }
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 4.dp, bottom = SuiSpace.inner),
                    ) {
                        Text(stringResource(R.string.settings_model), style = SuiType.sub, color = c.textSoft)
                        if (s.modelsLoading && models.isEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.ai_loading), style = SuiType.bodySm, color = c.textSoft)
                        }
                        if (s.modelsLoading) {
                            Spacer(Modifier.width(8.dp))
                            CircularProgressIndicator(Modifier.size(14.dp), color = c.textSoft, strokeWidth = 2.dp)
                        }
                    }
                    if (!hasKey && key.isBlank()) {
                        Text(
                            stringResource(R.string.ai_add_your_key_and_its),
                            style = SuiType.bodySm,
                            color = c.textSoft,
                            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                        )
                    }
                    if (all.size > MODEL_LIST_MAX) {
                        Field(search, { search = it }, stringResource(R.string.ai_search_models, all.size))
                        Spacer(Modifier.height(8.dp))
                    }
                    models.forEachIndexed { i, m ->
                        if (i > 0) ListDivider(inset = 40.dp + SuiSpace.inner)
                        PlainRow(
                            m.name,
                            when (m.vision) {
                                true -> stringResource(R.string.ai_sees_pictures)
                                false -> stringResource(R.string.ai_text_only)
                                null -> null
                            },
                            leading = { IconTile(if (m.vision == true) Icons.Outlined.Image else Icons.Outlined.ChatBubbleOutline) },
                            onClick = { model = m.id },
                            trailing = { RoundTick(m.id == model) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (showOther) {
                        Field(
                            if (models.any {
                                    it.id == model && it in fetched
                                }
                            ) {
                                ""
                            } else {
                                model
                            },
                            { if (it.isNotBlank()) model = it.trim() },
                            stringResource(R.string.ai_model_id),
                        )
                    } else {
                        Text(
                            stringResource(R.string.ai_other_model),
                            style = SuiType.labelSm,
                            color = c.textSub,
                            modifier = Modifier.clip(SuiShape.pill).clickable {
                                showOther = true
                            }.padding(horizontal = 4.dp, vertical = 8.dp),
                        )
                    }
                }
                PillButton(
                    if (key.isBlank() && hasKey) stringResource(R.string.ai_use, provider.label) else stringResource(R.string.ai_save),
                    {
                        ai.onIntent(AiIntent.SetModel(provider, model))
                        ai.onIntent(AiIntent.SaveKey(provider, key))
                        onClose()
                    },
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = (key.isNotBlank() || hasKey) && model.isNotBlank() && (provider != Provider.Custom || baseUrl.isNotBlank()),
                )
            }
        }
    }
}

/** The on-phone AI: what it is, the one-time download, and its state. */
@Composable
private fun LocalAiPanel(ai: AiUi) {
    val s = ai.state
    val c = LocalSui.current
    val m = s.localModel
    Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        Column {
            GateLine(Icons.Outlined.Lock, stringResource(R.string.local_private))
            GateLine(Icons.Outlined.Check, stringResource(R.string.local_free))
            GateLine(Icons.Outlined.Bolt, stringResource(R.string.local_simple))
        }
        if (s.ramGb in 1..5) {
            Text(
                stringResource(R.string.model_low_memory, s.ramGb),
                style = SuiType.bodySm,
                color = c.errorDark,
                modifier = Modifier.fillMaxWidth().clip(SuiShape.row).background(c.errorLighter).padding(SuiSpace.inner),
            )
        }
        when (m.status) {
            ModelStatus.Ready -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Check, null, tint = c.successDark, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.model_downloaded),
                    style = SuiType.label,
                    color = c.successDark,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(R.string.model_delete),
                    style = SuiType.labelSm,
                    color = c.errorDark,
                    modifier = Modifier.clip(SuiShape.pill).clickable {
                        ai.onIntent(AiIntent.RemoveLocalModel)
                    }.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            ModelStatus.Downloading -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        m.note ?: stringResource(R.string.model_downloading, m.percent),
                        style = SuiType.label,
                        color = c.text,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.model_cancel),
                        style = SuiType.labelSm,
                        color = c.textSub,
                        modifier = Modifier.clip(SuiShape.pill).clickable {
                            ai.onIntent(AiIntent.RemoveLocalModel)
                        }.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                LinearProgressIndicator(
                    progress = m.percent / 100f,
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(SuiShape.pill),
                    color = c.brand,
                    trackColor = c.tile,
                )
                Text(stringResource(R.string.model_keeps_going), style = SuiType.bodySm, color = c.textSoft)
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (s.localProblem ?: m.note)?.let { Text(it, style = SuiType.bodySm, color = c.errorDark) }
                PillButton(
                    stringResource(if (m.status == ModelStatus.Failed) R.string.model_try_again else R.string.model_download),
                    { ai.onIntent(AiIntent.DownloadLocalModel) },
                    Modifier.fillMaxWidth(),
                    icon = Icons.Outlined.Download,
                )
                Text(stringResource(R.string.model_one_time), style = SuiType.bodySm, color = c.textSoft)
            }
        }
    }
}

/** One way to get AI, as a tickable row. */
@Composable
internal fun AiChoice(icon: ImageVector, title: String, meta: String, on: Boolean, onClick: () -> Unit) {
    val c = LocalSui.current
    PlainRow(
        title,
        meta,
        leading = { IconTile(icon, if (on) c.brand else null, if (on) c.brandLighter else null) },
        onClick = onClick,
        trailing = { RoundTick(on) },
    )
}

/** File Agent AI: messages left, the plan and top-up, and the account backup. */
@Composable
private fun HostedPanel(account: AccountUi) {
    val c = LocalSui.current
    val h = account.state.hosted
    val ctx = LocalContext.current
    var restore by remember { mutableStateOf(false) }
    var restoreKey by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    // Coming back from the payment page: load the new balance.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e ==
                androidx.lifecycle.Lifecycle.Event.ON_RESUME
            ) {
                account.onIntent(AccountIntent.Refresh())
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(Unit) {
        account.onIntent(AccountIntent.Refresh(create = true))
        account.onIntent(AccountIntent.SyncStore)
    }

    Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        when {
            h.loading && !h.signedUp -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), color = c.brand, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.ai_setting_up), style = SuiType.label, color = c.textSub)
            }
            h.error != null && !h.signedUp -> Text(h.error, style = SuiType.bodySm, color = c.errorDark)
            else -> Column(
                Modifier.fillMaxWidth().clip(SuiShape.card).background(c.tile).padding(SuiSpace.pad),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BoldHeadline(
                    pluralStringResource(R.plurals.ai_messages, h.left, h.left),
                    stringResource(R.string.ai_left),
                    size = 34,
                )
                if (h.plan == "plus") {
                    val until = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(h.planUntil * 1000))
                    Text(stringResource(R.string.ai_plus_renews, until), style = SuiType.labelSm, color = c.successDark)
                }
                h.error?.let { Text(it, style = SuiType.bodySm, color = c.errorDark) }
            }
        }
        if (h.signedUp) {
            val prices = account.state.prices
            val activity = ctx.findActivity()
            // Not signed in: the buttons open sign-in first (buying needs an account).
            // Always tappable: a tap opens sign-in, the payment, or says why it can't (never nothing).
            val canPlus = activity != null
            val canTop = activity != null
            if (h.plan != "plus") {
                OrangePanel {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            stringResource(R.string.ai_plus),
                            style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.ExtraBold),
                            color = Ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            prices[dev.fileagent.app.Product.Plus]?.let {
                                stringResource(R.string.ai_month, it)
                            } ?: "",
                            style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold),
                            color = Ink,
                        )
                    }
                    listOf(
                        stringResource(R.string.ai_messages_every_month, h.planMessages),
                        stringResource(R.string.ai_cloud_backup_of_your_chats),
                        stringResource(R.string.ai_cancel_any_time),
                    ).forEach {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Check, null, tint = Ink, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(it, style = SuiType.label, color = Ink)
                        }
                    }
                    InkButton(stringResource(R.string.settings_get_plus), {
                        account.onIntent(AccountIntent.Buy(dev.fileagent.app.Product.Plus))
                    }, enabled = canPlus)
                }
            }
            PillButton(
                prices[dev.fileagent.app.Product.TopUp]?.let { stringResource(R.string.ai_top_up_for, it, h.packMessages) }
                    ?: stringResource(R.string.ai_top_up, h.packMessages),
                { account.onIntent(AccountIntent.Buy(dev.fileagent.app.Product.TopUp)) },
                Modifier.fillMaxWidth(),
                enabled = canTop,
            )
            Text(stringResource(R.string.ai_top_ups_never_expire_one), style = SuiType.bodySm, color = c.textSoft)
            account.state.payNote?.let { Text(it, style = SuiType.bodySm, color = c.textSub) }

            // Backup, so a reinstall or a new phone keeps what was paid for.
            Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                PillButton(stringResource(R.string.ai_copy_account_key), {
                    account.onIntent(AccountIntent.CopyAccountKey)
                }, small = true)
                PillButton(stringResource(R.string.ai_restore), { restore = !restore }, small = true)
            }
            Text(stringResource(R.string.ai_save_your_account_key_you), style = SuiType.bodySm, color = c.textSoft)
            if (restore) {
                Field(restoreKey, {
                    restoreKey = it
                    problem = null
                }, stringResource(R.string.ai_paste_account_key), secret = true)
                problem?.let { Text(it, style = SuiType.bodySm, color = c.errorDark) }
                PillButton(
                    stringResource(R.string.ai_restore_account),
                    {
                        problem = AccountViewModel.keyProblem(restoreKey)
                        if (problem == null) account.onIntent(AccountIntent.RestoreKey(restoreKey))
                        if (problem == null) restore = false
                    },
                    Modifier.fillMaxWidth(),
                    enabled = restoreKey.isNotBlank(),
                )
            }
        }
    }
}
