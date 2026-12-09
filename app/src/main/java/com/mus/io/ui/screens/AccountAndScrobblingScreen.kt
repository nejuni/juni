package com.nejuni.juni.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nejuni.juni.R
import com.nejuni.juni.data.scrobbling.LastFM
import com.nejuni.juni.data.settings.AppSettings
import com.nejuni.juni.ui.components.LiquidSwitch
import com.nejuni.juni.ui.components.JuniGlassBackdrop
import com.nejuni.juni.ui.components.liquidGlass
import com.nejuni.juni.ui.icons.SfIcons
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Last.fm scrobbling account and timing settings. */
@Composable
fun AccountAndScrobblingScreen(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lastfmEnabled by AppSettings.lastfmEnabled.collectAsStateWithLifecycle()
    val lastfmUsername by AppSettings.lastfmUsername.collectAsStateWithLifecycle()
    val lastfmSessionKey by AppSettings.lastfmSessionKey.collectAsStateWithLifecycle()
    val lastfmScrobbleEnabled by AppSettings.lastfmScrobbleEnabled.collectAsStateWithLifecycle()
    val lastfmNowPlayingEnabled by AppSettings.lastfmNowPlaying.collectAsStateWithLifecycle()
    val lastfmPrimaryArtistOnly by AppSettings.lastfmPrimaryArtistOnly.collectAsStateWithLifecycle()
    val scrobbleMinDuration by AppSettings.scrobbleMinDuration.collectAsStateWithLifecycle()
    val scrobbleDelayPercent by AppSettings.scrobbleDelayPercent.collectAsStateWithLifecycle()
    val scrobbleDelaySeconds by AppSettings.scrobbleDelaySeconds.collectAsStateWithLifecycle()

    var showLastfmLoginDialog by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        JuniGlassBackdrop(Modifier.matchParentSize())
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(contentPadding),
        ) {
            SettingsPageTitle(stringResource(R.string.scrobbling))

            if (AppSettings.scrobblingAvailable) {
                SettingsGroup(
                    header = stringResource(R.string.scrobbling),
                    topSpacing = 0.dp,
                ) {
                    SettingsRow(
                        icon = SfIcons.History,
                        title = "Last.fm",
                        subtitle = if (lastfmSessionKey.isNotBlank()) {
                            stringResource(R.string.signed_in_as, lastfmUsername)
                        } else {
                            stringResource(R.string.tap_to_sign_in)
                        },
                        trailing = {
                            LiquidSwitch(
                                checked = lastfmEnabled,
                                onCheckedChange = { checked ->
                                    if (checked && lastfmSessionKey.isBlank()) {
                                        showLastfmLoginDialog = true
                                    } else {
                                        AppSettings.setLastfmEnabled(checked)
                                    }
                                },
                            )
                        },
                        onClick = {
                            if (lastfmSessionKey.isNotBlank()) {
                                AppSettings.setLastfmSessionKey("")
                                AppSettings.setLastfmUsername("")
                                AppSettings.setLastfmEnabled(false)
                                AppSettings.setLastfmScrobbleEnabled(false)
                                AppSettings.setLastfmNowPlaying(false)
                            } else {
                                showLastfmLoginDialog = true
                            }
                        },
                    )
                    if (lastfmEnabled && lastfmSessionKey.isNotBlank()) {
                        RowDivider()
                        SettingsRow(
                            icon = SfIcons.GraphicEq,
                            title = stringResource(R.string.scrobble_tracks),
                            subtitle = stringResource(R.string.scrobble_tracks_subtitle),
                            trailing = {
                                LiquidSwitch(
                                    checked = lastfmScrobbleEnabled,
                                    onCheckedChange = AppSettings::setLastfmScrobbleEnabled,
                                )
                            },
                            onClick = { AppSettings.setLastfmScrobbleEnabled(!lastfmScrobbleEnabled) },
                        )
                        RowDivider()
                        SettingsRow(
                            icon = SfIcons.GraphicEq,
                            title = stringResource(R.string.scrobble_primary_artist_only),
                            subtitle = stringResource(R.string.scrobble_primary_artist_only_subtitle),
                            trailing = {
                                LiquidSwitch(
                                    checked = lastfmPrimaryArtistOnly,
                                    onCheckedChange = AppSettings::setLastfmPrimaryArtistOnly,
                                )
                            },
                            onClick = { AppSettings.setLastfmPrimaryArtistOnly(!lastfmPrimaryArtistOnly) },
                        )
                        RowDivider()
                        SettingsRow(
                            icon = SfIcons.GraphicEq,
                            title = stringResource(R.string.now_playing),
                            subtitle = stringResource(R.string.lastfm_now_playing_subtitle),
                            trailing = {
                                LiquidSwitch(
                                    checked = lastfmNowPlayingEnabled,
                                    onCheckedChange = AppSettings::setLastfmNowPlaying,
                                )
                            },
                            onClick = { AppSettings.setLastfmNowPlaying(!lastfmNowPlayingEnabled) },
                        )
                    }
                }

                if (lastfmEnabled && lastfmSessionKey.isNotBlank()) {
                    SettingsGroup(header = stringResource(R.string.scrobble_timing)) {
                        SliderRow(
                            icon = SfIcons.Tune,
                            title = stringResource(R.string.min_song_duration),
                            subtitle = stringResource(R.string.min_song_duration_subtitle),
                            value = "${scrobbleMinDuration}s",
                            sliderValue = scrobbleMinDuration.toFloat(),
                            onSliderValue = { AppSettings.setScrobbleMinDuration(it.roundToInt()) },
                            valueRange = 15f..120f,
                            steps = 20,
                        )
                        RowDivider()
                        SliderRow(
                            icon = SfIcons.Tune,
                            title = stringResource(R.string.scrobble_delay),
                            subtitle = stringResource(R.string.scrobble_delay_subtitle),
                            value = "${(scrobbleDelayPercent * 100).roundToInt()}%",
                            sliderValue = scrobbleDelayPercent,
                            onSliderValue = { AppSettings.setScrobbleDelayPercent(it) },
                            valueRange = 0.1f..1.0f,
                            steps = 8,
                        )
                        RowDivider()
                        SliderRow(
                            icon = SfIcons.Tune,
                            title = stringResource(R.string.max_delay),
                            subtitle = stringResource(R.string.max_delay_subtitle),
                            value = "${scrobbleDelaySeconds}s",
                            sliderValue = scrobbleDelaySeconds.toFloat(),
                            onSliderValue = { AppSettings.setScrobbleDelaySeconds(it.roundToInt()) },
                            valueRange = 30f..300f,
                            steps = 26,
                        )
                    }
                }
            } else {
                SettingsGroup(
                    header = stringResource(R.string.scrobbling),
                    topSpacing = 0.dp,
                ) {
                    SettingsRow(
                        icon = SfIcons.History,
                        title = "Last.fm",
                        subtitle = stringResource(R.string.back_in_future_version),
                        enabled = false,
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showLastfmLoginDialog) {
        var usernameInput by remember { mutableStateOf("") }
        var passwordInput by remember { mutableStateOf("") }
        var lastfmError by remember { mutableStateOf<String?>(null) }
        var lastfmLoading by remember { mutableStateOf(false) }
        Dialog(
            onDismissRequest = { if (!lastfmLoading) showLastfmLoginDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            val shape = RoundedCornerShape(30.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .padding(horizontal = 24.dp)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.18f), shape)
                    .liquidGlass(shape)
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f), shape)
                    .padding(horizontal = 24.dp, vertical = 22.dp),
            ) {
                Text(
                    text = stringResource(R.string.lastfm_login),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 18.dp),
                )
                    if (lastfmError != null) {
                        Text(
                            text = lastfmError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(bottom = 10.dp),
                        )
                    }
                    OutlinedTextField(
                        value = usernameInput,
                        onValueChange = { usernameInput = it },
                        label = { Text(stringResource(R.string.username)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                            unfocusedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
                            cursorColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text(stringResource(R.string.password)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                            unfocusedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
                            cursorColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = { showLastfmLoginDialog = false },
                        enabled = !lastfmLoading,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    ) { Text(stringResource(R.string.cancel)) }
                    TextButton(
                        onClick = {
                            lastfmLoading = true
                            lastfmError = null
                            scope.launch {
                                try {
                                    LastFM.initialize(
                                        apiKey = AppSettings.lastfmApiKey.value,
                                        secret = AppSettings.lastfmSecret.value,
                                    )
                                    LastFM.getMobileSession(usernameInput.trim(), passwordInput)
                                        .onSuccess { auth ->
                                            AppSettings.setLastfmSessionKey(auth.session.key)
                                            AppSettings.setLastfmUsername(auth.session.name)
                                            AppSettings.setLastfmEnabled(true)
                                            AppSettings.setLastfmScrobbleEnabled(true)
                                            showLastfmLoginDialog = false
                                        }
                                        .onFailure { e ->
                                            lastfmError = e.message ?: context.getString(R.string.login_failed)
                                        }
                                } catch (e: Exception) {
                                    lastfmError = e.message ?: context.getString(R.string.login_failed)
                                } finally {
                                    lastfmLoading = false
                                }
                            }
                        },
                        enabled = !lastfmLoading && usernameInput.isNotBlank() && passwordInput.isNotBlank(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                    ) {
                        Text(stringResource(if (lastfmLoading) R.string.signing_in else R.string.sign_in))
                    }
                }
            }
        }
    }
}
