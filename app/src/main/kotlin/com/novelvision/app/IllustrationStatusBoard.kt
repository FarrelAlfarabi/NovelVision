package com.novelvision.app

import com.novelvision.core.spend.BlockReason
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Why pictures are not coming, per book, so the reader can say so instead of spinning forever. */
sealed interface PictureBlock {
    data class Spend(val reason: BlockReason) : PictureBlock
    data object InvalidKey : PictureBlock
}

class IllustrationStatusBoard {
    private val blocks = MutableStateFlow<Map<Long, PictureBlock?>>(emptyMap())
    val all: StateFlow<Map<Long, PictureBlock?>> = blocks.asStateFlow()

    fun set(bookId: Long, block: PictureBlock?) = blocks.update { it + (bookId to block) }
}
