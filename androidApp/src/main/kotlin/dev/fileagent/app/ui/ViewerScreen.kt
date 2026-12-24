package dev.fileagent.app.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.tween
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.os.ParcelFileDescriptor
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.webkit.MimeTypeMap
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fileagent.app.MediaKind
import dev.fileagent.app.data.IncomingFile
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.foundation.border
import dev.fileagent.app.R
import dev.fileagent.app.viewer.ViewerEffect
import dev.fileagent.app.viewer.ViewerIntent
import dev.fileagent.app.data.NasMediaSource
import dev.fileagent.app.viewer.ViewerViewModel
import dev.fileagent.app.viewer.Viewing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Opens a file from the saved places in the built-in viewer, from any screen. */
val LocalFileViewer = compositionLocalOf<(String) -> Unit> { {} }

/** Shows the viewer over whatever screen opened it, while a file is open. */
@Composable
internal fun ViewerRoute(vm: ViewerViewModel, binPick: (String) -> BinPick? = { null }, onAsk: (IncomingFile) -> Unit = {}) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(vm) {
        vm.effects.collect { effect ->
            when (effect) {
                is ViewerEffect.OpenWith -> openWith(context, effect.file)
                is ViewerEffect.AskAbout -> onAsk(effect.file)
            }
        }
    }
    // Opens with a quick zoom and fade, and closes the same way. The last file stays drawn while it fades.
    var last by remember { mutableStateOf(s.viewing) }
    if (s.viewing != null) last = s.viewing
    AnimatedVisibility(
        s.viewing != null,
        enter = fadeIn(tween(SuiMotion.FADE)) + scaleIn(tween(SuiMotion.MOVE, easing = SuiMotion.Ease), initialScale = 0.92f),
        exit = fadeOut(tween(SuiMotion.FADE)) + scaleOut(tween(SuiMotion.MOVE, easing = SuiMotion.Ease), targetScale = 0.96f),
    ) {
        last?.let { v ->
            ViewerScreen(v, vm::onIntent, if (v.fromPlan) binPick(v.path) else null) { path -> vm.openReader(path)?.let(::NasMediaSource) }
        }
    }
}

