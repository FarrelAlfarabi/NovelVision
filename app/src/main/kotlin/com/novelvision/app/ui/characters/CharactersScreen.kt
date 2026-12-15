package com.novelvision.app.ui.characters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.novelvision.app.AppContainer
import com.novelvision.app.ui.common.containerViewModel
import com.novelvision.core.extract.BookCharacter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class CharactersViewModel(private val c: AppContainer, private val bookId: Long) : ViewModel() {
    val cast = MutableStateFlow<List<BookCharacter>?>(null)

    init { reload() }

    private fun reload() = viewModelScope.launch {
        cast.value = runCatching { c.books.prepared(bookId).cast.characters.take(20) }.getOrDefault(emptyList())
    }

    fun save(name: String, looks: String) = viewModelScope.launch {
        c.books.setLooks(bookId, name, looks)
        reload()
    }
}

/**
 * The cast the app found, and how each one looks in pictures. The reader can fix a look once
 * and every later picture uses it, which is the cheapest way to keep characters consistent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharactersScreen(bookId: Long, onBack: () -> Unit) {
    val vm = containerViewModel(key = "characters-$bookId") { CharactersViewModel(it, bookId) }
    val cast by vm.cast.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Characters") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }
            )
        }
    ) { inner ->
        val list = cast
        Box(Modifier.fillMaxSize().padding(inner)) {
            when {
                list == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                list.isEmpty() -> Text("No characters found in this book.", Modifier.align(Alignment.Center))
                else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    item {
                        Text(
                            "Names are never sent to the picture service, only these looks. Describe each character once " +
                                "(for example: young woman, long black hair, green coat) and new pictures will follow it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(list, key = { it.name }) { c -> CharacterRow(c, vm::save) }
                }
            }
        }
    }
}

@Composable
private fun CharacterRow(c: BookCharacter, onSave: (String, String) -> Unit) {
    var text by remember(c.looks) { mutableStateOf(c.looks.orEmpty()) }
    Column(Modifier.fillMaxWidth()) {
        Text("${c.name}  ·  ${c.mentions} mentions", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(90) },
            placeholder = { Text("How they look") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            trailingIcon = {
                TextButton(onClick = { onSave(c.name, text) }, enabled = text != c.looks.orEmpty()) { Text("Save") }
            }
        )
    }
}
