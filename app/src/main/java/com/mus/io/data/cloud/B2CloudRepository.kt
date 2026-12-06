package com.nejuni.juni.data.cloud

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.nejuni.juni.data.model.Song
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
    }

    suspend fun scan(context: Context, account: B2Account, onProgress: (Int) -> Unit = {}): Int =
        withContext(Dispatchers.IO) {
            val session = authorize(account)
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
                    found += B2Track(account.id, name, item.optLong("contentLength"), item.optLong("uploadTimestamp"), item.optString("contentType"))
                }
                pages++
                onProgress(found.size)
                val next = response.optString("nextFileName").takeIf { it.isNotBlank() && it != "null" }
                if (next == null || files.length() == 0) break
                start = next
            }
            B2Index(context).replace(account.id, found)
            Log.i(TAG, "Indexed ${found.size} audio paths in ${pages.coerceAtLeast(1)} B2 pages")
            found.size
        }

    suspend fun songs(context: Context, account: B2Account, prefix: String = ""): List<Song> = withContext(Dispatchers.IO) {
        val session = authorize(account)
        B2Index(context).tracks(account.id, prefix).map { track ->
            val uri = Uri.parse("${session.downloadUrl}/file/${Uri.encode(account.bucketName)}/${track.fileName.split('/').joinToString("/") { Uri.encode(it) }}")
                .buildUpon().appendQueryParameter("Authorization", session.token).build().toString()
            Song(
                videoId = "b2:${account.id}:${Base64.encodeToString(track.fileName.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)}",
                title = track.title,
                artist = track.folder.substringAfterLast('/', "").ifBlank { account.label },
                thumbnailUrl = null,
                durationText = null,
                localUri = null,
                remoteUri = uri,
                playbackSource = account.label,
            )
        }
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
                Song(videoId = "b2:${account.id}:${Base64.encodeToString(track.fileName.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)}",
                    title = track.title, artist = account.label, thumbnailUrl = null, durationText = null,
                    localUri = null, remoteUri = uri, playbackSource = account.label)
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

    private class B2Index(context: Context) : android.database.sqlite.SQLiteOpenHelper(context, "b2_library.db", null, 1) {
        override fun onCreate(db: android.database.sqlite.SQLiteDatabase) {
            db.execSQL("CREATE TABLE tracks (account_id TEXT NOT NULL, file_name TEXT NOT NULL, size INTEGER NOT NULL, uploaded INTEGER NOT NULL, content_type TEXT NOT NULL, PRIMARY KEY(account_id,file_name))")
            db.execSQL("CREATE INDEX tracks_path ON tracks(account_id,file_name)")
        }
        override fun onUpgrade(db: android.database.sqlite.SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        fun replace(id: String, tracks: List<B2Track>) {
            writableDatabase.beginTransaction()
            try {
                writableDatabase.delete("tracks", "account_id=?", arrayOf(id))
                val values = android.content.ContentValues()
                for (t in tracks) {
                    values.clear(); values.put("account_id", id); values.put("file_name", t.fileName)
                    values.put("size", t.size); values.put("uploaded", t.uploadedAt); values.put("content_type", t.contentType)
                    writableDatabase.insertOrThrow("tracks", null, values)
                }
                writableDatabase.setTransactionSuccessful()
            } finally { writableDatabase.endTransaction() }
        }
        fun deleteAccount(id: String) { writableDatabase.delete("tracks", "account_id=?", arrayOf(id)) }
        fun tracks(id: String, prefix: String): List<B2Track> = readableDatabase.query(
            "tracks", arrayOf("account_id", "file_name", "size", "uploaded", "content_type"),
            "account_id=? AND substr(file_name,1,?)=?", arrayOf(id, prefix.length.toString(), prefix),
            null, null, "file_name", null,
        ).use { c -> buildList { while (c.moveToNext()) add(B2Track(c.getString(0), c.getString(1), c.getLong(2), c.getLong(3), c.getString(4))) } }
    }
}
