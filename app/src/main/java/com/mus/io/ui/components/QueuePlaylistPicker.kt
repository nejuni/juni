package com.nejuni.juni.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.nejuni.juni.R
import com.nejuni.juni.data.OfflinePlaylists
import com.nejuni.juni.data.model.Song
import com.nejuni.juni.data.model.UserPlaylist

/**
 * One picker transaction over a frozen queue selection for offline device playlists.
 */
@Composable
fun QueuePlaylistPicker(
    songs: List<Song>,
    onNotice: (String) -> Unit,
    onComplete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val selected = remember { songs.toList() }
    var submitted by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }

    val cancel: () -> Unit = {
        if (!submitted && !finished) {
            finished = true
            onDismiss()
        }
    }
    val complete: (Int, Int, Int) -> Unit = { added, alreadyThere, failed ->
        if (!finished) {
            finished = true
            val base = context.getString(R.string.queue_playlist_added, added, selected.size)
            onNotice(
                if (alreadyThere == 0 && failed == 0) base else context.getString(
                    R.string.queue_playlist_partial, base, 0, alreadyThere, failed,
                ),
            )
            onComplete()
        }
    }

    LaunchedEffect(Unit) {
        if (selected.isEmpty()) cancel()
    }
    if (submitted || finished || selected.isEmpty()) return

    val playlists by OfflinePlaylists.playlists.collectAsState()
    val choices = remember(playlists, context) {
        playlists.map { playlist ->
            UserPlaylist(
                playlistId = playlist.id,
                title = playlist.title,
                subtitle = context.resources.getQuantityString(
                    R.plurals.song_count_plural, playlist.songs.size, playlist.songs.size,
                ),
                thumbnailUrl = playlist.songs.firstNotNullOfOrNull { it.thumbnailUrl }
                    .takeUnless { playlist.isLiked },
            )
        }
    }

    PlaylistPickerSheet(
        playlists = choices,
        loading = false,
        songs = selected,
        offline = true,
        onDismiss = cancel,
        onAdd = { picked ->
            if (!submitted && !finished) {
                submitted = true
                val counts = addToDevicePlaylists(picked, selected)
                complete(counts.first, counts.second, counts.third)
            }
        },
        onCreate = { title, _ ->
            if (!submitted && !finished) {
                submitted = true
                val created = runCatching { OfflinePlaylists.create(title, selected) }.isSuccess
                val distinct = selected.distinctBy { it.localUri ?: it.videoId }.size
                if (created) complete(distinct, selected.size - distinct, 0)
                else complete(0, 0, selected.size)
            }
        },
    )
}

private fun addToDevicePlaylists(
    picked: List<UserPlaylist>,
    songs: List<Song>,
): Triple<Int, Int, Int> {
    val ids = picked.map { it.playlistId }.distinct()
    if (ids.isEmpty()) return Triple(0, 0, songs.size)
    val held = OfflinePlaylists.playlists.value.filter { it.id in ids }
        .map { playlist -> playlist.songs.mapNotNullTo(HashSet()) { it.localUri ?: it.videoId } }
    val distinct = songs.distinctBy { it.localUri ?: it.videoId }
    val alreadyThere = distinct.count { song ->
        val key = song.localUri ?: song.videoId
        held.isNotEmpty() && held.all { key in it }
    }
    if (runCatching { OfflinePlaylists.add(ids, songs) }.isFailure) return Triple(0, 0, songs.size)
    return Triple(distinct.size - alreadyThere, alreadyThere + songs.size - distinct.size, 0)
}
