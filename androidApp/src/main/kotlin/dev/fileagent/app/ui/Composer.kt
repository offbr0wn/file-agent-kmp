package dev.fileagent.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R
import dev.fileagent.app.chat.ChatState
import kotlinx.coroutines.launch

// ---- composer ---------------------------------------------------------------------

@Composable
internal fun Composer(
    s: ChatState,
    placeholder: String,
    onSend: (String, List<Uri>) -> Unit,
    onFolders: () -> Unit,
    onSwitchModel: () -> Unit,
    /** The folder chip above the box. Off on the home screen, which has its own picker at the top. */
    showPlaces: Boolean = true,
    /** Sits to the left of the message box, bottom-aligned (the round Files button in the chat). */
    leading: (@Composable () -> Unit)? = null,
    /** Takes files another app shared out of the box. */
    onClearShared: () -> Unit = {},
    /** The message in [ChatState.unsent] is back in the box. */
    onUnsentBack: () -> Unit = {},
) {
    val c = LocalSui.current
    var text by remember { mutableStateOf("") }
    var images by remember { mutableStateOf(listOf<Uri>()) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { uris ->
        images = (images + uris).distinct().take(4)
    }
    // A message that couldn't go comes back, in front of anything typed since.
    LaunchedEffect(s.unsent) {
        val back = s.unsent ?: return@LaunchedEffect
        text = listOf(back.text, text).filter { it.isNotBlank() }.joinToString("\n")
        images = (back.images + images).distinct().take(4)
        onUnsentBack()
    }
    val enabled = !s.busy
    // Only block when we know for sure the model can't see pictures.
    val blind = images.isNotEmpty() && s.modelVision == false
    // A plan being carried out holds the message back, but it can be typed meanwhile.
    val ready = !s.working && (text.isNotBlank() || images.isNotEmpty()) && !blind
    fun send() {
        if (!ready) return
        onSend(text, images)
        if ((s.chatPlaces.isNotEmpty() || s.shared.isNotEmpty()) && s.hasApiKey) {
            text = ""
            images = emptyList()
        }
    }
    val chipLabel = when {
        s.chatPlaces.isEmpty() -> stringResource(R.string.composer_choose_folders)
        s.chatPlaces.size == 1 -> s.chatPlaces.first()
        else -> stringResource(R.string.composer_places_more, s.chatPlaces.first(), s.chatPlaces.size - 1)
    }
    val shape = RoundedCornerShape(28.dp)
    val sharing = s.shared.isNotEmpty() && s.sharedAsk == null
    val sharedHint = if (sharing) pluralStringResource(R.plurals.shared_ask_about, s.shared.size, sharedNounAfterThese(s.shared)) else null
    Column(Modifier.fillMaxWidth().padding(start = SuiSpace.inner, end = SuiSpace.inner, bottom = SuiSpace.pad, top = 8.dp)) {
        if (sharing) {
            SharedQuickActions(
                count = s.shared.size,
                enabled = !s.working && !s.sharedLoading,
                onSend = { onSend(it, emptyList()) },
                onDraft = { text = it },
            )
        }
        if (blind) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(SuiShape.row).background(c.brandLighter)
                    .padding(start = SuiSpace.pad, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Image, null, tint = c.brandDark, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.composer_no_pictures, s.modelName),
                    style = SuiType.labelSm,
                    color = c.brandDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                PillButton(stringResource(R.string.composer_switch), onSwitchModel, small = true)
            }
        }
        val field: @Composable (Modifier) -> Unit = { m ->
            Box(m) {
                if (text.isEmpty()) {
                    // One line that shrinks a little to fit, so big text or a small phone does
                    // not make the box tall before anything is typed.
                    FitText(
                        when {
                            sharedHint != null -> sharedHint
                            images.isNotEmpty() -> stringResource(R.string.composer_ask_about_the_picture)
                            else -> placeholder
                        },
                        style = SuiType.body,
                        color = c.textSoft,
                        minFontSize = 13.sp,
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = {
                        text = it
                    },
                    enabled = enabled,
                    textStyle = SuiType.body.copy(color = c.text),
                    cursorBrush = SolidColor(c.text),
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        val attach: @Composable () -> Unit = {
            Box(
                Modifier.size(SuiSpace.tapSm).clip(CircleShape).border(1.dp, c.stroke, CircleShape)
                    .clickable(enabled = enabled && images.size < 4 && !sharing, onClickLabel = stringResource(R.string.composer_add_a_picture)) {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.AddPhotoAlternate,
                    stringResource(R.string.composer_add_a_picture),
                    tint = c.textSub,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        val sendButton: @Composable () -> Unit = {
            val sendBg by animateColorAsState(if (ready) c.primary else c.tile, tween(SuiMotion.FADE), label = "sendBg")
            val press = remember { MutableInteractionSource() }
            Box(
                Modifier.size(SuiSpace.tapSm).pressScale(press).clip(CircleShape).background(sendBg)
                    .clickable(press, LocalIndication.current, enabled = ready, onClickLabel = stringResource(R.string.composer_send), onClick = ::send),
                contentAlignment = Alignment.Center,
            ) {
                // While the AI works, the arrow turns into a spinner.
                Crossfade(s.busy, animationSpec = tween(SuiMotion.FADE), label = "sendIcon") { busy ->
                    if (busy) {
                        Spinner(c.textSoft, 20.dp)
                    } else {
                        Icon(
                            Icons.Outlined.ArrowUpward,
                            stringResource(R.string.composer_send),
                            tint = if (ready) c.onStrong else c.textSoft,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(8.dp))
            }
            Column(
                Modifier.weight(1f).glassSurface(shape)
                    .padding(8.dp),
            ) {
                if (sharing) SharedTray(s.shared, onClearShared)
                if (images.isNotEmpty()) {
                    Row(
                        Modifier.padding(bottom = SuiSpace.inner).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        images.forEach { u -> PickedThumb(u) { images = images - u } }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    attach()
                    field(Modifier.weight(1f))
                    sendButton()
                }
                // In a chat, the folder chip lives inside the box, under the text, so it never floats over messages.
                if (showPlaces) {
                    Row(
                        Modifier.padding(top = 4.dp).height(32.dp).clip(SuiShape.pill).background(c.tile)
                            .clickable(enabled = enabled, onClick = onFolders).padding(start = 10.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Folder,
                            null,
                            tint = if (s.chatPlaces.isEmpty()) c.brand else c.textSub,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            chipLabel,
                            style = SuiType.labelSm.copy(fontSize = 13.sp),
                            color = c.textSub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 180.dp),
                        )
                        Icon(Icons.Outlined.KeyboardArrowDown, null, tint = c.textSoft, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