/** Hands a file to another app (gallery, player, PDF reader). */
private fun openWith(context: android.content.Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(view, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/**
 * The built-in viewer: photos, video, audio, text and PDF open inside the app,
 * from the phone or a NAS. Anything else can be handed to another app.
 */
@Composable
internal fun ViewerScreen(
    v: Viewing,
    onIntent: (ViewerIntent) -> Unit,
    binPick: BinPick? = null,
    mediaSource: (String) -> MediaDataSource?,
) {
    val c = LocalSui.current
    BackHandler { onIntent(ViewerIntent.Close) }
    val glass = LocalGlass.current.on
    // Glass: the photo fills the screen and the top bar floats over it as a dark glass capsule.
    // Tapping the picture hides the bar, and shows it again.
    var barShown by remember(v.path) { mutableStateOf(true) }
    val topBar: @Composable () -> Unit = {
        // Read inside, so the glass takes the viewer's dark colours.
        val barModifier = if (glass) {
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).glassSurface(SuiShape.pill, 8.dp).padding(horizontal = 2.dp, vertical = 2.dp)
        } else {
            Modifier.fillMaxWidth().padding(8.dp)
        }
            Row(barModifier, verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Outlined.Close, stringResource(R.string.settings_close)) { onIntent(ViewerIntent.Close) }
                Text(
                    v.name,
                    style = SuiType.label,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                v.file?.let { f ->
                    RoundIcon(Icons.Outlined.OpenInNew, stringResource(R.string.viewer_open_in_another_app)) {
                        onIntent(ViewerIntent.OpenWith(f))
                    }
                }
            }

    }
    val fromApp: @Composable () -> Unit = {
            // Opened from another app: say so, with its size.
            v.external?.let { ext ->
                Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
                    Row(
                        Modifier.clip(SuiShape.pill).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Info, null, tint = ViewerSoftWhite, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            ext.size?.let { stringResource(R.string.viewer_from_another_app_size, sizeLabel(it)) }
                                ?: stringResource(R.string.viewer_from_another_app),
                            style = SuiType.labelSm,
                            color = ViewerSoftWhite,
                        )
                    }
                }
            }

    }
    val content: @Composable () -> Unit = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val file = v.file
                when {
                    v.failed -> Text(
                        v.error ?: stringResource(R.string.viewer_can_t_open_this_file),
                        style = SuiType.body, color = Color.White, modifier = Modifier.padding(SuiSpace.section))
                    v.loading -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
                    ) {
                        CircularProgressIndicator(color = c.brand)
                        Text(
                            v.percent?.let { stringResource(R.string.viewer_loading_percent, it) } ?: stringResource(R.string.viewer_loading),
                            style = SuiType.label, color = Color.White)
                    }
                    v.kind == MediaKind.Video || v.kind == MediaKind.Audio -> MediaView(v, mediaSource)
                    file == null -> Text(stringResource(R.string.viewer_can_t_open_this_file), style = SuiType.body, color = Color.White)
                    v.kind == MediaKind.Image -> PhotoView(file)
                    v.kind == MediaKind.Text -> TextView(file)
                    v.kind == MediaKind.Pdf -> PdfView(file)
                    else -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(SuiSpace.pad),
                    ) {
                        Icon(iconForExtension(file.extension), null, tint = Color.White, modifier = Modifier.size(56.dp))
                        Text(stringResource(R.string.viewer_no_preview_for_this_type), style = SuiType.body, color = Color.White)
                        PillButton(stringResource(R.string.viewer_open_in_another_app), {
                            onIntent(ViewerIntent.OpenWith(file))
                        }, icon = Icons.Outlined.OpenInNew, primary = true)
                    }
                }
            }

    }
    if (!glass) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            topBar()
            fromApp()
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
            if (v.external != null) ExternalBar(v, onIntent)
            if (binPick != null) BinPickBar(binPick)
        }
        return
    }
    val backdrop = rememberGlassBackdrop()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
            Box(
                Modifier.weight(1f).fillMaxWidth().glassSource(backdrop, Color.Black)
                    .pointerInput(v.path) { detectTapGestures { barShown = !barShown } },
            ) { content() }
            if (v.external != null) ExternalBar(v, onIntent)
            if (binPick != null) BinPickBar(binPick)
        }
        AnimatedVisibility(barShown, Modifier.align(Alignment.TopCenter), enter = fadeIn(tween(SuiMotion.FADE)), exit = fadeOut(tween(SuiMotion.FADE))) {
            // The viewer is always dark, so its glass is the dark kind in either theme.
            CompositionLocalProvider(LocalSui provides SuiDark, LocalGlassBackdrop provides backdrop) {
                Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                    topBar()
                    fromApp()
                }
            }
        }
    }
}

private val ViewerSoftWhite = Color(0xFFE6E6E6)

