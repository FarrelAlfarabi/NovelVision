package com.novelvision.app.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.novelvision.app.AppContainer
import com.novelvision.app.PictureBlock
import com.novelvision.app.data.AppSettings
import com.novelvision.app.data.db.SceneImageEntity
import com.novelvision.core.pipeline.PreparedBook
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ReaderLoad {
    data object Loading : ReaderLoad
    data class Failed(val message: String) : ReaderLoad
    data class Ready(val book: PreparedBook, val startCard: Int) : ReaderLoad
}

data class PictureUi(
    val settings: AppSettings,
    val images: Map<Int, SceneImageEntity>,
    val block: PictureBlock?
)

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModel(private val c: AppContainer, private val bookId: Long) : ViewModel() {
    val load = MutableStateFlow<ReaderLoad>(ReaderLoad.Loading)
    private var lastRequestedScene = -1

    val settings: StateFlow<AppSettings?> = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val pictures: StateFlow<PictureUi?> = settings.filterNotNull().flatMapLatest { s ->
        combine(
            c.db.sceneImageDao().observeForBook(bookId, s.style.id),
            c.status.all.map { it[bookId] }
        ) { rows, block -> PictureUi(s, rows.associateBy { it.sceneIndex }, block) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch {
            load.value = try {
                val entity = c.books.get(bookId) ?: error("This book is no longer in your library.")
                val book = c.books.prepared(bookId)
                val start = entity.lastCard.coerceIn(0, (book.cards.size - 1).coerceAtLeast(0))
                ReaderLoad.Ready(book, start).also { onCardSettled(start, force = true) }
            } catch (e: Exception) {
                ReaderLoad.Failed(e.message ?: "Could not open this book.")
            }
        }
    }

    /** Saves the position, and asks for pictures when the reader enters a new scene. */
    fun onCardSettled(card: Int, force: Boolean = false) {
        val book = (load.value as? ReaderLoad.Ready)?.book
        viewModelScope.launch {
            c.books.saveProgress(bookId, card)
            val scene = (book ?: c.books.prepared(bookId)).sceneOfCard(card)?.index ?: return@launch
            if (force || scene != lastRequestedScene) {
                lastRequestedScene = scene
                requestPictures()
            }
        }
    }

    private suspend fun requestPictures() {
        val s = c.settings.current()
        if (s.picturesEnabled) c.queue.request(bookId, s.wifiOnly)
    }

    fun retry(scene: Int) = viewModelScope.launch {
        val s = c.settings.current()
        c.db.sceneImageDao().resetFailed(bookId, scene, s.style.id, System.currentTimeMillis())
        c.status.set(bookId, null)
        requestPictures()
    }

    /** Paid: throws the picture away and draws it again. */
    fun redraw(scene: Int) = viewModelScope.launch {
        val s = c.settings.current()
        val old = c.db.sceneImageDao().discardForRedraw(bookId, scene, s.style.id, System.currentTimeMillis())
        old?.let { c.files.delete(it) }
        requestPictures()
    }

    /** A READY row whose file is gone (storage cleared): reset it so it is drawn again. */
    fun fileMissing(path: String) = viewModelScope.launch {
        c.db.sceneImageDao().resetMissingFile(path, System.currentTimeMillis())
        requestPictures()
    }

    fun setAutoplay(on: Boolean) = viewModelScope.launch { c.settings.update { it.copy(autoplay = on) } }
    fun setNarration(on: Boolean) = viewModelScope.launch { c.settings.update { it.copy(narration = on) } }
    fun imageFile(relative: String) = c.files.absolute(relative)
}
