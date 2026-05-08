package com.example.firstcc.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.example.firstcc.ui.home.HomeScreen
import com.example.firstcc.ui.notebook.DiaryDetailScreen
import com.example.firstcc.ui.notebook.NotebookScreen
import com.example.firstcc.ui.profile.ProfileScreen

@Composable
fun AppNavGraph(navController: NavHostController, modifier: Modifier = Modifier) {
    NavHost(navController = navController, startDestination = BottomNavItem.Home.route, modifier = modifier) {
        composable(BottomNavItem.Home.route) {
            HomeScreen()
        }
        composable(BottomNavItem.Notebook.route) {
            NotebookScreen(
                onEntryClick = { entryId ->
                    navController.navigate("diary_detail/$entryId")
                }
            )
        }
        composable(
            route = "diary_detail/{entryId}",
            arguments = listOf(navArgument("entryId") { type = NavType.LongType })
        ) { backStack ->
            val entryId = backStack.arguments?.getLong("entryId") ?: return@composable
            DiaryDetailScreen(
                entryId = entryId,
                onBack = { navController.popBackStack() }
            )
        }
        composable(BottomNavItem.Profile.route) {
            ProfileScreen()
        }
    }
}