/** Under a file from another app: start a chat about it, or keep a copy. */
@Composable
private fun ExternalBar(v: Viewing, onIntent: (ViewerIntent) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(start = SuiSpace.inner, end = SuiSpace.inner, top = SuiSpace.inner, bottom = SuiSpace.pad),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(
                stringResource(R.string.viewer_ask_about_it),
                { onIntent(ViewerIntent.AskAbout) },
                modifier = Modifier.weight(1f),
                icon = Icons.Outlined.AutoAwesome,
                primary = true,
            )
            val saved = v.savedTo != null
            val label = when {
                v.saving -> stringResource(R.string.viewer_saving_copy)
                saved -> stringResource(R.string.viewer_saved_copy)
                else -> stringResource(R.string.viewer_save_a_copy)
            }
            Row(
                Modifier.weight(1f).height(SuiSpace.tap).clip(SuiShape.pill).border(1.dp, Color.White.copy(alpha = 0.35f), SuiShape.pill)
                    .clickable(enabled = !v.saving && !saved, onClickLabel = label) { onIntent(ViewerIntent.SaveCopy) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (v.saving) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                } else {
                    Icon(if (saved) Icons.Outlined.Check else Icons.Outlined.Download, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(label, style = SuiType.label, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val note = when {
            v.saveFailed -> stringResource(R.string.viewer_save_failed)
            v.savedTo != null -> stringResource(R.string.viewer_saved_in, v.savedTo.substringBeforeLast('/').replace("/", " › "))
            else -> stringResource(R.string.viewer_external_note)
        }
        Text(
            note,
            style = SuiType.labelSm,
            color = if (v.saveFailed) Color(0xFFFFB184) else Color(0xFFB3B3B3),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(SuiSpace.tap).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(24.dp)) }
}

// ---- photo: pinch to zoom, drag to move ---------------------------------------------------

@Composable
private fun PhotoView(file: File) {
    val bmp by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                    val long = maxOf(info.size.width, info.size.height)
                    val scale = minOf(1f, 2560f / long)
                    if (scale < 1f) {
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1),
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    var zoom by remember(file) { mutableStateOf(1f) }
    var offset by remember(file) { mutableStateOf(Offset.Zero) }
    val img = bmp
    if (img == null) {
        CircularProgressIndicator(color = LocalSui.current.brand)
    } else {
        Image(
            img,
            contentDescription = file.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
                .pointerInput(file) {
                    detectTransformGestures { _, pan, gestureZoom, _ ->
                        zoom = (zoom * gestureZoom).coerceIn(1f, 6f)
                        offset = if (zoom == 1f) Offset.Zero else offset + pan
                    }
                }
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}

// ---- video and audio ------------------------------------------------------------------------

@Composable
private fun MediaView(v: Viewing, mediaSource: (String) -> MediaDataSource?) {
    val c = LocalSui.current
    val player = remember(v.path) { MediaPlayer() }
    var ready by remember(v.path) { mutableStateOf(false) }
    var playing by remember(v.path) { mutableStateOf(false) }
    var position by remember(v.path) { mutableStateOf(0) }
    var duration by remember(v.path) { mutableStateOf(0) }
    val cantPlay = stringResource(R.string.viewer_cant_play)
    var seeking by remember(v.path) { mutableStateOf<Float?>(null) }
    var aspect by remember(v.path) { mutableStateOf(16f / 9f) }
    var problem by remember(v.path) { mutableStateOf<String?>(null) }

    DisposableEffect(v.path) { onDispose { runCatching { player.release() } } }

    LaunchedEffect(v.path) {
        runCatching {
            val local = v.file
            if (local != null) {
                player.setDataSource(local.path)
            } else {
                // Plays straight from the NAS: only the parts being watched are read.
                val source = withContext(Dispatchers.IO) { mediaSource(v.path) } ?: error(cantPlay)
                player.setDataSource(source)
            }
            player.setOnVideoSizeChangedListener { _, w, h -> if (w > 0 && h > 0) aspect = w / h.toFloat() }
            player.setOnPreparedListener {
                duration = it.duration
                ready = true
                it.start()
                playing = true
            }
            player.setOnCompletionListener { playing = false }
            player.setOnErrorListener { _, _, _ ->
                problem = cantPlay
                true
            }
            player.prepareAsync()
        }.onFailure { problem = it.message ?: cantPlay }
    }
    LaunchedEffect(ready, playing) {
        while (ready && playing) {
            position = runCatching { player.currentPosition }.getOrDefault(position)
            delay(300)
        }
    }

    fun toggle() {
        if (!ready) return
        runCatching { if (playing) player.pause() else player.start() }
        playing = !playing
    }

    val mediaLabel = stringResource(if (v.kind == MediaKind.Video) R.string.a11y_video else R.string.a11y_audio)
    val positionLabel = stringResource(R.string.a11y_play_position)
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.weight(1f).fillMaxWidth().clickable(onClickLabel = stringResource(R.string.viewer_play_or_pause)) {
                toggle()
            }.semantics { contentDescription = mediaLabel },
            contentAlignment = Alignment.Center,
        ) {
            if (v.kind == MediaKind.Video) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(h: SurfaceHolder) {
                                    runCatching { player.setDisplay(h) }
                                }
                                override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) {}
                                override fun surfaceDestroyed(h: SurfaceHolder) {
                                    runCatching { player.setDisplay(null) }
                                }
                            })
                        }
                    },
                    modifier = Modifier.aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1f),
                )
            } else {
                Icon(Icons.Outlined.MusicNote, null, tint = c.brand, modifier = Modifier.size(96.dp))
            }
            when {
                problem != null -> Text(
                    problem.orEmpty(),
                    style = SuiType.body,
                    color = Color.White,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.6f)).padding(SuiSpace.pad),
                )
                !ready -> CircularProgressIndicator(color = c.brand)
                !playing -> Box(
                    Modifier.size(72.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.PlayArrow, stringResource(R.string.chat_play), tint = Color.White, modifier = Modifier.size(40.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = SuiSpace.pad, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(
                if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                if (playing) stringResource(R.string.viewer_pause) else stringResource(R.string.chat_play),
            ) {
                toggle()
            }
            Text(clock(seeking?.let { (it * duration).toInt() } ?: position), style = SuiType.bodySm, color = Color.White)
            Slider(
                value = seeking ?: if (duration > 0) position / duration.toFloat() else 0f,
                onValueChange = { seeking = it },
                onValueChangeFinished = {
                    seeking?.let { f ->
                        val to = (f * duration).toInt()
                        runCatching { player.seekTo(to) }
                        position = to
                    }
                    seeking = null
                },
                enabled = ready && duration > 0,
                colors = SliderDefaults.colors(
                    thumbColor = c.brand,
                    activeTrackColor = c.brand,
                    inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                ),
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { contentDescription = positionLabel },
            )
            Text(clock(duration), style = SuiType.bodySm, color = Color.White)
            Spacer(Modifier.width(8.dp))
        }
    }
}

