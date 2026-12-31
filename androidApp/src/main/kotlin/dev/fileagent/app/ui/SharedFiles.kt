package dev.fileagent.app.ui

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.fileagent.app.MediaKind
import dev.fileagent.app.R
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.chat.SharedChoice
import dev.fileagent.app.data.IncomingFile
import dev.fileagent.app.fileKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** "Photos" when every shared file is a picture, else "files". */
@Composable
internal fun sharedNoun(files: List<IncomingFile>): String {
    val photos = files.isNotEmpty() && files.all { it.name.isNotBlank() && fileKind(it.name) == MediaKind.Image }
    return if (photos) {
        pluralStringResource(R.plurals.shared_n_photos, files.size, files.size)
    } else {
        pluralStringResource(R.plurals.shared_n_files, files.size, files.size)
    }
}

/** The word after "this" or "these": "photo" for one, "3 photos" for more. */
@Composable
internal fun sharedNounAfterThese(files: List<IncomingFile>): String = when {
    files.size != 1 -> sharedNoun(files)
    fileKind(files.single().name) == MediaKind.Image -> stringResource(R.string.shared_photo)
    else -> stringResource(R.string.shared_file)
}

/** The empty chat after another app shared files: what came in and what to try. */
@Composable
internal fun SharedIntro(s: ChatState, bottom: Dp, top: Dp = 0.dp) {
    val c = LocalSui.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = SuiSpace.section, end = SuiSpace.section, top = 40.dp + top, bottom = bottom + SuiSpace.pad),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(c.primary), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_logo), null, tint = c.onStrong, modifier = Modifier.size(30.dp))
        }
        Text(
            stringResource(R.string.shared_from_another_app, sharedNoun(s.shared)),
            style = SuiType.title,
            color = c.text,
            textAlign = TextAlign.Center,
        )
        Text(
            pluralStringResource(R.plurals.shared_intro_hint, s.shared.size),
            style = SuiType.bodySm,
            color = c.textSub,
            textAlign = TextAlign.Center,
        )
    }
}

