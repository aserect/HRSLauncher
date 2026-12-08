package com.hrslauncher.ui

import com.hrslauncher.data.Category

sealed interface Screen {
    data object Boot : Screen
    data object Profiles : Screen
    data class EditProfile(val profileId: String?) : Screen
    data object Home : Screen
    data class Library(val category: Category) : Screen
    data class AddGame(val category: Category) : Screen
    data class Customize(val gameId: String) : Screen
    data object Settings : Screen
    data object Controller : Screen
    data object Search : Screen
    data object LockEditor : Screen
    data object Lights : Screen
    data object Online : Screen
}