private fun clock(ms: Int): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

// ---- text -------------------------------------------------------------------------------------

@Composable
private fun TextView(file: File) {
    val firstPart = stringResource(R.string.viewer_first_part_only)
    val cantRead = stringResource(R.string.viewer_cant_read)
    val text by produceState<String?>(null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                file.inputStream().use { input ->
                    val buf = ByteArray(200_000)
                    val n = input.read(buf).coerceAtLeast(0)
                    String(buf, 0, n, Charsets.UTF_8) + if (file.length() > n) "\n\n$firstPart" else ""
                }
            }.getOrDefault(cantRead)
        }
    }
    val t = text
    if (t == null) {
        CircularProgressIndicator(color = LocalSui.current.brand)
    } else {
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(SuiSpace.pad)) {
            Text(t, style = SuiType.mono, color = Color.White)
        }
    }
}

// ---- pdf --------------------------------------------------------------------------------------

@Composable
private fun PdfView(file: File) {
    val renderer = remember(file) {
        runCatching { PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) }.getOrNull()
    }
    val lock = remember(file) { Mutex() } // PdfRenderer shows one page at a time
    DisposableEffect(file) { onDispose { runCatching { renderer?.close() } } }
    if (renderer == null) {
        Text(stringResource(R.string.viewer_can_t_open_this_pdf), style = SuiType.body, color = Color.White)
        return
    }
    val pages = renderer.pageCount
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(pages) { index ->
            val page by produceState<ImageBitmap?>(null, file, index) {
                value = withContext(Dispatchers.IO) {
                    lock.withLock {
                        runCatching {
                            renderer.openPage(index).use { p ->
                                val w = 1080
                                val h = (w.toFloat() * p.height / p.width).toInt().coerceAtLeast(1)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(android.graphics.Color.WHITE)
                                p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bmp.asImageBitmap()
                            }
                        }.getOrNull()
                    }
                }
            }
            val img = page
            if (img !=
                null
            ) {
                Image(
                    img,
                    contentDescription = stringResource(R.string.viewer_page, index + 1),
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Box(Modifier.fillMaxWidth().height(420.dp).background(Color.White.copy(alpha = 0.08f)))
            }
        }
    }
}
