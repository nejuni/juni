package com.nejuni.juni.data.cloud

import android.content.Context
import android.net.Uri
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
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
) {
    val title: String get() = fileName.substringAfterLast('/').substringBeforeLast('.', fileName.substringAfterLast('/'))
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
        writeAccounts(context, readAccounts(context).filterNot { it.id == id })
        synchronized(sessionLock) { sessions.remove(id) }
        B2Index(context).deleteAccount(id)
        File(context.filesDir, "b2-artwork/$id").deleteRecursively()
    }

    suspend fun scan(
        context: Context,
        account: B2Account,
        onProgress: suspend (String) -> Unit = {},
        onIndexed: suspend () -> Unit = {},
    ): Int =
        withContext(Dispatchers.IO) {
            onProgress("Connecting to Backblaze B2…")
            val session = authorize(account)
            val index = B2Index(context)
            val previous = index.tracks(account.id, "").associateBy { it.fileName }
            val found = ArrayList<B2Track>()
            var start: String? = null
            var pages = 0
            while (true) {
                val body = JSONObject().put("bucketId", account.bucketId).put("maxFileCount", 10_000)
                start?.let { body.put("startFileName", it) }
                val response = postJson("${session.apiUrl}/b2api/v4/b2_list_file_names", session.token, body)
                val files = response.optJSONArray("files") ?: JSONArray()
                for (i in 0 until files.length()) {
                    val item = files.optJSONObject(i) ?: continue
                    val name = item.optString("fileName")
                    if (name.endsWith('/') || !name.substringAfterLast('.', "").matches(Regex(AUDIO_EXTENSIONS, RegexOption.IGNORE_CASE))) continue
                    val size = item.optLong("contentLength")
                    val uploaded = item.optLong("uploadTimestamp")
                    val old = previous[name]?.takeIf { it.size == size && it.uploadedAt == uploaded }
                    found += B2Track(account.id, name, size, uploaded, item.optString("contentType"), old?.artworkPath, old?.embeddedLyrics)
                }
                pages++
                onProgress("Listing bucket files · ${found.size} audio tracks found")
                val next = response.optString("nextFileName").takeIf { it.isNotBlank() && it != "null" }
                if (next == null || files.length() == 0) break
                start = next
            }

            // Make the remote library usable before reading embedded tags. A
            // slow or interrupted metadata pass must not leave the bucket page
            // blank until every audio object has been inspected.
            index.replace(account.id, found)
            onIndexed()

            val enriched = ArrayList<B2Track>(found.size)
            var completed = 0
            onProgress("Reading artwork and lyrics · 0/${found.size}")
            for (batch in found.chunked(METADATA_SCAN_CONCURRENCY)) {
                val results = coroutineScope {
                    batch.map { track ->
                        async {
                            val result = if (track.artworkPath != null && !track.embeddedLyrics.isNullOrBlank()) {
                                track
                            } else {
                                runInterruptible(Dispatchers.IO) {
                                    extractEmbeddedMetadata(context, account, session, track)
                                }
                            }
                            index.updateMetadata(account.id, track.fileName, result.artworkPath, result.embeddedLyrics)
                            result
                        }
                    }.awaitAll()
                }
                enriched += results
                completed += results.size
                onProgress("Reading artwork and lyrics · $completed/${found.size}")
            }
            val retainedPaths = enriched.mapNotNull { it.artworkPath }.toSet()
            previous.values.mapNotNull { it.artworkPath }.filterNot { it in retainedPaths }.forEach { File(it).delete() }
            Log.i(TAG, "Indexed ${found.size} audio paths in ${pages.coerceAtLeast(1)} B2 pages")
            found.size
        }

    suspend fun songs(context: Context, account: B2Account, prefix: String = ""): List<Song> = withContext(Dispatchers.IO) {
        val session = authorize(account)
        B2Index(context).tracks(account.id, prefix).map { track -> track.toSong(account, session) }
    }

    /** Immediate child folders and tracks for a folder browser. */
    suspend fun browse(context: Context, account: B2Account, prefix: String = ""): Pair<List<String>, List<Song>> =
        withContext(Dispatchers.IO) {
            val tracks = B2Index(context).tracks(account.id, prefix)
            val folders = sortedSetOf<String>()
            val direct = ArrayList<B2Track>()
            for (track in tracks) {
                val remainder = track.fileName.removePrefix(prefix)
                val slash = remainder.indexOf('/')
                if (slash >= 0) folders += prefix + remainder.substring(0, slash + 1) else direct += track
            }
            val session = authorize(account)
            val songs = direct.map { track ->
                val uri = Uri.parse("${session.downloadUrl}/file/${Uri.encode(account.bucketName)}/${track.fileName.split('/').joinToString("/") { Uri.encode(it) }}")
                    .buildUpon().appendQueryParameter("Authorization", session.token).build().toString()
                track.toSong(account, session)
            }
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
                (0 until buckets.length()).mapNotNull { i -> buckets.optJSONObject(i)?.let { it.optString("bucketName") to it.optString("bucketId") } }
            }.orEmpty(),
        )
        synchronized(sessionLock) { sessions[account.id] = session }
        return session
    }

    /** Embedded tags are read by the platform extractor over B2's authenticated HTTP stream. */
    private fun extractEmbeddedMetadata(context: Context, account: B2Account, session: Session, track: B2Track): B2Track {
        val uri = downloadUri(account, session, track.fileName)
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(uri, emptyMap())
            val lyrics = readRemoteLyrics(uri, track.size)
            val embeddedArt = retriever.embeddedPicture
                ?.takeIf { it.isNotEmpty() && it.size <= MAX_EMBEDDED_ART_BYTES }
            val artPath = embeddedArt?.let { bytes ->
                val directory = File(context.filesDir, "b2-artwork/${account.id}").apply { mkdirs() }
                val safeName = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(track.fileName.toByteArray()).take(16).joinToString("") { "%02x".format(it) }
                File(directory, "$safeName.jpg").apply { writeBytes(bytes) }.absolutePath
            }
            track.copy(artworkPath = artPath, embeddedLyrics = lyrics)
        } catch (error: Throwable) {
            Log.w(TAG, "Could not read embedded tags for ${track.fileName}", error)
            track
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun downloadUri(account: B2Account, session: Session, fileName: String): String =
        Uri.parse("${session.downloadUrl}/file/${Uri.encode(account.bucketName)}/${fileName.split('/').joinToString("/") { Uri.encode(it) }}")
            .buildUpon().appendQueryParameter("Authorization", session.token).build().toString()

    /** Lyrics use bounded HTTP byte ranges, including end tags, never a full audio download. */
    private fun readRemoteLyrics(uri: String, fileSize: Long): String? {
        val initialEnd = minOf(fileSize - 1L, INITIAL_TAG_RANGE_BYTES.toLong() - 1L)
        if (initialEnd < 0L) return null
        var prefix = requestRange(uri, 0L, initialEnd)
        EmbeddedLyrics.fromBytes(prefix)?.let { return it.take(1_000_000) }
        val id3Size = id3TagSize(prefix)
        if (id3Size != null && id3Size > prefix.size && id3Size <= MAX_TAG_RANGE_BYTES) {
            prefix = requestRange(uri, 0L, minOf(fileSize, id3Size.toLong()) - 1L)
            EmbeddedLyrics.fromBytes(prefix)?.let { return it.take(1_000_000) }
        } else if (fileSize > prefix.size && prefix.size == INITIAL_TAG_RANGE_BYTES) {
            val extendedEnd = minOf(fileSize - 1L, MAX_TAG_RANGE_BYTES.toLong() - 1L)
            if (extendedEnd > initialEnd) {
                prefix = requestRange(uri, 0L, extendedEnd)
                EmbeddedLyrics.fromBytes(prefix)?.let { return it.take(1_000_000) }
            }
        }
        val extension = uri.substringBefore('?').substringAfterLast('.', "").lowercase()
        if (extension in TAIL_TAG_EXTENSIONS && fileSize > 0L) {
            val tailLength = minOf(fileSize, MAX_TAIL_RANGE_BYTES.toLong())
            val tail = requestRange(uri, fileSize - tailLength, fileSize - 1L)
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

    private fun requestRange(uri: String, start: Long, end: Long): ByteArray {
        if (end < start) return ByteArray(0)
        val connection = (java.net.URL(uri).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Range", "bytes=$start-$end")
            setRequestProperty("Accept-Encoding", "identity")
        }
        return try {
            if (connection.responseCode !in 200..299) return ByteArray(0)
            connection.inputStream.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (out.size() < MAX_TAG_RANGE_BYTES) {
                    val count = stream.read(buffer, 0, minOf(buffer.size, MAX_TAG_RANGE_BYTES - out.size()))
                    if (count <= 0) break
                    out.write(buffer, 0, count)
                }
                out.toByteArray()
            }
        } catch (error: Exception) {
            Log.d(TAG, "Could not read B2 metadata range: ${error.message}")
            ByteArray(0)
        } finally { connection.disconnect() }
    }

    private fun B2Track.toSong(account: B2Account, session: Session): Song {
        val uri = downloadUri(account, session, fileName)
        val id = Base64.encodeToString(fileName.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return Song(
            videoId = "b2:${account.id}:$id",
            title = title,
            artist = folder.substringAfterLast('/', "").ifBlank { account.label },
            thumbnailUrl = artworkPath?.let { Uri.fromFile(File(it)).toString() },
            durationText = null,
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
        val index = B2Index(context)
        val cached = index.track(parts[1], name)
        cached?.embeddedLyrics?.takeIf { it.isNotBlank() }?.let { return@withContext it }
        if (remoteUri.isNullOrBlank()) return@withContext null
        val rangedLyrics = readRemoteLyrics(remoteUri, cached?.size ?: 0L)
        if (!rangedLyrics.isNullOrBlank()) {
            index.updateMetadata(parts[1], name, cached?.artworkPath, rangedLyrics)
            return@withContext rangedLyrics
        }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(remoteUri, emptyMap())
            val art = retriever.embeddedPicture?.takeIf { it.isNotEmpty() && it.size <= MAX_EMBEDDED_ART_BYTES }
            val artworkPath = art?.let { bytes ->
                val directory = File(context.filesDir, "b2-artwork/${parts[1]}").apply { mkdirs() }
                val safeName = java.security.MessageDigest.getInstance("SHA-256").digest(name.toByteArray()).take(16).joinToString("") { "%02x".format(it) }
                File(directory, "$safeName.jpg").apply { writeBytes(bytes) }.absolutePath
            }
            index.updateMetadata(parts[1], name, artworkPath, null)
            null
        } catch (error: Throwable) {
            Log.w(TAG, "Could not read embedded lyrics for $name", error)
            null
        } finally { runCatching { retriever.release() } }
    }

    private const val MAX_EMBEDDED_ART_BYTES = 20 * 1024 * 1024
    private const val METADATA_SCAN_CONCURRENCY = 4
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

    private class B2Index(context: Context) : android.database.sqlite.SQLiteOpenHelper(context, "b2_library.db", null, 2) {
        override fun onCreate(db: android.database.sqlite.SQLiteDatabase) {
            db.execSQL("CREATE TABLE tracks (account_id TEXT NOT NULL, file_name TEXT NOT NULL, size INTEGER NOT NULL, uploaded INTEGER NOT NULL, content_type TEXT NOT NULL, artwork_path TEXT, embedded_lyrics TEXT, PRIMARY KEY(account_id,file_name))")
            db.execSQL("CREATE INDEX tracks_path ON tracks(account_id,file_name)")
        }
        override fun onUpgrade(db: android.database.sqlite.SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN artwork_path TEXT")
                db.execSQL("ALTER TABLE tracks ADD COLUMN embedded_lyrics TEXT")
            }
        }
        fun replace(id: String, tracks: List<B2Track>) {
            writableDatabase.beginTransaction()
            try {
                writableDatabase.delete("tracks", "account_id=?", arrayOf(id))
                val values = android.content.ContentValues()
                for (t in tracks) {
                    values.clear(); values.put("account_id", id); values.put("file_name", t.fileName)
                    values.put("size", t.size); values.put("uploaded", t.uploadedAt); values.put("content_type", t.contentType)
                    values.put("artwork_path", t.artworkPath); values.put("embedded_lyrics", t.embeddedLyrics)
                    writableDatabase.insertOrThrow("tracks", null, values)
                }
                writableDatabase.setTransactionSuccessful()
            } finally { writableDatabase.endTransaction() }
        }
        fun deleteAccount(id: String) { writableDatabase.delete("tracks", "account_id=?", arrayOf(id)) }
        fun tracks(id: String, prefix: String): List<B2Track> = readableDatabase.query(
            "tracks", arrayOf("account_id", "file_name", "size", "uploaded", "content_type", "artwork_path", "embedded_lyrics"),
            "account_id=? AND substr(file_name,1,?)=?", arrayOf(id, prefix.length.toString(), prefix),
            null, null, "file_name", null,
        ).use { c -> buildList { while (c.moveToNext()) add(B2Track(c.getString(0), c.getString(1), c.getLong(2), c.getLong(3), c.getString(4), c.getString(5), c.getString(6))) } }
        fun track(id: String, name: String): B2Track? = readableDatabase.query(
            "tracks", arrayOf("account_id", "file_name", "size", "uploaded", "content_type", "artwork_path", "embedded_lyrics"),
            "account_id=? AND file_name=?", arrayOf(id, name), null, null, null,
        ).use { c -> if (!c.moveToFirst()) null else B2Track(c.getString(0), c.getString(1), c.getLong(2), c.getLong(3), c.getString(4), c.getString(5), c.getString(6)) }
        fun updateMetadata(id: String, name: String, artPath: String?, lyrics: String?) {
            val values = android.content.ContentValues().apply { put("artwork_path", artPath); put("embedded_lyrics", lyrics) }
            writableDatabase.update("tracks", values, "account_id=? AND file_name=?", arrayOf(id, name))
        }
    }
}
