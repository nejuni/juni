package com.nejuni.juni.data.cloud

import android.content.Context
import android.net.Uri
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.util.Base64
import android.util.Log
import com.nejuni.juni.data.model.Song
import com.nejuni.juni.data.lyrics.EmbeddedLyrics
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A user's private Backblaze bucket. The application key is never written in plaintext. */
data class B2Account(
    val id: String,
    val label: String,
    val bucketName: String,
    val bucketId: String,
    val keyId: String,
    val applicationKey: String,
)

data class B2Track(
    val accountId: String,
    val fileName: String,
    val size: Long,
    val uploadedAt: Long,
    val contentType: String,
    val artworkPath: String? = null,
    val embeddedLyrics: String? = null,
    /** True once the tag pass has run for this exact file version (even if it found nothing). */
    val metaScanned: Boolean = false,
    val tagTitle: String? = null,
    val tagArtist: String? = null,
    val tagAlbum: String? = null,
    val durationMs: Long = 0L,
) {
    val title: String get() = tagTitle?.takeIf { it.isNotBlank() }
        ?: fileName.substringAfterLast('/').substringBeforeLast('.', fileName.substringAfterLast('/'))
    val folder: String get() = fileName.substringBeforeLast('/', "")
}

/** Backblaze B2 direct API, encrypted account storage, and a private SQLite library index. */
object B2CloudRepository {
    private const val TAG = "B2Cloud"
    private const val STORE_FILE = "b2_accounts.enc"
    private const val KEY_ALIAS = "juni.b2.account-store.v1"
    private const val EXPORT_MAGIC = "JUNIB2\u0001"
    private const val EXPORT_ITERATIONS = 310_000
    private const val EXPORT_KEY_BYTES = 32
    private const val AUDIO_EXTENSIONS = "mp3|m4a|mp4|flac|wav|wave|ogg|oga|opus|aac|aiff|aif|alac|ape|wv|dsf|dff|amr|wma|ac3|eac3|mka|m4b|mid|midi"
    private val AUDIO_REGEX = Regex(AUDIO_EXTENSIONS, RegexOption.IGNORE_CASE)

    private data class Session(
        val token: String,
        val apiUrl: String,
        val downloadUrl: String,
        val expiresAt: Long,
        val accountId: String,
        val buckets: List<Pair<String, String>>,
    )
    private val sessions = HashMap<String, Session>()
    private val sessionLock = Any()

    fun accounts(context: Context): List<B2Account> = readAccounts(context)

    suspend fun addAccount(
        context: Context,
        label: String,
        bucketName: String,
        keyId: String,
        applicationKey: String,
    ): B2Account = withContext(Dispatchers.IO) {
        require(label.isNotBlank() && bucketName.isNotBlank() && keyId.isNotBlank() && applicationKey.isNotBlank()) {
            "Fill in the account name, bucket name, key ID, and application key."
        }
        val provisional = B2Account(UUID.randomUUID().toString(), label.trim(), bucketName.trim(), "", keyId.trim(), applicationKey.trim())
        val session = authorize(provisional, force = true)
        val bucketId = resolveBucketId(provisional, session)
        val account = provisional.copy(bucketId = bucketId)
        writeAccounts(context, readAccounts(context) + account)
        synchronized(sessionLock) { sessions[account.id] = session }
        account
    }

    suspend fun removeAccount(context: Context, id: String) = withContext(Dispatchers.IO) {
        if (_scanState.value?.accountId == id) cancelScan()
        writeAccounts(context, readAccounts(context).filterNot { it.id == id })
        synchronized(sessionLock) { sessions.remove(id) }
        B2Index.get(context).deleteAccount(id)
        File(context.filesDir, "b2-artwork/$id").deleteRecursively()
    }

    /** Progress of the background scan, observed by the Cloud screen. */
    data class ScanProgress(
        val accountId: String,
        val active: Boolean,
        /** Audio files found so far while listing the bucket. */
        val listed: Int = 0,
        /** Tracks whose tags have been read (or attempted) in this library. */
        val done: Int = 0,
        val total: Int = 0,
        val message: String = "",
        val error: String? = null,
    )

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var scanJob: Job? = null
    private val _scanState = MutableStateFlow<ScanProgress?>(null)
    val scanState: StateFlow<ScanProgress?> = _scanState.asStateFlow()

