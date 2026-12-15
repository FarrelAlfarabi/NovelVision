package com.novelvision.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.novelvision.app.AppContainer
import com.novelvision.app.NovelVisionApp

/** Builds a ViewModel with the app container, without a DI framework. */
@Composable
inline fun <reified VM : ViewModel> containerViewModel(
    key: String? = null,
    crossinline create: (AppContainer) -> VM
): VM {
    val container = (LocalContext.current.applicationContext as NovelVisionApp).container
    return viewModel(key = key, factory = object : androidx.lifecycle.ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create(container) as T
    })
}

fun formatUsd(micros: Long): String = "$" + String.format(java.util.Locale.US, "%.2f", micros / 1_000_000.0)
