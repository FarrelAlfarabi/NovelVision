package com.novelvision.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.novelvision.core.pace.ReadingPace
import com.novelvision.core.prompt.ImageStyle
import com.novelvision.core.spend.SpendLimits
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class AppSettings(
    /** fal.ai key. Stored only in app-private storage (backup is off). A production build should use a server instead. */
    val falApiKey: String = "",
    val picturesEnabled: Boolean = true,
    val style: ImageStyle = ImageStyle.STORYBOOK,
    val wordsPerMinute: Int = ReadingPace.DEFAULT_WPM,
    val autoplay: Boolean = false,
    val narration: Boolean = false,
    val wifiOnly: Boolean = false,
    val perBookCapUsd: Double = 3.0,
    val dailyCapUsd: Double = 2.0,
    val lookAheadScenes: Int = 2,
    val textScale: Float = 1f
) {
    val hasApiKey: Boolean get() = falApiKey.isNotBlank()

    fun spendLimits() = SpendLimits(
        perBookCapMicros = (perBookCapUsd * 1_000_000).toLong(),
        dailyCapMicros = (dailyCapUsd * 1_000_000).toLong(),
        lookAheadScenes = lookAheadScenes,
        wifiOnly = wifiOnly
    )
}

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val apiKey = stringPreferencesKey("fal_api_key")
        val pictures = booleanPreferencesKey("pictures_enabled")
        val style = stringPreferencesKey("style")
        val wpm = intPreferencesKey("wpm")
        val autoplay = booleanPreferencesKey("autoplay")
        val narration = booleanPreferencesKey("narration")
        val wifiOnly = booleanPreferencesKey("wifi_only")
        val bookCap = doublePreferencesKey("book_cap_usd")
        val dailyCap = doublePreferencesKey("daily_cap_usd")
        val lookAhead = intPreferencesKey("look_ahead")
        val textScale = doublePreferencesKey("text_scale")
    }

    val settings: Flow<AppSettings> = context.settingsStore.data.map { p ->
        val d = AppSettings()
        AppSettings(
            falApiKey = p[Keys.apiKey] ?: d.falApiKey,
            picturesEnabled = p[Keys.pictures] ?: d.picturesEnabled,
            style = ImageStyle.fromId(p[Keys.style]),
            wordsPerMinute = p[Keys.wpm] ?: d.wordsPerMinute,
            autoplay = p[Keys.autoplay] ?: d.autoplay,
            narration = p[Keys.narration] ?: d.narration,
            wifiOnly = p[Keys.wifiOnly] ?: d.wifiOnly,
            perBookCapUsd = p[Keys.bookCap] ?: d.perBookCapUsd,
            dailyCapUsd = p[Keys.dailyCap] ?: d.dailyCapUsd,
            lookAheadScenes = p[Keys.lookAhead] ?: d.lookAheadScenes,
            textScale = (p[Keys.textScale] ?: d.textScale.toDouble()).toFloat()
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(change: (AppSettings) -> AppSettings) {
        context.settingsStore.edit { p ->
            val d = AppSettings()
            val now = AppSettings(
                falApiKey = p[Keys.apiKey] ?: d.falApiKey,
                picturesEnabled = p[Keys.pictures] ?: d.picturesEnabled,
                style = ImageStyle.fromId(p[Keys.style]),
                wordsPerMinute = p[Keys.wpm] ?: d.wordsPerMinute,
                autoplay = p[Keys.autoplay] ?: d.autoplay,
                narration = p[Keys.narration] ?: d.narration,
                wifiOnly = p[Keys.wifiOnly] ?: d.wifiOnly,
                perBookCapUsd = p[Keys.bookCap] ?: d.perBookCapUsd,
                dailyCapUsd = p[Keys.dailyCap] ?: d.dailyCapUsd,
                lookAheadScenes = p[Keys.lookAhead] ?: d.lookAheadScenes,
                textScale = (p[Keys.textScale] ?: d.textScale.toDouble()).toFloat()
            )
            val next = change(now)
            p[Keys.apiKey] = next.falApiKey.trim()
            p[Keys.pictures] = next.picturesEnabled
            p[Keys.style] = next.style.id
            p[Keys.wpm] = ReadingPace(next.wordsPerMinute).wordsPerMinute
            p[Keys.autoplay] = next.autoplay
            p[Keys.narration] = next.narration
            p[Keys.wifiOnly] = next.wifiOnly
            p[Keys.bookCap] = next.perBookCapUsd.coerceAtLeast(0.0)
            p[Keys.dailyCap] = next.dailyCapUsd.coerceAtLeast(0.0)
            p[Keys.lookAhead] = next.lookAheadScenes.coerceIn(0, 10)
            p[Keys.textScale] = next.textScale.coerceIn(0.8f, 1.6f).toDouble()
        }
    }
}
