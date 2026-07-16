package com.calltranscribe.app.ui.navigation

sealed class Screen(val route: String) {
    data object Consent : Screen("consent")
    data object Home : Screen("home")
    data object InCall : Screen("in_call")
    data object History : Screen("history")
    data object CallDetail : Screen("call_detail/{callId}") {
        fun createRoute(callId: String) = "call_detail/$callId"
    }
    data object Settings : Screen("settings")
}
