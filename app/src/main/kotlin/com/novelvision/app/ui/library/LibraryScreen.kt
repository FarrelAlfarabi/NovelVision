package com.novelvision.app.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.novelvision.app.AppContainer
import com.novelvision.app.data.db.LibraryRow
import com.novelvision.app.ui.common.KenBurnsImage
import com.novelvision.app.ui.common.containerViewModel
import com.novelvision.app.ui.common.formatUsd
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface LibraryEvent {
    data class Open(val bookId: Long) : LibraryEvent
    data class Error(val message: String) : LibraryEvent
}

class LibraryViewModel(private val c: AppContainer) : ViewModel() {
    val books = c.books.library.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val busy = MutableStateFlow(false)
    private val events = Channel<LibraryEvent>(Channel.BUFFERED)
    val eventFlow = events.receiveAsFlow()

    fun import(uri: Uri) = run { c.books.importUri(uri) }
    fun importSample() = run { c.books.importSample() }

    fun delete(bookId: Long) = viewModelScope.launch {
        c.queue.cancel(bookId)
        c.books.delete(bookId)
    }

    private fun run(block: suspend () -> Long) = viewModelScope.launch {
        busy.value = true
        try {
            events.send(LibraryEvent.Open(block()))
        } catch (e: Exception) {
            events.send(LibraryEvent.Error(e.message ?: "Could not open this book."))
        } finally {
            busy.value = false
        }
    }
}

@Composable
fun LibraryScreen(
    contentPadding: PaddingValues,
    onOpen: (Long) -> Unit,
    onCharacters: (Long) -> Unit,
    onDiscover: () -> Unit
) {
    val vm = containerViewModel { LibraryViewModel(it) }
    val books by vm.books.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmDelete by remember { mutableStateOf<LibraryRow?>(null) }
    var menuFor by remember { mutableStateOf<LibraryRow?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri)
    }

    LaunchedEffect(Unit) {
        vm.eventFlow.collect { e ->
            when (e) {
                is LibraryEvent.Open -> onOpen(e.bookId)
                is LibraryEvent.Error -> snackbar.showSnackbar(e.message)
            }
        }
    }

    Scaffold(
        modifier = Modifier.padding(contentPadding),
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { picker.launch(arrayOf("application/epub+zip", "text/plain", "application/octet-stream")) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Add EPUB or TXT") }
            )
        }
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            val list = books
            when {
                list == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                list.isEmpty() -> EmptyLibrary(onSample = vm::importSample, onDiscover = onDiscover)
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(150.dp),
                    contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(list, key = { it.id }) { row ->
                        BookTile(row, onClick = { onOpen(row.id) }, onLongClick = { menuFor = row })
                    }
                }
            }
            if (busy) {
                Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text("Preparing your book…")
                    }
                }
            }
        }
    }

    menuFor?.let { row ->
        AlertDialog(
            onDismissRequest = { menuFor = null },
            title = { Text(row.title) },
            text = { Text("Spent on pictures: ${formatUsd(row.spentMicros)}") },
            confirmButton = {
                TextButton(onClick = { menuFor = null; onCharacters(row.id) }) { Text("Characters") }
            },
            dismissButton = {
                TextButton(onClick = { menuFor = null; confirmDelete = row }) { Text("Remove") }
            }
        )
    }
    confirmDelete?.let { row ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Remove this book?") },
            text = { Text("\"${row.title}\" and its pictures will be deleted from this phone. Pictures you paid for cannot be recovered.") },
            confirmButton = { TextButton(onClick = { vm.delete(row.id); confirmDelete = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Keep") } }
        )
    }
}

@Composable
private fun EmptyLibrary(onSample: () -> Unit, onDiscover: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Books that play like a feed", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Text(
            "Swipe through short cards with a picture for every scene. Add your own DRM-free EPUB or TXT, or pick a free classic.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onSample, modifier = Modifier.fillMaxWidth()) { Text("Try Alice in Wonderland") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onDiscover, modifier = Modifier.fillMaxWidth()) { Text("Browse free classics") }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookTile(row: LibraryRow, onClick: () -> Unit, onLongClick: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(9f / 14f)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF2E1F4A), Color(0xFF0E1726))))
        ) {
            if (row.coverPath != null) {
                KenBurnsImage(java.io.File(context.filesDir, row.coverPath), seed = row.id.toInt(), modifier = Modifier.fillMaxSize(), animate = false)
            } else {
                Text(
                    row.title,
                    fontFamily = FontFamily.Serif,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.align(Alignment.Center).padding(14.dp)
                )
            }
        }
        val progress = if (row.cardCount <= 1) 0f else row.lastCard.toFloat() / (row.cardCount - 1)
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        Text(row.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
        row.author?.let {
            Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
