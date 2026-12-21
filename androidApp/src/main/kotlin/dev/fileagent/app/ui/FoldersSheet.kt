package dev.fileagent.app.ui

import dev.fileagent.app.nas.FoundNas
import dev.fileagent.app.PlaceType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.R
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.chat.ChatViewModel
import dev.fileagent.app.nas.NasIntent

// ---- folders sheet ---------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FoldersSheet(chat: ChatUi, s: ChatState, nasUi: NasUi, forFiles: Boolean = false, onClose: () -> Unit) {
    val c = LocalSui.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var page by remember { mutableStateOf("list") } // list, phone
    var connect by remember { mutableStateOf<FoundNas?>(null) }
    // The Wi-Fi is only searched when they ask, and only this sheet's search is shown.
    var searched by remember { mutableStateOf(false) }
    val nas = nasUi.state.found.filter { f -> s.places.none { it.type == PlaceType.Smb && it.host == f.host } }
    // One folder at a time: a tap switches to it. Several folders only once asked for, or already in use.
    var manyAsked by remember { mutableStateOf(s.chatPlaces.size > 1) }
    val many = manyAsked || s.chatPlaces.size > 1
    val scanning = searched && nasUi.state.scanning
    fun search() {
        searched = true
        nasUi.onIntent(NasIntent.StartScan)
    }

    DisposableEffect(Unit) { onDispose { nasUi.onIntent(NasIntent.StopScan) } }

    AppSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = c.card) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = SuiSpace.page + 4.dp).padding(bottom = SuiSpace.section),
            verticalArrangement = Arrangement.spacedBy(SuiSpace.section),
        ) {
            when (page) {
                "phone" -> {
                    SheetHeader(stringResource(R.string.folders_add_a_phone_folder), onBack = { page = "list" })
                    PhoneFolderPicker(chat, only = !many) { page = "list" }
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        // From Files it's the same ticks, worded for searching.
                        Text(
                            stringResource(
                                when {
                                    forFiles -> R.string.folders_to_look_in
                                    many -> R.string.folders_folders_for_this_chat
                                    else -> R.string.chat_pick_a_folder
                                },
                            ),
                            style = SuiType.title,
                            color = c.text,
                        )
                        Text(
                            stringResource(
                                when {
                                    forFiles -> R.string.folders_same_as_chat
                                    many -> R.string.folders_file_agent_only_sees_what
                                    else -> R.string.folders_tap_one_to_switch
                                },
                            ),
                            style = SuiType.bodySm,
                            color = c.textSoft,
                        )
                    }
                    // A NAS that is off, or on another network, is hidden unless this chat uses it.
                    fun offline(p: PlaceConfig) = p.type == PlaceType.Smb && p.host in nasUi.state.offline
                    val shownPlaces = s.places.filter { !offline(it) || it.name in s.chatPlaces }
                    val hidden = s.places.size - shownPlaces.size
                    if (shownPlaces.isNotEmpty()) {
                        Column {
                            SectionLabel(stringResource(R.string.settings_saved))
                            shownPlaces.forEachIndexed { i, p ->
                                if (i > 0) ListDivider(inset = 40.dp + SuiSpace.inner)
                                val on = p.name in s.chatPlaces
                                PlainRow(
                                    p.name,
                                    if (offline(p)) stringResource(R.string.folders_offline_not_on_this_network) else placeWhere(p),
                                    leading = { IconTile(if (p.type == PlaceType.Smb) Icons.Outlined.Dns else Icons.Outlined.PhoneAndroid) },
                                    onClick = {
                                        if (many) {
                                            chat.onIntent(ChatIntent.ToggleChatPlace(p.name))
                                        } else {
                                            chat.onIntent(ChatIntent.PickChatPlace(p.name))
                                            onClose()
                                        }
                                    },
                                    trailing = { if (many) RoundTick(on) else RoundRadio(on) },
                                )
                            }
                        }
                        if (!many) {
                            UseMoreFolders { manyAsked = true }
                        }
                    }
                    if (hidden > 0) {
                        Text(
                            pluralStringResource(R.plurals.folders_nas_hidden, hidden, hidden),
                            style = SuiType.bodySm,
                            color = c.textSoft,
                        )
                    }
                    if (searched && nas.isNotEmpty()) {
                        FoundOnWifi(nas, scanning, onSearch = ::search, onPick = { connect = it })
                    } else {
                        FindNasRow(scanning, nothingFound = searched && !scanning, onSearch = ::search)
                    }
                    // Side by side, or one under the other on a small phone or with big text.
                    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner),
                        verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
                    ) {
                        PillButton(stringResource(R.string.folders_phone_folder), { page = "phone" }, icon = Icons.Outlined.Add)
                        PillButton(stringResource(R.string.folders_type_nas_address), { connect = FoundNas("", "") }, icon = Icons.Outlined.Dns)
                    }
                    PillButton(
                        if (many) {
                            pluralStringResource(R.plurals.folders_done, s.chatPlaces.size, s.chatPlaces.size)
                        } else {
                            stringResource(R.string.folders_done)
                        },
                        onClose,
                        Modifier.fillMaxWidth(),
                        primary = true,
                    )
                }
            }
        }
    }

    connect?.let { f ->
        NasConnectSheet(chat, s, nasUi, f.name, f.host, only = !many, onClose = { connect = null })
    }
}