    /** Bumped whenever the private index changes so list screens can refresh. */
    private val _libraryVersion = MutableStateFlow(0L)
    val libraryVersion: StateFlow<Long> = _libraryVersion.asStateFlow()

    private fun bump() { _libraryVersion.update { it + 1 } }

    /** Number of indexed tracks still waiting for their tag pass. */
    fun pendingMetadata(context: Context, accountId: String): Int = B2Index.get(context).pendingCount(accountId)

    fun cancelScan() { scanJob?.cancel(); scanJob = null }

    /**
     * Lists the bucket, then reads each song's tags, artwork and lyrics ONE BY ONE.
     *
     * Runs in an app-level scope, so leaving the screen or starting playback does
     * not stop it. Each track is saved the moment it is read (artwork under
     * `filesDir/b2-artwork`, lyrics in SQLite), and the scan is resumable: tracks
     * already read are skipped on the next run.
     */
    fun startScan(context: Context, account: B2Account) {
        val app = context.applicationContext
        scanJob?.cancel()
        scanJob = appScope.launch {
            try {
                runScan(app, account)
            } catch (cancelled: CancellationException) {
                _scanState.update { it?.copy(active = false, message = "Scan paused · ${it.done}/${it.total} read") }
                throw cancelled
            } catch (error: Throwable) {
                Log.w(TAG, "B2 scan failed", error)
                _scanState.update {
                    (it ?: ScanProgress(account.id, false)).copy(active = false, error = error.message ?: "Scan failed", message = error.message ?: "Scan failed")
                }
            }
        }
    }

