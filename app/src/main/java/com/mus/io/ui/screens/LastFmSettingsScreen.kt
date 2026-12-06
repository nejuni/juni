package com.nejuni.juni.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nejuni.juni.BuildConfig
import com.nejuni.juni.data.scrobbling.LastFM
import com.nejuni.juni.data.scrobbling.LastFmCredentialStore
import com.nejuni.juni.data.scrobbling.LastFmCredentials
import com.nejuni.juni.data.scrobbling.LastFmScrobbleQueue
import kotlinx.coroutines.launch

@Composable
fun LastFmSettingsScreen(contentPadding: PaddingValues = PaddingValues()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf(LastFmCredentialStore.read(context)) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(contentPadding).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Icon(Icons.Default.History, null); Text("Last.fm", style = MaterialTheme.typography.headlineSmall) }
        Text("Scrobbles are sent when a track reaches Last.fm’s play threshold. Juni does not upload your music files.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (saved.sessionKey.isNotBlank()) {
            Text("Signed in as ${saved.username}", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(enabled = !loading, onClick = { saved = saved.copy(enabled = !saved.enabled); LastFmCredentialStore.write(context, saved); if (saved.enabled) LastFmScrobbleQueue.schedule(context) }) { Text(if (saved.enabled) "Scrobbling on" else "Scrobbling off") }
                OutlinedButton(onClick = { LastFmScrobbleQueue.clear(context); LastFmCredentialStore.clear(context); LastFM.sessionKey = null; saved = LastFmCredentials(); message = "Signed out" }) { Text("Sign out") }
            }
        } else {
            OutlinedTextField(username, { username = it }, label = { Text("Last.fm username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(password, { password = it }, label = { Text("Last.fm password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Button(enabled = !loading && username.isNotBlank() && password.isNotBlank(), onClick = {
                loading = true
                scope.launch {
                    runCatching {
                        check(BuildConfig.LASTFM_API_KEY.isNotBlank() && BuildConfig.LASTFM_SECRET.isNotBlank()) { "This build has no Last.fm API credentials. Configure LASTFM_API_KEY and LASTFM_SECRET in GitHub Actions." }
                        LastFM.initialize(BuildConfig.LASTFM_API_KEY, BuildConfig.LASTFM_SECRET)
                        LastFM.getMobileSession(username.trim(), password).getOrThrow().session
                    }.onSuccess { session ->
                        LastFM.sessionKey = session.key
                        saved = LastFmCredentials(session.name, session.key, true)
                        LastFmCredentialStore.write(context, saved)
                        LastFmScrobbleQueue.schedule(context)
                        password = ""; message = "Signed in and scrobbling is on"
                    }.onFailure { message = it.message ?: "Last.fm sign-in failed" }
                    loading = false
                }
            }) { Text(if (loading) "Signing in…" else "Sign in") }
        }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
