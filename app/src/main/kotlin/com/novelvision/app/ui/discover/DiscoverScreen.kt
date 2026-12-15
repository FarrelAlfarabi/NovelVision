package com.novelvision.app.ui.discover

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.novelvision.app.AppContainer
import com.novelvision.app.data.db.BookSource
import com.novelvision.app.ui.common.containerViewModel
import com.novelvision.core.catalog.CatalogBook
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

data class DiscoverState(
    val loading: Boolean = false,
    val results: List<CatalogBook> = emptyList(),
    val error: String? = null,
    val downloadingId: Int? = null
)

class DiscoverViewModel(private val c: AppContainer) : ViewModel() {
    val state = MutableStateFlow(DiscoverState())
    private val opened = Channel<Long>(Channel.BUFFERED)
    val openFlow = opened.receiveAsFlow()
    private var searchJob: Job? = null

    init { search("") }

    fun search(query: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            state.value = state.value.copy(loading = true, error = null)
            state.value = try {
                state.value.copy(loading = false, results = c.catalog.search(query))
            } catch (e: Exception) {
                state.value.copy(loading = false, error = e.message ?: "Search failed.")
            }
        }
    }

    fun download(book: CatalogBook) = viewModelScope.launch {
        state.value = state.value.copy(downloadingId = book.id, error = null)
        try {
            val bytes = c.catalog.download(book)
            opened.send(c.books.importBytes(bytes, "${book.title}.epub", BookSource.GUTENBERG))
        } catch (e: Exception) {
            state.value = state.value.copy(error = e.message ?: "Download failed.")
        } finally {
            state.value = state.value.copy(downloadingId = null)
        }
    }
}

/** Free public domain classics from Project Gutenberg: the books with no copyright risk. */
@Composable
fun DiscoverScreen(contentPadding: PaddingValues, onOpen: (Long) -> Unit) {
    val vm = containerViewModel { DiscoverViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { vm.openFlow.collect(onOpen) }

    Column(Modifier.fillMaxSize().padding(contentPadding).padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            placeholder = { Text("Search free classics: Sherlock, Dracula…") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.search(query) })
        )
        Text(
            "Public domain books from Project Gutenberg.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
        )
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp)) }
        Box(Modifier.fillMaxSize()) {
            if (state.loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(state.results, key = { it.id }) { book ->
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = state.downloadingId == null) { vm.download(book) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = book.coverUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.width(56.dp).height(84.dp).clip(RoundedCornerShape(8.dp))
                        )
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(book.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                            book.author?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        if (state.downloadingId == book.id) CircularProgressIndicator(Modifier.size(24.dp))
                        else TextButton(onClick = { vm.download(book) }, enabled = state.downloadingId == null) { Text("Read") }
                    }
                }
            }
        }
    }
}
