package com.novelvision.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.novelvision.app.AppContainer
import com.novelvision.app.data.AppSettings
import com.novelvision.app.ui.common.containerViewModel
import com.novelvision.app.ui.common.formatUsd
import com.novelvision.core.image.FalPricing
import com.novelvision.core.pace.ReadingPace
import com.novelvision.core.pipeline.IllustrationService
import com.novelvision.core.prompt.ImageStyle
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val totalSpent = c.db.sceneImageDao().observeTotalSpent().stateIn(viewModelScope, SharingStarted.Eagerly, 0L)
    fun update(change: (AppSettings) -> AppSettings) = viewModelScope.launch { c.settings.update(change) }
}

@Composable
fun SettingsScreen(contentPadding: PaddingValues) {
    val vm = containerViewModel { SettingsViewModel(it) }
    val s = vm.settings.collectAsStateWithLifecycle().value ?: return
    val spent by vm.totalSpent.collectAsStateWithLifecycle()
    val perPicture = FalPricing.flux2Pro(IllustrationService.WIDTH, IllustrationService.HEIGHT)

    Column(
        Modifier.fillMaxSize().padding(contentPadding).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Section("Pictures")
        ToggleRow("Show pictures", "Turn off to read text only and spend nothing.", s.picturesEnabled) { v -> vm.update { it.copy(picturesEnabled = v) } }
        ApiKeyField(s.falApiKey) { key -> vm.update { it.copy(falApiKey = key) } }
        Text(
            "Pictures are made by FLUX.2 pro on fal.ai, about ${formatUsd(perPicture)} each, roughly one per 1,000 words " +
                "(about 90 for a full novel). Only a short scene description is sent, never the book text.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text("Style", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ImageStyle.entries.forEach { style ->
                FilterChip(selected = s.style == style, onClick = { vm.update { it.copy(style = style) } }, label = { Text(style.label) })
            }
        }
        Text(
            "Changing style draws new pictures for scenes you open next. Pictures in the old style are kept.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ToggleRow("Wi-Fi only", "Wait for Wi-Fi before making pictures.", s.wifiOnly) { v -> vm.update { it.copy(wifiOnly = v) } }

        Section("Spending limits")
        MoneyField("Limit per book (USD, 0 = none)", s.perBookCapUsd) { v -> vm.update { it.copy(perBookCapUsd = v) } }
        MoneyField("Limit per day (USD, 0 = none)", s.dailyCapUsd) { v -> vm.update { it.copy(dailyCapUsd = v) } }
        Text("Pictures ready ahead of you: ${s.lookAheadScenes} scenes", style = MaterialTheme.typography.bodyMedium)
        Slider(value = s.lookAheadScenes.toFloat(), onValueChange = { v -> vm.update { it.copy(lookAheadScenes = v.toInt()) } }, valueRange = 0f..5f, steps = 4)
        Text("Spent so far on this phone: ${formatUsd(spent)}", style = MaterialTheme.typography.bodyMedium)

        Section("Reading")
        Text("Reading speed: ${s.wordsPerMinute} words per minute", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = s.wordsPerMinute.toFloat(),
            onValueChange = { v -> vm.update { it.copy(wordsPerMinute = (v / 10).toInt() * 10) } },
            valueRange = ReadingPace.MIN_WPM.toFloat()..ReadingPace.MAX_WPM.toFloat()
        )
        ToggleRow("Autoplay", "Move to the next card when your reading time is up.", s.autoplay) { v -> vm.update { it.copy(autoplay = v) } }
        ToggleRow("Read aloud", "Narrate each card with the phone's voice and move on when done.", s.narration) { v -> vm.update { it.copy(narration = v) } }
        Text("Text size: ${(s.textScale * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
        Slider(value = s.textScale, onValueChange = { v -> vm.update { it.copy(textScale = v) } }, valueRange = 0.8f..1.6f)

        Section("Privacy")
        Text(
            "Books, positions and pictures stay on this phone and are left out of cloud backup. " +
                "Your pictures are private to you. Only DRM-free books can be opened.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Section(title: String) {
    HorizontalDivider(Modifier.padding(top = 8.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun ToggleRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ApiKeyField(saved: String, onSave: (String) -> Unit) {
    var text by remember(saved) { mutableStateOf(saved) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("fal.ai API key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = { onSave(text) }, enabled = text != saved) { Text("Save") }
    }
}

@Composable
private fun MoneyField(label: String, value: Double, onSave: (Double) -> Unit) {
    var text by remember(value) { mutableStateOf(String.format(java.util.Locale.US, "%.2f", value)) }
    LaunchedEffect(text) {
        text.toDoubleOrNull()?.let { if (it != value && it >= 0) onSave(it) }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it.filter { ch -> ch.isDigit() || ch == '.' } },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth()
    )
}
