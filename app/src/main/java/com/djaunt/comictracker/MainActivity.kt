package com.djaunt.comictracker

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.NavType
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.djaunt.comictracker.ui.ReadingSettingsScreen
import com.djaunt.comictracker.ui.FollowScreen
import com.djaunt.comictracker.ui.ProgressScreen
import com.djaunt.comictracker.ui.SearchScreen
import com.djaunt.comictracker.ui.SeriesPickerScreen
import com.djaunt.comictracker.reading.Reading
import com.djaunt.comictracker.widget.UpNextWidget
import kotlinx.coroutines.flow.MutableStateFlow
import com.djaunt.comictracker.ui.EditScreen
import com.djaunt.comictracker.ui.HomeScreen
import com.djaunt.comictracker.ui.ListScreen
import com.djaunt.comictracker.ui.ListsScreen
import com.djaunt.comictracker.ui.LibraryScreen
import com.djaunt.comictracker.ui.SuperListScreen
import androidx.compose.runtime.remember
import com.djaunt.comictracker.ui.SourcesScreen
import com.djaunt.comictracker.ui.SyncScreen
import com.djaunt.comictracker.ui.UpdateDialogs
import com.djaunt.comictracker.ui.theme.ComicTrackerTheme

class MainActivity : ComponentActivity() {
    /** A list to open, from the home-screen widget. */
    private val openList = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openList.value = intent?.getStringExtra(UpNextWidget.EXTRA_LIST)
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
                            onReading = { nav.navigate("reading") },
                            onSearch = { nav.navigate("search") },
                            onProgress = { nav.navigate("progress") },
                            onLists = { nav.navigate("lists") },
                            onLibrary = { nav.navigate("library") },
                            onOpenAt = { id, key -> nav.navigate("list/$id?focus=${Uri.encode(key)}") },
                        )
                    }
                    composable("lists") {
                        ListsScreen(
                            repo = repo,
                            onBack = { nav.popBackStack() },
                            onOpen = { nav.navigate("list/$it") },
                            onEdit = { nav.navigate("edit/$it") },
                            onNew = { superList -> nav.navigate(if (superList) "edit/new?super=true" else "edit/new") },
                            onLibrary = { nav.navigate("library") },
                        )
                    }
                    composable(
                        "library?welcome={welcome}",
                        arguments = listOf(navArgument("welcome") { type = NavType.BoolType; defaultValue = false }),
                    ) { entry ->
                        LibraryScreen(
                            repo = repo,
                            welcome = entry.arguments?.getBoolean("welcome") == true,
                            onBack = { nav.popBackStack() },
                            onOpen = { nav.navigate("list/$it") },
                            onNew = { superList -> nav.navigate(if (superList) "edit/new?super=true" else "edit/new") },
                            onSync = { nav.navigate("sync") },
                        )
                    }
                    composable("search") {
                        SearchScreen(
                            repo = repo,
                            onBack = { nav.popBackStack() },
                            onOpen = { listId, key -> nav.navigate("list/$listId?focus=${Uri.encode(key)}") },
                        )
                    }
                    composable("progress") {
                        ProgressScreen(repo = repo, onBack = { nav.popBackStack() }, onOpen = { nav.navigate("list/$it") })
                    }
                    composable(
                        "follow/{id}?series={series}&label={label}",
                        arguments = listOf(
                            navArgument("series") { type = NavType.StringType; defaultValue = "" },
                            navArgument("label") { type = NavType.StringType; defaultValue = "" },
                        ),
                    ) { entry ->
                        val id = entry.arguments?.getString("id").orEmpty()
                        val series = entry.arguments?.getString("series").orEmpty().split('\n').filter { it.isNotEmpty() }
                        FollowScreen(
                            repo = repo,
                            listId = id,
                            series = series,
                            label = entry.arguments?.getString("label").orEmpty().ifEmpty { series.firstOrNull().orEmpty() },
                            onBack = { nav.popBackStack() },
                        )
                    }
                    composable("series/{id}") { entry ->
                        val id = entry.arguments?.getString("id").orEmpty()
                        SeriesPickerScreen(
                            repo = repo,
                            listId = id,
                            onBack = { nav.popBackStack() },
                            onPick = { series, label ->
                                nav.navigate("follow/$id?series=${Uri.encode(series.joinToString("\n"))}&label=${Uri.encode(label)}") {
                                    // Back from the series goes back to the list, not the picker.
                                    popUpTo("series/{id}") { inclusive = true }
                                }
                            },
                        )
                    }
                    composable("reading") {
                        ReadingSettingsScreen(onBack = { nav.popBackStack() })
                    }
                    composable("sources") {
                        SourcesScreen(onBack = { nav.popBackStack() })
                    }
                    composable("sync") {
                        SyncScreen(sync = sync, driveAuth = app.driveAuth, onBack = { nav.popBackStack() })
                    }
                    composable(
                        "list/{id}?focus={focus}",
                        arguments = listOf(navArgument("focus") { type = NavType.StringType; nullable = true; defaultValue = null }),
                    ) { entry ->
                        val id = entry.arguments?.getString("id").orEmpty()
                        val superList = remember(id) { repo.find(id)?.let { repo.parsed(it).isSuperList } == true }
                        if (superList) {
                            SuperListScreen(
                                repo = repo,
                                listId = id,
                                onBack = { nav.popBackStack() },
                                onOpen = { nav.navigate("list/$it") },
                                onOpenAt = { listId, key -> nav.navigate("list/$listId?focus=${Uri.encode(key)}") },
                                onEdit = { nav.navigate("edit/$id") },
                            )
                        } else {
                            ListScreen(
                                repo = repo,
                                listId = id,
                                onBack = { nav.popBackStack() },
                                onEdit = { nav.navigate("edit/$id") },
                                onSources = { nav.navigate("sources") },
                                onFollow = { nav.navigate("series/$id") },
                                focusKey = entry.arguments?.getString("focus"),
                            )
                        }
                    }
                    composable(
                        "edit/{id}?super={super}",
                        arguments = listOf(navArgument("super") { type = NavType.BoolType; defaultValue = false }),
                    ) { entry ->
                        val id = entry.arguments?.getString("id")?.takeUnless { it == "new" }
                        EditScreen(
                            repo = repo,
                            listId = id,
                            newSuperList = entry.arguments?.getBoolean("super") == true,
                            onDone = { savedId ->
                                nav.popBackStack()
                                if (id == null && savedId != null) nav.navigate("list/$savedId")
                            },
                        )
                    }
                }
                // A new phone starts at the library, to pick a reading order.
                LaunchedEffect(Unit) {
                    if (savedInstanceState == null && repo.state.value.lists.isEmpty() && !syncConfig.connected) {
                        nav.navigate("library?welcome=true")
                    }
                }
                // A list opened from the home-screen widget.
                LaunchedEffect(Unit) {
                    openList.collect { id ->
                        if (id != null && repo.find(id) != null) {
                            nav.popBackStack("home", inclusive = false)
                            nav.navigate("list/$id")
                        }
                        openList.value = null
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(UpNextWidget.EXTRA_LIST)?.let { openList.value = it }
    }

    override fun onStop() {
        super.onStop()
        // The widget shows what's up next: bring it up to date with what was read.
        UpNextWidget.updateAll(this)
        // So does the "Up next" notification, if you're reading on DC.
        Reading.refresh(this)
        // Don't leave changes from the last few seconds waiting.
        (application as ComicTrackerApp).sync.requestSync(onlyIfChanged = true)
    }
}
