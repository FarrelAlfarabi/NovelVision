package com.novelvision.app.ui.reader

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novelvision.app.PictureBlock
import com.novelvision.app.data.AppSettings
import com.novelvision.app.data.db.ImageStatus
import com.novelvision.app.ui.common.KenBurnsImage
import com.novelvision.app.ui.common.MoodBackdrop
import com.novelvision.app.ui.common.containerViewModel
import com.novelvision.app.ui.theme.ReadingText
import com.novelvision.core.cards.Card
import com.novelvision.core.pace.ReadingPace
import com.novelvision.core.pipeline.PreparedBook
import com.novelvision.core.spend.BlockReason
import com.novelvision.core.spend.IllustrationScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

/** Fraction of the screen the picture takes. Fixed, so text never jumps when a picture arrives. */
private const val PICTURE_FRACTION = 0.52f

@Composable
fun ReaderScreen(bookId: Long, onBack: () -> Unit, onCharacters: () -> Unit, onSettings: () -> Unit) {
    val vm = containerViewModel(key = "reader-$bookId") { ReaderViewModel(it, bookId) }
    val load by vm.load.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (val l = load) {
            ReaderLoad.Loading -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text("Opening your book…", color = Color.White)
            }
            is ReaderLoad.Failed -> Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(l.message, color = Color.White)
                TextButton(onClick = onBack) { Text("Back") }
            }
            is ReaderLoad.Ready -> StoryCards(vm, l.book, l.startCard, onBack, onCharacters, onSettings)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StoryCards(
    vm: ReaderViewModel,
    book: PreparedBook,
    startCard: Int,
    onBack: () -> Unit,
    onCharacters: () -> Unit,
    onSettings: () -> Unit
) {
    val settings = vm.settings.collectAsStateWithLifecycle().value ?: return
    val pictures by vm.pictures.collectAsStateWithLifecycle()
    val pager = rememberPagerState(initialPage = startCard, pageCount = { book.cards.size })
    var paused by remember { mutableStateOf(false) }
    var redrawScene by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    val narrator = remember { Narrator(context) }
    DisposableEffect(Unit) { onDispose { narrator.shutdown() } }
    val pace = remember(settings.wordsPerMinute) { ReadingPace(settings.wordsPerMinute) }

    // Save position and ask for pictures only once the swipe has settled.
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.distinctUntilChanged().collect { vm.onCardSettled(it) }
    }

    // Narration moves on when the voice finishes; autoplay moves on after the reading time.
    LaunchedEffect(pager.settledPage, settings.autoplay, settings.narration, paused) {
        if (paused) return@LaunchedEffect
        val card = book.cards[pager.settledPage]
        val next = pager.settledPage + 1
        if (settings.narration) {
            val spoke = narrator.speak(card.text, settings.wordsPerMinute)
            if (spoke && next < book.cards.size) pager.animateScrollToPage(next)
        } else {
            narrator.stop()
            if (settings.autoplay && next < book.cards.size) {
                delay(pace.millisFor(card))
                pager.animateScrollToPage(next)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        VerticalPager(state = pager, beyondViewportPageCount = 1, key = { it }) { page ->
            val card = book.cards[page]
            val scene = book.sceneOfCard(page)
            CardPage(
                card = card,
                chapterTitle = book.chapterTitles.getOrNull(card.chapterIndex),
                showChapterTitle = page == 0 || book.cards[page - 1].chapterIndex != card.chapterIndex,
                mood = scene?.let { book.descriptor(it.index).mood },
                sceneIndex = scene?.index ?: 0,
                pictures = pictures,
                settings = settings,
                vm = vm,
                onTap = { paused = !paused },
                onLongPressPicture = { scene?.let { redrawScene = it.index } },
                onOpenSettings = onSettings
            )
        }

        // Top bar
        Row(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xAA000000), Color.Transparent)))
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text(book.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                val left = pace.minutesLeftInChapter(book.cards, pager.currentPage)
                Text("$left min left in chapter", color = Color(0xCCFFFFFF), style = MaterialTheme.typography.labelSmall)
            }
        }

        // Action rail, like short-video apps
        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RailButton(onClick = { vm.setAutoplay(!settings.autoplay) }) {
                Icon(if (settings.autoplay) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (settings.autoplay) "Stop autoplay" else "Autoplay", tint = Color.White)
            }
            RailButton(onClick = { vm.setNarration(!settings.narration) }) {
                Icon(
                    if (settings.narration) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    if (settings.narration) "Stop reading aloud" else "Read aloud", tint = Color.White
                )
            }
            RailButton(onClick = onCharacters) { Icon(Icons.Filled.People, "Characters", tint = Color.White) }
        }

        if (paused && (settings.autoplay || settings.narration)) {
            Box(Modifier.align(Alignment.Center).size(72.dp).background(Color(0x88000000), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Pause, "Paused", tint = Color.White, modifier = Modifier.size(40.dp))
            }
        }

        // Book progress
        val progress = if (book.cards.size <= 1) 1f else pager.currentPage.toFloat() / (book.cards.size - 1)
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().height(3.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = Color(0x33FFFFFF)
        )
    }

    redrawScene?.let { scene ->
        AlertDialog(
            onDismissRequest = { redrawScene = null },
            title = { Text("Draw this picture again?") },
            text = { Text("A new picture for this scene will be made. This costs the same as a new picture.") },
            confirmButton = { TextButton(onClick = { vm.redraw(scene); redrawScene = null }) { Text("Redraw") } },
            dismissButton = { TextButton(onClick = { redrawScene = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun RailButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.size(46.dp).background(Color(0x66000000), CircleShape), contentAlignment = Alignment.Center) {
        IconButton(onClick = onClick) { content() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardPage(
    card: Card,
    chapterTitle: String?,
    showChapterTitle: Boolean,
    mood: String?,
    sceneIndex: Int,
    pictures: PictureUi?,
    settings: AppSettings,
    vm: ReaderViewModel,
    onTap: () -> Unit,
    onLongPressPicture: () -> Unit,
    onOpenSettings: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pictureHeight = maxHeight * PICTURE_FRACTION
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxWidth().height(pictureHeight)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onTap,
                        onLongClick = onLongPressPicture
                    )
            ) {
                Picture(sceneIndex, card.index, mood, pictures, settings, vm, onOpenSettings)
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(90.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                )
            }
            Column(
                Modifier.fillMaxWidth().weight(1f)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onTap
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(start = 22.dp, end = 64.dp, top = 4.dp, bottom = 28.dp)
            ) {
                if (showChapterTitle && chapterTitle != null) {
                    Text(
                        chapterTitle.uppercase(),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 1.5.sp,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
                Text(
                    card.text,
                    style = ReadingText.copy(
                        fontSize = ReadingText.fontSize * settings.textScale,
                        lineHeight = ReadingText.lineHeight * settings.textScale
                    )
                )
            }
        }
    }
}

@Composable
private fun Picture(
    sceneIndex: Int,
    cardIndex: Int,
    mood: String?,
    pictures: PictureUi?,
    settings: AppSettings,
    vm: ReaderViewModel,
    onOpenSettings: () -> Unit
) {
    val row = pictures?.images?.get(sceneIndex)
    val file = row?.filePath?.let { vm.imageFile(it) }
    if (row?.status == ImageStatus.READY && file != null) {
        if (file.exists()) {
            KenBurnsImage(file, seed = cardIndex, modifier = Modifier.fillMaxSize())
            return
        }
        LaunchedEffect(row.filePath) { vm.fileMissing(row.filePath!!) }
    }

    MoodBackdrop(mood, Modifier.fillMaxSize())
    if (!settings.picturesEnabled) return

    val block = pictures?.block
    val message: String?
    var action: (@Composable () -> Unit)? = null
    when {
        !settings.hasApiKey || block == PictureBlock.InvalidKey -> {
            message = if (block == PictureBlock.InvalidKey) "The picture service did not accept your key."
            else "Add your fal.ai key to see a picture for every scene."
            action = { Button(onClick = onOpenSettings) { Text("Open settings") } }
        }
        row?.status == ImageStatus.FAILED && row.attempts >= IllustrationScheduler.MAX_ATTEMPTS -> {
            message = "This picture could not be made."
            action = { Button(onClick = { vm.retry(sceneIndex) }) { Text("Try again") } }
        }
        block is PictureBlock.Spend && row?.status != ImageStatus.GENERATING -> message = when (block.reason) {
            BlockReason.WAITING_FOR_WIFI -> "Waiting for Wi-Fi to make pictures."
            BlockReason.BOOK_CAP_REACHED -> "Picture spending limit for this book reached."
            BlockReason.DAILY_CAP_REACHED -> "Today's picture spending limit reached."
            BlockReason.NO_API_KEY -> "Add your fal.ai key to see pictures."
        }.also {
            if (block.reason != BlockReason.WAITING_FOR_WIFI) action = { TextButton(onClick = onOpenSettings) { Text("Change limits") } }
        }
        else -> message = null
    }

    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (message == null) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                Spacer(Modifier.height(10.dp))
                Text("Painting this scene…", color = Color(0xCCFFFFFF), style = MaterialTheme.typography.bodySmall)
            } else {
                Text(message, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                action?.let { Spacer(Modifier.height(8.dp)); it() }
            }
        }
    }
}