@Composable
internal fun SheetHeader(title: String, sub: String? = null, onBack: () -> Unit) {
    val c = LocalSui.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(Icons.Outlined.ArrowBack, stringResource(R.string.settings_back), onClick = onBack)
        Spacer(Modifier.width(4.dp))
        Column {
            Text(title, style = SuiType.title, color = c.text)
            if (sub != null) Text(sub, style = SuiType.bodySm, color = c.textSoft)
        }
    }
}

/** "Use more than one folder": turns the one-folder picker into ticks. */
@Composable
private fun UseMoreFolders(onClick: () -> Unit) {
    val c = LocalSui.current
    Row(
        Modifier.heightIn(min = SuiSpace.tap).clip(SuiShape.pill).clickable(onClick = onClick).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Add, null, tint = c.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.folders_use_more_than_one), style = SuiType.labelSm, color = c.primary)
    }
}

/** A list row with no card around it (inside sheets). */
@Composable
internal fun PlainRow(
    title: String,
    meta: String?,
    leading: @Composable () -> Unit,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    val c = LocalSui.current
    var m = Modifier.fillMaxWidth().heightIn(min = SuiSpace.row).clip(SuiShape.row)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(m.padding(vertical = 8.dp.roomy), verticalAlignment = Alignment.CenterVertically) {
        leading()
        Spacer(Modifier.width(SuiSpace.inner))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SuiSpace.lineGap)) {
            Text(title, style = SuiType.label, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!meta.isNullOrBlank()) {
                Text(
                    meta,
                    style = SuiType.bodySm,
                    color = c.textSoft,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(SuiSpace.inner))
        trailing()
    }
}

/** Searches the Wi-Fi for NAS drives, only when tapped. */
@Composable
private fun FindNasRow(scanning: Boolean, nothingFound: Boolean, onSearch: () -> Unit) {
    val c = LocalSui.current
    PlainRow(
        stringResource(R.string.folders_find_nas),
        stringResource(
            when {
                scanning -> R.string.folders_find_nas_looking
                nothingFound -> R.string.folders_find_nas_none
                else -> R.string.folders_find_nas_hint
            },
        ),
        leading = { IconTile(Icons.Outlined.Wifi, c.successDark, c.successLighter) },
        onClick = if (scanning) null else onSearch,
        trailing = {
            if (scanning) {
                CircularProgressIndicator(Modifier.size(18.dp), color = c.textSoft, strokeWidth = 2.dp)
            } else {
                Icon(Icons.Outlined.KeyboardArrowRight, null, tint = c.textSoft)
            }
        },
    )
}

/** What the search found, each with Connect, and a way to search again. */
@Composable
private fun FoundOnWifi(nas: List<FoundNas>, scanning: Boolean, onSearch: () -> Unit, onPick: (FoundNas) -> Unit) {
    val c = LocalSui.current
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 4.dp)) {
            Text(
                stringResource(R.string.folders_found_on_wifi),
                style = SuiType.sub,
                color = c.textSoft,
                modifier = Modifier.weight(1f),
            )
            if (scanning) {
                CircularProgressIndicator(Modifier.size(14.dp), color = c.textSoft, strokeWidth = 2.dp)
            } else {
                TextButton(onClick = onSearch) {
                    Text(stringResource(R.string.folders_search_again), style = SuiType.label, color = c.brandDark)
                }
            }
        }
        nas.forEachIndexed { i, f ->
            if (i > 0) ListDivider(inset = 40.dp + SuiSpace.inner)
            PlainRow(
                f.name,
                f.host,
                leading = { IconTile(Icons.Outlined.Dns, c.successDark, c.successLighter) },
                onClick = { onPick(f) },
                trailing = { PillButton(stringResource(R.string.chat_connect), { onPick(f) }, small = true) },
            )
        }
    }
}