    private suspend fun runScan(context: Context, account: B2Account) {
        _scanState.value = ScanProgress(account.id, true, message = "Connecting to Backblaze B2…")
        val session = authorize(account)
        val index = B2Index.get(context)
        val previous = index.tracks(account.id, "").associateBy { it.fileName }
        val seen = HashSet<String>()
        var listed = 0
        var start: String? = null

        // ---- Phase 1: list the bucket, committing every page as it arrives so
        // songs show up (and are playable) immediately.
        while (true) {
            currentCoroutineContext().ensureActive()
            val body = JSONObject().put("bucketId", account.bucketId).put("maxFileCount", 1000)
            start?.let { body.put("startFileName", it) }
            val response = postJson("${session.apiUrl}/b2api/v4/b2_list_file_names", session.token, body)
            val files = response.optJSONArray("files") ?: JSONArray()
            val page = ArrayList<B2Track>()
            for (i in 0 until files.length()) {
                val item = files.optJSONObject(i) ?: continue
                val name = item.optString("fileName")
                if (name.endsWith('/') || !AUDIO_REGEX.matches(name.substringAfterLast('.', ""))) continue
                // Hidden/unfinished entries are not playable.
                val action = item.optString("action", "upload")
                if (action != "upload") continue
                val size = item.optLong("contentLength")
                val uploaded = item.optLong("uploadTimestamp")
                val old = previous[name]?.takeIf { it.size == size && it.uploadedAt == uploaded }
                seen += name
                page += old ?: B2Track(account.id, name, size, uploaded, item.optString("contentType"))
            }
            index.upsert(account.id, page)
            listed += page.size
            bump()
            _scanState.update { it?.copy(listed = listed, total = listed, message = "Listing bucket · $listed audio tracks found") }
            val next = response.optString("nextFileName").takeIf { it.isNotBlank() && it != "null" }
            if (next == null || files.length() == 0) break
            start = next
        }
        // Drop rows for files that no longer exist in the bucket.
        index.deleteMissing(account.id, seen)
        bump()

        // ---- Phase 2: one song at a time, read tags + artwork + lyrics.
        val pending = index.tracks(account.id, "").filterNot { it.metaScanned }
        val total = listed
        var done = total - pending.size
        _scanState.update { it?.copy(listed = listed, done = done, total = total, message = "Reading artwork & lyrics · $done/$total") }
        for (track in pending) {
            currentCoroutineContext().ensureActive()
            val fresh = authorize(account)
            val result = try {
                runInterruptible(Dispatchers.IO) { extractEmbeddedMetadata(context, account, fresh, track) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Log.w(TAG, "Metadata failed for ${track.fileName}", error)
                track
            }
            // Always mark as scanned, even on failure, so one bad file can
            // never make the scan retry forever or block the rest.
            index.saveMetadata(account.id, result.copy(metaScanned = true))
            done++
            bump()
            _scanState.update { it?.copy(done = done, message = "Reading artwork & lyrics · $done/$total") }
        }
        // Remove artwork files that no row references any more.
        val keep = index.tracks(account.id, "").mapNotNull { it.artworkPath }.toSet()
        File(context.filesDir, "b2-artwork/${account.id}").listFiles()?.filter { it.absolutePath !in keep }?.forEach { it.delete() }
        Log.i(TAG, "Indexed $listed audio paths")
        _scanState.update { it?.copy(active = false, message = "Done · $listed tracks indexed") }
    }

    suspend fun songs(context: Context, account: B2Account, prefix: String = ""): List<Song> = withContext(Dispatchers.IO) {
        val session = authorize(account)
        B2Index.get(context).tracks(account.id, prefix).map { track -> track.toSong(account, session) }
    }

    /** Immediate child folders and tracks for a folder browser. */
    suspend fun browse(context: Context, account: B2Account, prefix: String = ""): Pair<List<String>, List<Song>> =
        withContext(Dispatchers.IO) {
            val tracks = B2Index.get(context).tracks(account.id, prefix)
            val folders = sortedSetOf<String>()
            val direct = ArrayList<B2Track>()
            for (track in tracks) {
                val remainder = track.fileName.removePrefix(prefix)
                val slash = remainder.indexOf('/')
                if (slash >= 0) folders += prefix + remainder.substring(0, slash + 1) else direct += track
            }
            val session = authorize(account)
            val songs = direct.map { track -> track.toSong(account, session) }
            folders.toList() to songs
        }

    suspend fun exportEncrypted(context: Context, uri: Uri, password: CharArray) = withContext(Dispatchers.IO) {
        require(password.size >= 10) { "Use a password with at least 10 characters." }
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val nonce = ByteArray(12).also(SecureRandom()::nextBytes)
        val key = deriveExportKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
        cipher.updateAAD(EXPORT_MAGIC.toByteArray(Charsets.US_ASCII))
        val encrypted = cipher.doFinal(accounts(context).toJson().toString().toByteArray(Charsets.UTF_8))
        context.contentResolver.openOutputStream(uri, "wt")!!.use { out ->
            out.write(EXPORT_MAGIC.toByteArray(Charsets.US_ASCII)); out.write(salt); out.write(nonce); out.write(encrypted)
        }
    }

    suspend fun importEncrypted(context: Context, uri: Uri, password: CharArray): Int = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        val magic = EXPORT_MAGIC.toByteArray(Charsets.US_ASCII)
        require(bytes.size > magic.size + 28 && bytes.copyOfRange(0, magic.size).contentEquals(magic)) { "This is not a Junii B2 export file." }
        val salt = bytes.copyOfRange(magic.size, magic.size + 16)
        val nonce = bytes.copyOfRange(magic.size + 16, magic.size + 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveExportKey(password, salt), GCMParameterSpec(128, nonce))
        cipher.updateAAD(magic)
        val restored = JSONObject(String(cipher.doFinal(bytes.copyOfRange(magic.size + 28, bytes.size)), Charsets.UTF_8)).toAccounts()
        val merged = (readAccounts(context).associateBy { it.id } + restored.associateBy { it.id }).values.toList()
        writeAccounts(context, merged)
        restored.size
    }

