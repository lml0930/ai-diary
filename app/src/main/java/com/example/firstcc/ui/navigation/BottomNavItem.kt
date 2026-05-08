package com.example.firstcc.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.ui.graphics.vector.ImageVector

sealed class BottomNavItem(val route: String, val label: String, val icon: ImageVector) {
    object Home : BottomNavItem("home", "首页", Icons.Default.Home)
    object Notebook : BottomNavItem("notebook", "记事本", Icons.Default.List)
    object Profile : BottomNavItem("profile", "我的", Icons.Default.Person)

    companion object {
        val all = listOf(Home, Notebook, Profile)
    }
}
