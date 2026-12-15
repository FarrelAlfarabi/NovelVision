package com.novelvision.core.spend

import com.novelvision.core.scenes.ScenePlan
import kotlin.test.Test
import kotlin.test.assertEquals

class IllustrationSchedulerTest {
    // 6 scenes of 10 cards each
    private val scenes = List(6) { ScenePlan(it, 0, it * 10, it * 10 + 9, 1000) }
    private val cost = 30_000L // $0.03
    private val limits = SpendLimits(perBookCapMicros = 3_000_000, dailyCapMicros = 1_000_000, lookAheadScenes = 2, wifiOnly = false)
    private val ok = SpendState(bookSpentMicros = 0, todaySpentMicros = 0, onWifi = true, hasApiKey = true)

    private fun decide(
        card: Int = 0,
        states: Map<Int, SceneImage> = emptyMap(),
        limits: SpendLimits = this.limits,
        state: SpendState = ok
    ) = IllustrationScheduler.decide(card, scenes, states, cost, limits, state)

    @Test
    fun `asks for the current scene first, then the next ones`() {
        assertEquals(Decision(listOf(2, 3, 4), null), decide(card = 25))
    }

    @Test
    fun `skips pictures that are ready or being made`() {
        val states = mapOf(2 to SceneImage(ImageState.READY), 3 to SceneImage(ImageState.GENERATING))
        assertEquals(listOf(4), decide(card = 25, states = states).generate)
    }

    @Test
    fun `retries failed pictures, but gives up after three tries`() {
        val states = mapOf(2 to SceneImage(ImageState.FAILED, attempts = 1), 3 to SceneImage(ImageState.FAILED, attempts = 3))
        assertEquals(listOf(2, 4), decide(card = 25, states = states).generate)
    }

    @Test
    fun `stops at the end of the book`() {
        assertEquals(listOf(5), decide(card = 55).generate)
    }

    @Test
    fun `nothing is made without an API key`() {
        assertEquals(Decision(emptyList(), BlockReason.NO_API_KEY), decide(state = ok.copy(hasApiKey = false)))
    }

    @Test
    fun `wifi only setting waits for wifi`() {
        val d = decide(limits = limits.copy(wifiOnly = true), state = ok.copy(onWifi = false))
        assertEquals(Decision(emptyList(), BlockReason.WAITING_FOR_WIFI), d)
    }

    @Test
    fun `the book cap is checked before spending, including the pictures about to be made`() {
        // 2.94 spent of 3.00: room for exactly two more 0.03 pictures.
        val d = decide(state = ok.copy(bookSpentMicros = 2_940_000))
        assertEquals(Decision(listOf(0, 1), BlockReason.BOOK_CAP_REACHED), d)
    }

    @Test
    fun `the daily cap applies across all books`() {
        val d = decide(state = ok.copy(todaySpentMicros = 1_000_000))
        assertEquals(Decision(emptyList(), BlockReason.DAILY_CAP_REACHED), d)
    }

    @Test
    fun `a zero cap means no limit`() {
        val d = decide(limits = limits.copy(perBookCapMicros = 0, dailyCapMicros = 0), state = ok.copy(bookSpentMicros = 99_000_000))
        assertEquals(listOf(0, 1, 2), d.generate)
    }
}