    private suspend fun authorize(account: B2Account, force: Boolean = false): Session {
        synchronized(sessionLock) { sessions[account.id] }?.let { if (!force && it.expiresAt > System.currentTimeMillis() + 60_000) return it }
        val basic = Base64.encodeToString("${account.keyId}:${account.applicationKey}".toByteArray(), Base64.NO_WRAP)
        val response = getJson("https://api.backblazeb2.com/b2api/v4/b2_authorize_account", "Basic $basic")
        val api = response.getJSONObject("apiInfo").getJSONObject("storageApi")
        val session = Session(
            response.getString("authorizationToken"),
            api.getString("apiUrl").trimEnd('/'),
            api.getString("downloadUrl").trimEnd('/'),
            System.currentTimeMillis() + 23L * 60 * 60 * 1000,
            response.optString("accountId"),
            api.optJSONObject("allowed")?.optJSONArray("buckets")?.let { buckets ->
                (0 until buckets.length()).mapNotNull { i ->
                    buckets.optJSONObject(i)?.let { b ->
                        // v3/v4 return {id, name}; older shapes used bucketId/bucketName.
                        val name = b.optString("name").ifBlank { b.optString("bucketName") }
                        val id = b.optString("id").ifBlank { b.optString("bucketId") }
                        name to id
                    }.takeIf { it != null && it.first.isNotBlank() && it.second.isNotBlank() }
                }
            }.orEmpty(),
        )
        synchronized(sessionLock) { sessions[account.id] = session }
        return session
    }

    /**
     * Reads tags, artwork and lyrics for ONE track through bounded HTTP range
     * requests (never a full download). Every network read has a timeout and the
     * whole track has a hard deadline, so a slow file cannot stall the scan.
     */
    private fun extractEmbeddedMetadata(context: Context, account: B2Account, session: Session, track: B2Track): B2Track {
        val source = RangeSource(downloadUri(account, session, track.fileName), track.size, TRACK_DEADLINE_MS)
        var result = track
        // 1) Lyrics (head/tail tag bytes).
        val lyrics = runCatching { readRemoteLyrics(source, track.size, track.fileName.substringAfterLast('.', "").lowercase()) }.getOrNull()
        if (!lyrics.isNullOrBlank()) result = result.copy(embeddedLyrics = lyrics)
        // 2) Artwork + text tags through the platform extractor, reading via the range source.
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(source)
            val embeddedArt = retriever.embeddedPicture?.takeIf { it.isNotEmpty() && it.size <= MAX_EMBEDDED_ART_BYTES }
            val artPath = embeddedArt?.let { saveArtwork(context, account.id, track.fileName, it) } ?: track.artworkPath
            fun tag(key: Int) = runCatching { retriever.extractMetadata(key) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            result = result.copy(
                artworkPath = artPath,
                tagTitle = tag(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: result.tagTitle,
                tagArtist = (tag(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)) ?: result.tagArtist,
                tagAlbum = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: result.tagAlbum,
                durationMs = tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: result.durationMs,
            )
        } catch (error: Throwable) {
            Log.w(TAG, "Could not read embedded tags for ${track.fileName}: ${error.message}")
        } finally {
            runCatching { retriever.release() }
            source.close()
        }
        return result
    }

    private fun saveArtwork(context: Context, accountId: String, fileName: String, bytes: ByteArray): String {
        val directory = File(context.filesDir, "b2-artwork/$accountId").apply { mkdirs() }
        val safeName = java.security.MessageDigest.getInstance("SHA-256")
            .digest(fileName.toByteArray()).take(16).joinToString("") { "%02x".format(it) }
        val target = File(directory, "$safeName.jpg")
        val temp = File(directory, "$safeName.tmp")
        temp.writeBytes(bytes)
        if (!temp.renameTo(target)) { target.delete(); temp.renameTo(target) }
        return target.absolutePath
    }

    private fun downloadUri(account: B2Account, session: Session, fileName: String): String =
        Uri.parse("${session.downloadUrl}/file/${Uri.encode(account.bucketName)}/${fileName.split('/').joinToString("/") { Uri.encode(it) }}")
            .buildUpon().appendQueryParameter("Authorization", session.token).build().toString()

    /**
     * Random-access view of one B2 file over HTTP Range requests. Doubles as the
     * [MediaDataSource] handed to MediaMetadataRetriever, replacing its
     * unbounded, timeout-less `setDataSource(url)` path (the cause of the scan
     * hanging). Reads are served from 256 KB aligned blocks.
     */
    private class RangeSource(private val uri: String, private val fileSize: Long, deadlineMs: Long) : MediaDataSource() {
        private val deadline = System.currentTimeMillis() + deadlineMs
        private var blockStart = -1L
        private var block = ByteArray(0)

        override fun getSize(): Long = if (fileSize > 0) fileSize else -1L

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (size == 0) return 0
            if (fileSize > 0 && position >= fileSize) return -1
            val data = read(position, size)
            if (data.isEmpty()) {
                // A failed/timed-out read must surface as an error, not as EOF.
                if (System.currentTimeMillis() > deadline) throw java.io.IOException("B2 metadata read timed out")
                return -1
            }
            System.arraycopy(data, 0, buffer, offset, data.size)
            return data.size
        }

        /** Returns up to [length] bytes from [start]; empty on failure or past the end. */
        fun read(start: Long, length: Int): ByteArray {
            if (length <= 0 || start < 0) return ByteArray(0)
            val last = if (fileSize > 0) minOf(fileSize - 1L, start + length - 1L) else start + length - 1L
            if (last < start) return ByteArray(0)
            val wanted = (last - start + 1L).toInt()
            if (wanted > BLOCK_BYTES) return fetch(start, last)
            val alignedStart = start / BLOCK_BYTES * BLOCK_BYTES
            if (blockStart != alignedStart || start - blockStart >= block.size) {
                val alignedEnd = if (fileSize > 0) minOf(fileSize - 1L, alignedStart + BLOCK_BYTES - 1L) else alignedStart + BLOCK_BYTES - 1L
                block = fetch(alignedStart, alignedEnd)
                blockStart = alignedStart
            }
            val from = (start - blockStart).toInt()
            if (from >= block.size) return ByteArray(0)
            return block.copyOfRange(from, minOf(block.size, from + wanted))
        }

        private fun fetch(start: Long, end: Long): ByteArray {
            if (System.currentTimeMillis() > deadline) return ByteArray(0)
            val connection = (URL(uri).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Range", "bytes=$start-$end")
                setRequestProperty("Accept-Encoding", "identity")
            }
            return try {
                if (connection.responseCode !in 200..299) return ByteArray(0)
                val limit = (end - start + 1L).coerceAtMost(MAX_TAG_RANGE_BYTES.toLong()).toInt()
                connection.inputStream.use { stream ->
                    // A server that ignores Range sends 200 + the whole file: skip to start.
                    if (connection.responseCode == 200 && start > 0) {
                        var toSkip = start
                        while (toSkip > 0) { val skipped = stream.skip(toSkip); if (skipped <= 0) return ByteArray(0); toSkip -= skipped }
                    }
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(64 * 1024)
                    while (out.size() < limit) {
                        if (System.currentTimeMillis() > deadline) break
                        val count = stream.read(buffer, 0, minOf(buffer.size, limit - out.size()))
                        if (count <= 0) break
                        out.write(buffer, 0, count)
                    }
                    out.toByteArray()
                }
            } catch (error: Exception) {
                Log.d(TAG, "B2 range read failed: ${error.message}")
                ByteArray(0)
            } finally { connection.disconnect() }
        }

        override fun close() {}

        companion object { private const val BLOCK_BYTES = 256 * 1024 }
    }

