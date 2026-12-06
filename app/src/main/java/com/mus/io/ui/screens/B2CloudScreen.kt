package com.nejuni.juni.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nejuni.juni.data.cloud.B2CloudRepository
import com.nejuni.juni.data.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun B2CloudScreen(onPlay: (Song) -> Unit, contentPadding: PaddingValues = PaddingValues()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var accounts by remember { mutableStateOf(B2CloudRepository.accounts(context)) }
    var selected by remember { mutableStateOf(accounts.firstOrNull()) }
    var prefix by remember { mutableStateOf("") }
    var folders by remember { mutableStateOf(emptyList<String>()) }
    var songs by remember { mutableStateOf(emptyList<Song>()) }
    var status by remember { mutableStateOf("Add a private B2 bucket to start.") }
    var loading by remember { mutableStateOf(false) }
    var scanJob by remember { mutableStateOf<Job?>(null) }
    var addDialog by remember { mutableStateOf(false) }
    var pendingUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var passwordDialog by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    fun playSong(song: Song) {
        // The track index is committed before metadata extraction starts, so
        // playback can take priority without losing the songs already listed.
        // Cancel the remaining remote artwork/lyrics reads to free the B2
        // connection for the audio stream.
        scanJob?.cancel()
        scanJob = null
        status = "Metadata scan paused for playback"
        onPlay(song)
    }
    LaunchedEffect(selected?.id, prefix) {
        val account = selected ?: return@LaunchedEffect
        loading = true
        runCatching { B2CloudRepository.browse(context, account, prefix) }
            .onSuccess { (f, s) -> folders = f; songs = s; status = "${f.size} folders · ${s.size} tracks in this folder" }
            .onFailure { status = it.message ?: "Could not open this B2 folder." }
        loading = false
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        pendingUri = uri; importing = false; password = ""; passwordDialog = uri != null
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingUri = uri; importing = true; password = ""; passwordDialog = uri != null
    }
    Column(Modifier.fillMaxSize().padding(contentPadding).padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Cloud, null)
            Spacer(Modifier.width(12.dp))
            Text("Cloud · Backblaze B2", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) { Text("Import") }
            TextButton(onClick = { exportLauncher.launch("juni-b2-accounts.junib2") }) { Text("Export") }
            TextButton(onClick = { addDialog = true }) { Text("Add bucket") }
        }
        Text("Private buckets · streamed, not downloaded", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        if (accounts.isNotEmpty()) {
            var expanded by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { expanded = true }) { Text(selected?.let { "${it.label} · ${it.bucketName}" } ?: "Choose bucket") }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    accounts.forEach { account -> DropdownMenuItem(text = { Text("${account.label} · ${account.bucketName}") }, onClick = { selected = account; prefix = ""; expanded = false }) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (prefix.isNotEmpty()) TextButton(onClick = { prefix = prefix.substringBeforeLast('/', "") + if ('/' in prefix.trimEnd('/')) "/" else "" }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null); Text("Up") }
                Text(status, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(enabled = !loading, onClick = {
                    selected?.let { account ->
                        scanJob?.cancel()
                        scanJob = scope.launch {
                            loading = true
                            try {
                                val indexed = B2CloudRepository.scan(
                                    context = context,
                                    account = account,
                                    onProgress = { message ->
                                        withContext(Dispatchers.Main.immediate) { status = message }
                                    },
                                    onIndexed = {
                                        val (updatedFolders, updatedSongs) = B2CloudRepository.browse(context, account, prefix)
                                        withContext(Dispatchers.Main.immediate) {
                                            folders = updatedFolders
                                            songs = updatedSongs
                                        }
                                    },
                                )
                                val (updatedFolders, updatedSongs) = B2CloudRepository.browse(context, account, prefix)
                                folders = updatedFolders
                                songs = updatedSongs
                                status = "Indexed $indexed audio tracks"
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                status = error.message ?: "Scan failed"
                            } finally {
                                loading = false
                            }
                        }
                    }
                }) { Text(if (loading) "Scanning…" else "Scan") }
            }
            LazyColumn(Modifier.weight(1f)) {
                items(folders, key = { "folder:$it" }) { folder -> ListItem(headlineContent = { Text(folder.removePrefix(prefix).trimEnd('/')) }, leadingContent = { Icon(Icons.Default.Folder, null) }, modifier = Modifier.clickable { prefix = folder }) }
                items(songs, key = { it.videoId }) { song -> ListItem(headlineContent = { Text(song.title) }, supportingContent = { Text(song.artist) }, leadingContent = { Icon(Icons.Default.MusicNote, null) }, trailingContent = { IconButton(onClick = { playSong(song) }) { Icon(Icons.Default.PlayArrow, "Play") } }, modifier = Modifier.clickable { playSong(song) }) }
            }
        } else Text(status, modifier = Modifier.padding(top = 28.dp))
    }
    if (addDialog) AddB2Dialog(onDismiss = { addDialog = false }, onAdd = { label, bucket, keyId, key ->
        addDialog = false; loading = true
        scope.launch { runCatching { B2CloudRepository.addAccount(context, label, bucket, keyId, key) }.onSuccess { accounts = B2CloudRepository.accounts(context); selected = it; prefix = ""; status = "Bucket connected. Scan to index its audio." }.onFailure { status = it.message ?: "Could not connect to B2." }; loading = false }
    })
    if (passwordDialog) AlertDialog(
        onDismissRequest = { passwordDialog = false; password = "" },
        title = { Text(if (importing) "Decrypt B2 accounts" else "Protect B2 export") },
        text = { Column { Text("Use a password with at least 10 characters. Keep it safe; Juni cannot recover it."); Spacer(Modifier.height(8.dp)); OutlinedTextField(password, { password = it }, label = { Text("Export password") }, singleLine = true) } },
        confirmButton = { TextButton(enabled = password.length >= 10, onClick = {
            val uri = pendingUri ?: return@TextButton
            val secret = password.toCharArray(); passwordDialog = false; password = ""; loading = true
            scope.launch {
                runCatching { if (importing) B2CloudRepository.importEncrypted(context, uri, secret) else { B2CloudRepository.exportEncrypted(context, uri, secret); 0 } }
                    .onSuccess { status = if (importing) "Imported $it B2 account(s)" else "Encrypted account export saved"; accounts = B2CloudRepository.accounts(context); selected = accounts.firstOrNull() }
                    .onFailure { status = it.message ?: "B2 credential transfer failed" }
                secret.fill('\u0000'); loading = false
            }
        }) { Text(if (importing) "Import" else "Export") } },
        dismissButton = { TextButton(onClick = { passwordDialog = false }) { Text("Cancel") } },
    )
}

@Composable
private fun AddB2Dialog(onDismiss: () -> Unit, onAdd: (String, String, String, String) -> Unit) {
    var label by remember { mutableStateOf("") }; var bucket by remember { mutableStateOf("") }
    var keyId by remember { mutableStateOf("") }; var key by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Connect private B2 bucket") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(label, { label = it }, label = { Text("Account label") }, singleLine = true)
            OutlinedTextField(bucket, { bucket = it }, label = { Text("Bucket name") }, singleLine = true)
            OutlinedTextField(keyId, { keyId = it }, label = { Text("Application key ID") }, singleLine = true)
            OutlinedTextField(key, { key = it }, label = { Text("Application key") }, singleLine = true)
            Text("Use a bucket-scoped, read-only B2 key with listFiles and readFiles permissions.", style = MaterialTheme.typography.bodySmall)
        } }, confirmButton = { TextButton(onClick = { onAdd(label, bucket, keyId, key) }) { Text("Connect") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