/** Sign in to a NAS, tick the shares to use, save them as places. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NasConnectSheet(
    chat: ChatUi,
    s: ChatState,
    nas: NasUi,
    foundName: String,
    foundHost: String,
    /** Picking one folder: the chat switches to the (first) new share instead of adding it. */
    only: Boolean = false,
    onClose: () -> Unit,
) {
    val c = LocalSui.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(foundName.ifBlank { "NAS" }) }
    var host by remember { mutableStateOf(foundHost) }
    val pickShare = stringResource(R.string.folders_pick_a_share)
    val badName = stringResource(R.string.folders_bad_name)
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var manualShare by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val shares = nas.state.shares
    val signedIn = shares != null

    DisposableEffect(Unit) { onDispose { nas.onIntent(NasIntent.ClearSignIn) } }
    // One share only: tick it for them.
    LaunchedEffect(shares) { if (shares?.size == 1) picked = shares.toSet() }

    // Changing the login means signing in again.
    fun edited() {
        if (signedIn || nas.state.error != null) nas.onIntent(NasIntent.ClearSignIn)
        picked = emptySet()
        error = null
    }

    fun save() {
        val chosen = if (picked.isNotEmpty()) picked.toList() else listOf(manualShare.trim()).filter { it.isNotBlank() }
        if (chosen.isEmpty()) {
            error = pickShare
            return
        }
        // The NAS's own name (like SHASHANK-NAS), never a bare address when we can help it.
        val isAddress = name.trim().all { it.isDigit() || it == '.' }
        val server = nas.state.serverName ?: name.trim().takeIf { !isAddress && it != "NAS" }.orEmpty()
        chosen.forEachIndexed { i, share ->
            // Folders are called by their share name. Add the NAS name only if that name is taken.
            val clash = s.places.any { it.name == share && !(it.type == PlaceType.Smb && it.host == host.trim() && it.share == share) }
            val placeName = if (clash) "${server.ifBlank { host.trim() }} $share" else share
            if (!ChatViewModel.placeNameOk(placeName)) {
                error = badName
                return
            }
            chat.onIntent(
                ChatIntent.AddPlace(
                    PlaceConfig(
                        name = placeName,
                        type = PlaceType.Smb,
                        host = host.trim(),
                        share = share,
                        user = user.trim(),
                        password = password,
                        server = server,
                    ),
                    only = only && i == 0,
                ),
            )
        }
        onClose()
    }

    AppSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = c.card) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = SuiSpace.page + 4.dp).padding(bottom = SuiSpace.section),
            verticalArrangement = Arrangement.spacedBy(SuiSpace.section),
        ) {
            SheetHeader(
                if (foundName.isNotBlank()) foundName else stringResource(R.string.folders_connect_a_nas),
                foundHost.ifBlank {
                    null
                },
                onBack = onClose,
            )
            Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                if (foundHost.isBlank()) {
                    Field(name, { name = it }, stringResource(R.string.folders_name))
                    Field(host, {
                        host = it
                        edited()
                    }, stringResource(R.string.folders_address_e_g_192_168))
                }
                Field(user, {
                    user = it
                    edited()
                }, stringResource(R.string.folders_username))
                Field(password, {
                    password = it
                    edited()
                }, stringResource(R.string.folders_password), secret = true)
                Text(stringResource(R.string.folders_blank_username_signs_in_as), style = SuiType.bodySm, color = c.textSoft)
            }

            // Why sign-in failed, in plain words.
            nas.state.error?.let { msg ->
                Row(
                    Modifier.fillMaxWidth().clip(SuiShape.row).background(c.errorLighter).padding(SuiSpace.inner),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Close, null, tint = c.errorDark, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(msg, style = SuiType.labelSm, color = c.errorDark)
                }
            }

            if (signedIn) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Check, null, tint = c.successDark, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_signed_in), style = SuiType.labelSm, color = c.successDark)
                }
                if (shares.isNullOrEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                        Text(stringResource(R.string.folders_type_the_share_name), style = SuiType.bodySm, color = c.textSoft)
                        Field(manualShare, { manualShare = it }, stringResource(R.string.folders_share_name_e_g_photos))
                    }
                } else {
                    Column {
                        SectionLabel(stringResource(R.string.folders_pick_shares))
                        shares.forEachIndexed { i, sh ->
                            if (i > 0) ListDivider(inset = 40.dp + SuiSpace.inner)
                            val on = sh in picked
                            PlainRow(
                                sh,
                                null,
                                leading = { IconTile(Icons.Outlined.Folder) },
                                onClick = { picked = if (on) picked - sh else picked + sh },
                                trailing = { RoundTick(on) },
                            )
                        }
                    }
                }
            }
            error?.let { Text(it, style = SuiType.bodySm, color = c.errorDark) }

            if (!signedIn) {
                PillButton(
                    if (nas.state.signingIn) stringResource(R.string.folders_signing_in) else stringResource(R.string.folders_sign_in),
                    { nas.onIntent(NasIntent.SignIn(host.trim(), user.trim(), password)) },
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = host.isNotBlank() && !nas.state.signingIn,
                    loading = nas.state.signingIn,
                )
            } else {
                val n = if (picked.isNotEmpty()) {
                    picked.size
                } else if (manualShare.isNotBlank()) {
                    1
                } else {
                    0
                }
                PillButton(
                    if (n >
                        1
                    ) {
                        stringResource(R.string.folders_connect_shares, n)
                    } else {
                        stringResource(R.string.chat_connect)
                    },
                    ::save,
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled =
                    n > 0,
                )
            }
        }
    }
}