    /** Lyrics use bounded HTTP byte ranges, including end tags, never a full audio download. */
    private fun readRemoteLyrics(source: RangeSource, fileSize: Long, extension: String): String? {
        val initialEnd = if (fileSize > 0L) minOf(fileSize - 1L, INITIAL_TAG_RANGE_BYTES.toLong() - 1L) else INITIAL_TAG_RANGE_BYTES.toLong() - 1L
        if (initialEnd < 0L) return null
        var prefix = source.read(0L, (initialEnd + 1L).toInt())
        EmbeddedLyrics.fromBytes(prefix)?.let { return it.take(1_000_000) }
        val id3Size = id3TagSize(prefix)
        if (id3Size != null && id3Size > prefix.size && id3Size <= MAX_TAG_RANGE_BYTES) {
            val want = if (fileSize > 0L) minOf(fileSize, id3Size.toLong()).toInt() else id3Size
            prefix = source.read(0L, want)
            EmbeddedLyrics.fromBytes(prefix)?.let { return it.take(1_000_000) }
        } else if ((fileSize <= 0L || fileSize > prefix.size) && prefix.size == INITIAL_TAG_RANGE_BYTES) {
            val extended = if (fileSize > 0L) minOf(fileSize, MAX_TAG_RANGE_BYTES.toLong()).toInt() else MAX_TAG_RANGE_BYTES
            if (extended > prefix.size) {
                prefix = source.read(0L, extended)
                EmbeddedLyrics.fromBytes(prefix)?.let { return it.take(1_000_000) }
            }
        }
        if (extension in TAIL_TAG_EXTENSIONS && fileSize > 0L) {
            val tailLength = minOf(fileSize, MAX_TAIL_RANGE_BYTES.toLong())
            val tail = source.read(fileSize - tailLength, tailLength.toInt())
            return EmbeddedLyrics.fromTailBytes(tail)?.take(1_000_000)
        }
        return null
    }

