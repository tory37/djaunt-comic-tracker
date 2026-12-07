package com.djaunt.comictracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.djaunt.comictracker.ui.EditScreen
import com.djaunt.comictracker.ui.HomeScreen
import com.djaunt.comictracker.ui.ListScreen
import com.djaunt.comictracker.ui.theme.ComicTrackerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = (application as ComicTrackerApp).repository
        setContent {
            ComicTrackerTheme {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "home") {
                    composable("home") {
                        HomeScreen(
                            repo = repo,
                            onOpen = { nav.navigate("list/$it") },
                            onEdit = { nav.navigate("edit/$it") },
                            onNew = { nav.navigate("edit/new") },
                        )
                    }
                    composable("list/{id}") { entry ->
                        val id = entry.arguments?.getString("id").orEmpty()
                        ListScreen(
                            repo = repo,
                            listId = id,
                            onBack = { nav.popBackStack() },
                            onEdit = { nav.navigate("edit/$id") },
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
            }
        }
    }
}