@Composable
internal fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    secret: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        label = { Text(label) },
        shape = SuiShape.control,
        modifier = modifier,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        // A password field: the keyboard doesn't learn, suggest or sync what's typed (AI keys, NAS passwords).
        keyboardOptions = if (secret) {
            KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
        } else {
            KeyboardOptions.Default
        },
    )
}

@Composable
private fun PhoneFolderPicker(chat: ChatUi, only: Boolean, onAdded: () -> Unit) {
    val c = LocalSui.current
    var custom by remember { mutableStateOf("") }
    val folders = remember { chat.phoneFolders() }
    Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        PlainRow(
            stringResource(R.string.folders_whole_phone),
            stringResource(R.string.folders_all_folders_app_data_stays),
            leading = { IconTile(Icons.Outlined.PhoneAndroid) },
            onClick = {
                chat.onIntent(ChatIntent.AddPlace(PlaceConfig(name = "Phone", type = PlaceType.Local, localPath = ""), only))
                onAdded()
            },
            trailing = { Icon(Icons.Outlined.Add, null, tint = c.textSoft) },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(custom, { custom = it }, stringResource(R.string.folders_nested_folder_e_g_dcim), modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            PillButton(stringResource(R.string.settings_add), {
                val path = custom.trim().trim('/')
                chat.onIntent(ChatIntent.AddPlace(PlaceConfig(name = path.substringAfterLast('/'), type = PlaceType.Local, localPath = path), only))
                onAdded()
            }, small = true, enabled = custom.isNotBlank())
        }
        folders.forEach { folder ->
            PlainRow(
                folder,
                null,
                leading = { IconTile(Icons.Outlined.Folder) },
                onClick = {
                    chat.onIntent(ChatIntent.AddPlace(PlaceConfig(name = folder, type = PlaceType.Local, localPath = folder), only))
                    onAdded()
                },
                trailing = { Icon(Icons.Outlined.Add, null, tint = c.textSoft) },
            )
        }
    }
}

/** Where a saved place is: "NAS · SHASHANK-NAS · Photos" or "Phone: /Download". */
@Composable
private fun placeWhere(p: PlaceConfig): String = when {
    p.type != PlaceType.Smb -> stringResource(R.string.folders_where_phone, p.localPath)
    p.folder.isBlank() -> stringResource(R.string.folders_where_nas, p.server.ifBlank { p.host })
    else -> stringResource(R.string.folders_where_nas_folder, p.server.ifBlank { p.host }, p.folder)
}
