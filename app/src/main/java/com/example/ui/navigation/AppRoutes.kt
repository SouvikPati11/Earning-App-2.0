package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
sealed interface AppRoute {
    @Serializable data object Home : AppRoute
    @Serializable data object Earn : AppRoute
    @Serializable data object Ludo : AppRoute
    @Serializable data object Wallet : AppRoute
    @Serializable data object Profile : AppRoute
    @Serializable data object Tasks : AppRoute
    @Serializable data object Referral : AppRoute
    @Serializable data object Withdraw : AppRoute
    @Serializable data object Notifications : AppRoute
    @Serializable data object Support : AppRoute
    @Serializable data object TermsOfUse : AppRoute
    @Serializable data object PrivacyPolicy : AppRoute
    @Serializable data object Quiz : AppRoute
    @Serializable data object Leaderboards : AppRoute
    @Serializable data object Admin : AppRoute
    @Serializable data class LudoMatch(val roomId: String) : AppRoute
    @Serializable data class CustomCms(val pageId: String) : AppRoute
}
