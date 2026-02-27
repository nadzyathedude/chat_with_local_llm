package com.example.myapplication.ui.navigation

sealed class Screen(val route: String) {
    data object ChatList : Screen("chat_list")
    data object Chat : Screen("chat/{chatId}") {
        fun createRoute(chatId: Long) = "chat/$chatId"
    }
    data object Settings : Screen("settings")
    data object Analyst : Screen("analyst")
}
