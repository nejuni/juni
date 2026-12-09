package com.nejuni.juni.ui

import androidx.compose.runtime.Composable
import com.nejuni.juni.data.settings.AppSettings

/** The shared pages' settings, answered from the phone's own stores. */
object AndroidAppUiHost : AppUiHost {
    override val swipeToPlayNext = AppSettings.swipeToPlayNext
    override val pinnedPlaylists = AppSettings.pinnedPlaylists
    override val librarySort = AppSettings.librarySort
    @Composable
    override fun downloadedIds(): Set<String> = emptySet()
}
