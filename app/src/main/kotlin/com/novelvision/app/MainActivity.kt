package com.novelvision.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.novelvision.app.ui.characters.CharactersScreen
import com.novelvision.app.ui.discover.DiscoverScreen
import com.novelvision.app.ui.library.LibraryScreen
import com.novelvision.app.ui.reader.ReaderScreen
import com.novelvision.app.ui.settings.SettingsScreen
import com.novelvision.app.ui.theme.NovelVisionTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Book opened from another app ("Open with NovelVision"). */
    private val openBook = MutableStateFlow<Long?>(null)
    private val openError = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            NovelVisionTheme {
                val nav = rememberNavController()
                val pending by openBook.collectAsStateWithLifecycle()
                val error by openError.collectAsStateWithLifecycle()
                LaunchedEffect(pending) {
                    pending?.let { nav.navigate("reader/$it"); openBook.value = null }
                }
                LaunchedEffect(error) {
                    error?.let {
                        Toast.makeText(this@MainActivity, it, Toast.LENGTH_LONG).show()
                        openError.value = null
                    }
                }
                AppNavHost(nav)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val uri: Uri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        val container = (application as NovelVisionApp).container
        lifecycleScope.launch {
            runCatching { container.books.importUri(uri) }
                .onSuccess { openBook.value = it }
                .onFailure { openError.value = it.message }
        }
    }
}

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Library("library", "Library", Icons.AutoMirrored.Filled.MenuBook),
    Discover("discover", "Free classics", Icons.Filled.Explore),
    Settings("settings", "Settings", Icons.Filled.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppNavHost(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val tab = Tab.entries.firstOrNull { it.route == route }

    Scaffold(
        topBar = { if (tab != null) TopAppBar(title = { Text(if (tab == Tab.Library) "NovelVision" else tab.label) }) },
        bottomBar = {
            if (tab != null) NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = t == tab,
                        onClick = {
                            nav.navigate(t.route) {
                                popUpTo(Tab.Library.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label) }
                    )
                }
            }
        }
    ) { padding ->
        NavHost(nav, startDestination = Tab.Library.route) {
            composable(Tab.Library.route) {
                LibraryScreen(
                    contentPadding = padding,
                    onOpen = { nav.navigate("reader/$it") },
                    onCharacters = { nav.navigate("characters/$it") },
                    onDiscover = { nav.navigate(Tab.Discover.route) }
                )
            }
            composable(Tab.Discover.route) {
                DiscoverScreen(contentPadding = padding, onOpen = { nav.navigate("reader/$it") })
            }
            composable(Tab.Settings.route) { SettingsScreen(contentPadding = padding) }
            composable("reader/{bookId}", arguments = listOf(navArgument("bookId") { type = NavType.LongType })) { e ->
                val id = e.arguments!!.getLong("bookId")
                ReaderScreen(
                    bookId = id,
                    onBack = { nav.popBackStack() },
                    onCharacters = { nav.navigate("characters/$id") },
                    onSettings = { nav.navigate(Tab.Settings.route) }
                )
            }
            composable("characters/{bookId}", arguments = listOf(navArgument("bookId") { type = NavType.LongType })) { e ->
                CharactersScreen(bookId = e.arguments!!.getLong("bookId"), onBack = { nav.popBackStack() })
            }
        }
    }
}