/** Above the message box: one-tap things to do with the shared files. [onDraft] puts words in the box instead of sending. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SharedQuickActions(count: Int, enabled: Boolean, onSend: (String) -> Unit, onDraft: (String) -> Unit) {
    val tidy = pluralStringResource(R.plurals.shared_tidy_these, count)
    val zip = pluralStringResource(R.plurals.shared_zip_these, count)
    val rename = pluralStringResource(R.plurals.shared_rename_these, count)
    val moveDraft = pluralStringResource(R.plurals.shared_move_draft, count)
    FlowRow(
        Modifier.fillMaxWidth().padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        QuickChip(Icons.Outlined.AutoAwesome, tidy, enabled) { onSend(tidy) }
        QuickChip(Icons.Outlined.FolderZip, zip, enabled) { onSend(zip) }
        QuickChip(Icons.Outlined.DriveFileRenameOutline, rename, enabled) { onSend(rename) }
        QuickChip(Icons.Outlined.DriveFileMove, stringResource(R.string.shared_move_to), enabled) { onDraft(moveDraft) }
    }
}

@Composable
private fun QuickChip(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val c = LocalSui.current
    Row(
        Modifier.height(SuiSpace.tapSm).clip(SuiShape.pill).background(c.card).border(1.dp, c.stroke, SuiShape.pill)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c.brand, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = SuiType.sub, color = c.text, maxLines = 1)
    }
}

/** Inside the message box: the shared files, with an x to take them all out. */
@Composable
internal fun SharedTray(files: List<IncomingFile>, onClear: () -> Unit) {
    val c = LocalSui.current
    Row(Modifier.fillMaxWidth().padding(bottom = SuiSpace.inner), verticalAlignment = Alignment.Top) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            files.forEach { f -> SharedThumb(f) }
        }
        Spacer(Modifier.width(8.dp))
        // The x looks small, but the whole corner (48dp) is the button, so it's easy to hit.
        val remove = pluralStringResource(R.plurals.shared_remove_all, files.size)
        Box(
            Modifier.size(SuiSpace.tap).clip(SuiShape.control).clickable(onClickLabel = remove, role = Role.Button, onClick = onClear),
            contentAlignment = Alignment.TopEnd,
        ) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(c.tile), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Close, remove, tint = c.textSub, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun SharedThumb(f: IncomingFile) {
    val c = LocalSui.current
    val ctx = LocalContext.current
    val picture = f.name.isNotBlank() && fileKind(f.name) in setOf(MediaKind.Image, MediaKind.Video)
    val bmp by produceState<ImageBitmap?>(null, f.uri, picture) {
        if (!picture) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(Uri.parse(f.uri), android.util.Size(240, 240), null).asImageBitmap() }.getOrNull()
        }
    }
    Column(Modifier.width(88.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(88.dp, 66.dp).clip(SuiShape.row).background(c.tile), contentAlignment = Alignment.Center) {
            bmp?.let { Image(it, contentDescription = f.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                ?: Icon(iconForExtension(f.name.substringAfterLast('.', "")), null, tint = c.textSoft)
        }
        Text(
            f.name,
            style = SuiType.bodySm,
            color = c.textSub,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The shared files aren't in any place: add their folder, or work on copies. */
@Composable
internal fun SharedAsk(chat: ChatUi, s: ChatState, bottom: Dp, top: Dp = 0.dp) {
    val c = LocalSui.current
    val outside = s.shared.filter { it.placePath == null }
    val folder = outside.firstNotNullOfOrNull { it.folder }
    val canAdd = folder != null
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = SuiSpace.page, end = SuiSpace.page, top = SuiSpace.inner + top, bottom = bottom + SuiSpace.pad),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.pad),
    ) {
        UserBubble(s.sharedAsk.orEmpty())
        Column(
            Modifier.fillMaxWidth().clip(SuiShape.card).background(c.card).padding(SuiSpace.pad),
            verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
        ) {
            Text(
                if (folder != null) {
                    pluralStringResource(R.plurals.shared_outside_in, outside.size, sharedNounAfterThese(outside), folder.replace("/", " › "))
                } else {
                    pluralStringResource(R.plurals.shared_outside_unknown, outside.size, sharedNounAfterThese(outside))
                },
                style = SuiType.body,
                color = c.text,
            )
            // The two choices are the buttons themselves: tap one to pick it.
            val working = s.sharedWorking
            if (canAdd) {
                ChoiceRow(
                    Icons.Outlined.Folder,
                    if (working == SharedChoice.AddFolder) stringResource(R.string.shared_adding_folder) else stringResource(R.string.shared_add_folder_title),
                    pluralStringResource(R.plurals.shared_add_folder_detail, outside.size),
                    highlight = true,
                    enabled = working == null,
                    loading = working == SharedChoice.AddFolder,
                    dimmed = working != null && working != SharedChoice.AddFolder,
                ) { chat.onIntent(ChatIntent.ChooseShared(SharedChoice.AddFolder)) }
            }
            ChoiceRow(
                Icons.Outlined.ContentCopy,
                if (working == SharedChoice.UseCopies) stringResource(R.string.shared_copying) else pluralStringResource(R.plurals.shared_use_copies_title, outside.size),
                pluralStringResource(R.plurals.shared_use_copies_detail, outside.size),
                highlight = !canAdd,
                enabled = working == null,
                loading = working == SharedChoice.UseCopies,
                dimmed = working != null && working != SharedChoice.UseCopies,
            ) { chat.onIntent(ChatIntent.ChooseShared(SharedChoice.UseCopies)) }
            if (s.sharedFailed) {
                Text(stringResource(R.string.shared_choice_failed), style = SuiType.bodySm, color = c.errorDark)
            }
        }
        Text(
            stringResource(R.string.shared_cancel),
            style = SuiType.labelSm,
            color = c.textSub,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clip(SuiShape.pill)
                .clickable(enabled = s.sharedWorking == null, role = Role.Button) { chat.onIntent(ChatIntent.ClearShared) }
                .heightIn(min = SuiSpace.tap).wrapContentHeight(),
        )
    }
}

@Composable
private fun ChoiceRow(
    icon: ImageVector,
    title: String,
    detail: String,
    highlight: Boolean,
    enabled: Boolean,
    loading: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit,
) {
    val c = LocalSui.current
    val shape = RoundedCornerShape(16.dp)
    val tint = if (highlight) c.brandDark else c.textSub
    Row(
        Modifier.fillMaxWidth().alpha(if (dimmed) 0.45f else 1f).clip(shape).background(if (highlight) c.brandLighter else c.tile)
            .then(if (highlight) Modifier.border(1.dp, c.brand, shape) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.card), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = SuiType.label.copy(fontWeight = FontWeight.SemiBold), color = c.text)
            Text(detail, style = SuiType.bodySm, color = c.textSub)
        }
        Spacer(Modifier.width(8.dp))
        if (loading) {
            CircularProgressIndicator(color = tint, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        } else {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}