    private fun id3TagSize(bytes: ByteArray): Int? {
        if (bytes.size < 10 || bytes[0] != 'I'.code.toByte() || bytes[1] != 'D'.code.toByte() || bytes[2] != '3'.code.toByte()) return null
        val sizeBytes = bytes.copyOfRange(6, 10).map { it.toInt() and 0xff }
        if (sizeBytes.any { it > 0x7f }) return null
        val declared = (sizeBytes[0] shl 21) or (sizeBytes[1] shl 14) or (sizeBytes[2] shl 7) or sizeBytes[3]
        return 10 + declared + if ((bytes[5].toInt() and 0x10) != 0) 10 else 0
    }

    private fun B2Track.toSong(account: B2Account, session: Session): Song {
        val uri = downloadUri(account, session, fileName)
        val id = Base64.encodeToString(fileName.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return Song(
            videoId = "b2:${account.id}:$id",
            title = title,
            artist = tagArtist?.takeIf { it.isNotBlank() } ?: folder.substringAfterLast('/', "").ifBlank { account.label },
            thumbnailUrl = artworkPath?.takeIf { File(it).exists() }?.let { Uri.fromFile(File(it)).toString() },
            durationText = durationMs.takeIf { it > 0L }?.let { ms ->
                String.format(Locale.ROOT, "%d:%02d", ms / 1000 / 60, ms / 1000 % 60)
            },
            albumName = tagAlbum?.takeIf { it.isNotBlank() },
            localUri = null,
            remoteUri = uri,
            playbackSource = account.label,
        )
    }

    suspend fun embeddedLyrics(context: Context, videoId: String, remoteUri: String?): String? = withContext(Dispatchers.IO) {
        val parts = videoId.split(':', limit = 3)
        if (parts.size != 3 || parts[0] != "b2") return@withContext null
        val name = runCatching { String(Base64.decode(parts[2], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)) }.getOrNull()
            ?: return@withContext null
        val index = B2Index.get(context)
        val cached = index.track(parts[1], name)
        cached?.embeddedLyrics?.takeIf { it.isNotBlank() }?.let { return@withContext it }
        // The background scan already looked at this file and found no lyrics.
        if (cached?.metaScanned == true) return@withContext null
        if (remoteUri.isNullOrBlank() || cached == null) return@withContext null
        val source = RangeSource(remoteUri, cached.size, TRACK_DEADLINE_MS)
        val lyrics = runCatching { readRemoteLyrics(source, cached.size, name.substringAfterLast('.', "").lowercase()) }.getOrNull()
        source.close()
        if (!lyrics.isNullOrBlank()) {
            index.saveMetadata(parts[1], cached.copy(embeddedLyrics = lyrics))
            bump()
        }
        lyrics?.takeIf { it.isNotBlank() }
    }

    private const val MAX_EMBEDDED_ART_BYTES = 20 * 1024 * 1024
    private const val TRACK_DEADLINE_MS = 30_000L
    private const val INITIAL_TAG_RANGE_BYTES = 256 * 1024
    private const val MAX_TAG_RANGE_BYTES = 8 * 1024 * 1024
    private const val MAX_TAIL_RANGE_BYTES = 1024 * 1024
    private val TAIL_TAG_EXTENSIONS = setOf("mp3", "m4a", "mp4", "m4b", "ape", "wv", "dsf", "dff", "wav", "wave")

    private fun resolveBucketId(account: B2Account, session: Session): String {
        session.buckets.firstOrNull { it.first == account.bucketName }?.second?.takeIf { it.isNotBlank() }?.let { return it }
        val listed = postJson(
            "${session.apiUrl}/b2api/v4/b2_list_buckets", session.token,
            JSONObject().put("accountId", session.accountId).put("bucketName", account.bucketName),
        )
        return listed.optJSONArray("buckets")?.optJSONObject(0)?.optString("bucketId")
            ?.takeIf { it.isNotBlank() && it != "null" }
            ?: error("B2 did not return bucket '${account.bucketName}'. Check the bucket name and key permissions.")
    }

    private fun getJson(url: String, authorization: String): JSONObject = request(url, authorization, null)
    private fun postJson(url: String, token: String, body: JSONObject): JSONObject = request(url, token, body)
    private fun request(url: String, authorization: String, body: JSONObject?): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000; requestMethod = if (body == null) "GET" else "POST"
            setRequestProperty("Authorization", authorization)
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true; setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("B2 request failed (HTTP $code): ${runCatching { JSONObject(text).optString("message") }.getOrDefault("request error")}")
            return JSONObject(text)
        } finally { connection.disconnect() }
    }

    private fun readAccounts(context: Context): List<B2Account> = runCatching {
        val file = File(context.noBackupFilesDir, STORE_FILE)
        if (!file.exists()) return@runCatching emptyList()
        val bytes = file.readBytes()
        val nonceSize = 12
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, storeKey(), GCMParameterSpec(128, bytes.copyOfRange(0, nonceSize)))
        JSONObject(String(cipher.doFinal(bytes.copyOfRange(nonceSize, bytes.size)), Charsets.UTF_8)).toAccounts()
    }.onFailure { Log.w(TAG, "Could not read encrypted B2 accounts", it) }.getOrDefault(emptyList())

    private fun writeAccounts(context: Context, accounts: List<B2Account>) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, storeKey())
        val bytes = cipher.iv + cipher.doFinal(accounts.toJson().toString().toByteArray(Charsets.UTF_8))
        val target = File(context.noBackupFilesDir, STORE_FILE)
        val temp = File(context.noBackupFilesDir, "$STORE_FILE.tmp")
        temp.writeBytes(bytes)
        check(temp.renameTo(target) || run { target.delete(); temp.renameTo(target) }) { "Could not save B2 accounts" }
    }

    private fun storeKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build())
            generateKey()
        }
    }

    private fun deriveExportKey(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, EXPORT_ITERATIONS, EXPORT_KEY_BYTES * 8)
        return try { SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES") }
        finally { spec.clearPassword() }
    }

    private fun List<B2Account>.toJson() = JSONObject().put("version", 1).put("accounts", JSONArray().also { a -> forEach { account ->
        a.put(JSONObject().put("id", account.id).put("label", account.label).put("bucketName", account.bucketName)
            .put("bucketId", account.bucketId).put("keyId", account.keyId).put("applicationKey", account.applicationKey))
    } })
    private fun JSONObject.toAccounts(): List<B2Account> = (optJSONArray("accounts") ?: JSONArray()).let { a ->
        (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { o ->
            runCatching { B2Account(o.getString("id"), o.getString("label"), o.getString("bucketName"), o.getString("bucketId"), o.getString("keyId"), o.getString("applicationKey")) }.getOrNull()
        } }
    }

    private class B2Index private constructor(context: Context) :
        android.database.sqlite.SQLiteOpenHelper(context, "b2_library.db", null, 3) {
        companion object {
            @Volatile private var instance: B2Index? = null
            fun get(context: Context): B2Index = instance ?: synchronized(this) {
                instance ?: B2Index(context.applicationContext).also { instance = it }
            }
            private val COLUMNS = arrayOf(
                "account_id", "file_name", "size", "uploaded", "content_type", "artwork_path", "embedded_lyrics",
                "meta_scanned", "tag_title", "tag_artist", "tag_album", "duration_ms",
            )
        }

        override fun onConfigure(db: android.database.sqlite.SQLiteDatabase) {
            super.onConfigure(db)
            // Readers (the list UI) must not block on the scan writer.
            db.enableWriteAheadLogging()
        }
        override fun onCreate(db: android.database.sqlite.SQLiteDatabase) {
            db.execSQL("CREATE TABLE tracks (account_id TEXT NOT NULL, file_name TEXT NOT NULL, size INTEGER NOT NULL, uploaded INTEGER NOT NULL, content_type TEXT NOT NULL, artwork_path TEXT, embedded_lyrics TEXT, meta_scanned INTEGER NOT NULL DEFAULT 0, tag_title TEXT, tag_artist TEXT, tag_album TEXT, duration_ms INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(account_id,file_name))")
            db.execSQL("CREATE INDEX tracks_path ON tracks(account_id,file_name)")
        }
        override fun onUpgrade(db: android.database.sqlite.SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN artwork_path TEXT")
                db.execSQL("ALTER TABLE tracks ADD COLUMN embedded_lyrics TEXT")
            }
            if (oldVersion < 3) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN meta_scanned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tracks ADD COLUMN tag_title TEXT")
                db.execSQL("ALTER TABLE tracks ADD COLUMN tag_artist TEXT")
                db.execSQL("ALTER TABLE tracks ADD COLUMN tag_album TEXT")
                db.execSQL("ALTER TABLE tracks ADD COLUMN duration_ms INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Inserts new files, refreshes changed ones; unchanged rows keep their saved metadata. */
        fun upsert(id: String, tracks: List<B2Track>) {
            if (tracks.isEmpty()) return
            val db = writableDatabase
            db.beginTransaction()
            try {
                val values = android.content.ContentValues()
                for (t in tracks) {
                    values.clear(); values.put("account_id", id); values.put("file_name", t.fileName)
                    values.put("size", t.size); values.put("uploaded", t.uploadedAt); values.put("content_type", t.contentType)
                    values.put("artwork_path", t.artworkPath); values.put("embedded_lyrics", t.embeddedLyrics)
                    values.put("meta_scanned", if (t.metaScanned) 1 else 0)
                    values.put("tag_title", t.tagTitle); values.put("tag_artist", t.tagArtist); values.put("tag_album", t.tagAlbum)
                    values.put("duration_ms", t.durationMs)
                    db.insertWithOnConflict("tracks", null, values, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
                }
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
        fun deleteMissing(id: String, keep: Set<String>) {
            val db = writableDatabase
            val existing = db.query("tracks", arrayOf("file_name"), "account_id=?", arrayOf(id), null, null, null)
                .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
            val stale = existing.filterNot { it in keep }
            if (stale.isEmpty()) return
            db.beginTransaction()
            try {
                stale.forEach { db.delete("tracks", "account_id=? AND file_name=?", arrayOf(id, it)) }
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
        fun deleteAccount(id: String) { writableDatabase.delete("tracks", "account_id=?", arrayOf(id)) }
        fun pendingCount(id: String): Int = readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM tracks WHERE account_id=? AND meta_scanned=0", arrayOf(id),
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        fun tracks(id: String, prefix: String): List<B2Track> = readableDatabase.query(
            "tracks", COLUMNS,
            "account_id=? AND substr(file_name,1,?)=?", arrayOf(id, prefix.length.toString(), prefix),
            null, null, "file_name", null,
        ).use { c -> buildList { while (c.moveToNext()) add(c.toTrack()) } }
        fun track(id: String, name: String): B2Track? = readableDatabase.query(
            "tracks", COLUMNS, "account_id=? AND file_name=?", arrayOf(id, name), null, null, null,
        ).use { c -> if (!c.moveToFirst()) null else c.toTrack() }
        fun saveMetadata(id: String, t: B2Track) {
            val values = android.content.ContentValues().apply {
                put("artwork_path", t.artworkPath); put("embedded_lyrics", t.embeddedLyrics)
                put("meta_scanned", if (t.metaScanned) 1 else 0)
                put("tag_title", t.tagTitle); put("tag_artist", t.tagArtist); put("tag_album", t.tagAlbum)
                put("duration_ms", t.durationMs)
            }
            writableDatabase.update("tracks", values, "account_id=? AND file_name=?", arrayOf(id, t.fileName))
        }
        private fun android.database.Cursor.toTrack() = B2Track(
            getString(0), getString(1), getLong(2), getLong(3), getString(4), getString(5), getString(6),
            getInt(7) != 0, getString(8), getString(9), getString(10), getLong(11),
        )
    }
}
