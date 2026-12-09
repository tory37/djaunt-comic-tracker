package com.djaunt.comictracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.djaunt.comictracker.ui.EditScreen
import com.djaunt.comictracker.ui.HomeScreen
import com.djaunt.comictracker.ui.ListScreen
import com.djaunt.comictracker.ui.SourcesScreen
import com.djaunt.comictracker.ui.SyncScreen
import com.djaunt.comictracker.ui.UpdateDialogs
import com.djaunt.comictracker.ui.theme.ComicTrackerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // White status-bar icons over the red masthead, in light and dark mode.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        val app = application as ComicTrackerApp
        val repo = app.repository
        val sync = app.sync
        val updater = app.updater
        setContent {
            ComicTrackerTheme {
                val nav = rememberNavController()
                val syncConfig by sync.config.collectAsStateWithLifecycle()
                val syncStatus by sync.status.collectAsStateWithLifecycle()
                val update by updater.state.collectAsStateWithLifecycle()
                NavHost(navController = nav, startDestination = "home") {
                    composable("home") {
                        HomeScreen(
                            repo = repo,
                            onOpen = { nav.navigate("list/$it") },
                            onEdit = { nav.navigate("edit/$it") },
                            onNew = { nav.navigate("edit/new") },
                            syncStatus = syncStatus.takeIf { syncConfig.connected },
                            onSync = { nav.navigate("sync") },
                            updateLabel = update.available?.let { "Install version ${it.versionName}" } ?: "Check for updates",
                            onUpdates = { if (update.available != null) updater.showPrompt() else updater.checkNow() },
                            onSources = { nav.navigate("sources") },
                        )
                    }
                    composable("sources") {
                        SourcesScreen(onBack = { nav.popBackStack() })
                    }
                    composable("sync") {
                        SyncScreen(sync = sync, onBack = { nav.popBackStack() })
                    }
                    composable("list/{id}") { entry ->
                        val id = entry.arguments?.getString("id").orEmpty()
                        ListScreen(
                            repo = repo,
                            listId = id,
                            onBack = { nav.popBackStack() },
                            onEdit = { nav.navigate("edit/$id") },
                            onSources = { nav.navigate("sources") },
                        )
                    }
                    composable("edit/{id}") { entry ->
                        val id = entry.arguments?.getString("id")?.takeUnless { it == "new" }
                        EditScreen(
                            repo = repo,
                            listId = id,
                            onDone = { savedId ->
                                nav.popBackStack()
                                if (id == null && savedId != null) nav.navigate("list/$savedId")
                            },
                        )
                    }
                }
                UpdateDialogs(updater)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val app = application as ComicTrackerApp
        app.sync.onAppOpened()
        app.updater.onAppOpened()
    }

    override fun onStop() {
        super.onStop()
        // Don't leave changes from the last few seconds waiting.
        (application as ComicTrackerApp).sync.requestSync(onlyIfChanged = true)
    }
}
