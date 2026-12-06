package com.nejuni.juni.data.scrobbling

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.nejuni.juni.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Durable outbox for Last.fm listens. The session key is never written here. */
object LastFmScrobbleQueue {
    private const val PREFS = "lastfm_scrobble_outbox"
    private const val KEY = "events"
    private const val WORK = "lastfm-scrobble-delivery"
    private const val MAX_EVENTS = 500
    private const val MAX_ATTEMPTS = 8
    private const val BASE_DELAY_MS = 30_000L
    private const val MAX_DELAY_MS = 6 * 60 * 60 * 1000L

    data class Event(
        val account: String,
        val artist: String,
        val track: String,
        val album: String?,
        val duration: Int,
        val timestamp: Long,
        val attempts: Int = 0,
        val nextAttempt: Long = 0L,
    ) {
        val id: String get() = "$account|$artist|$track|$timestamp"
        fun json() = JSONObject().put("account", account).put("artist", artist).put("track", track)
            .put("album", album).put("duration", duration).put("timestamp", timestamp)
            .put("attempts", attempts).put("nextAttempt", nextAttempt)
        companion object {
            fun from(json: JSONObject) = Event(
                json.getString("account"), json.getString("artist"), json.getString("track"),
                json.optString("album").takeIf { it.isNotBlank() && it != "null" },
                json.optInt("duration"), json.optLong("timestamp"), json.optInt("attempts"), json.optLong("nextAttempt"),
            )
        }
    }

    private val lock = Any()

    fun accountId(sessionKey: String): String = "lastfm:" + MessageDigest.getInstance("SHA-256")
        .digest(sessionKey.toByteArray()).take(8).joinToString("") { "%02x".format(it) }

    suspend fun enqueue(context: Context, event: Event) = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        synchronized(lock) {
            val items = read(prefs)
            if (items.none { it.id == event.id }) {
                items.add(event)
                while (items.size > MAX_EVENTS) items.removeAt(0)
                prefs.edit().putString(KEY, JSONArray().also { array -> items.forEach { array.put(it.json()) } }.toString()).commit()
            }
        }
        schedule(context)
    }

    fun clear(context: Context, sessionKey: String? = null) {
        if (sessionKey == null) runCatching { WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK) }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        synchronized(lock) {
            if (sessionKey == null) prefs.edit().remove(KEY).commit()
            else {
                val account = accountId(sessionKey)
                val kept = read(prefs).filterNot { it.account == account }
                prefs.edit().putString(KEY, JSONArray().also { array -> kept.forEach { array.put(it.json()) } }.toString()).commit()
            }
        }
    }

    fun schedule(context: Context, delayMs: Long = 0L) {
        val request = OneTimeWorkRequestBuilder<LastFmScrobbleWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(delayMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
            .build()
        val policy = if (delayMs <= 0L) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE
        runCatching { WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(WORK, policy, request) }
    }

    suspend fun flush(context: Context): Boolean = withContext(Dispatchers.IO) {
        val credentials = LastFmCredentialStore.read(context)
        if (!credentials.enabled || credentials.sessionKey.isBlank() || BuildConfig.LASTFM_API_KEY.isBlank() || BuildConfig.LASTFM_SECRET.isBlank()) return@withContext false
        LastFM.configure(BuildConfig.LASTFM_API_KEY, BuildConfig.LASTFM_SECRET, credentials.sessionKey)
        val account = accountId(credentials.sessionKey)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        synchronized(lock) {
            val current = read(prefs)
            val accountEvents = current.filter { it.account == account }
            val other = current.size - accountEvents.size
            if (other > 0) write(prefs, accountEvents.toMutableList())
        }
        while (true) {
            val event = synchronized(lock) { read(prefs).firstOrNull { it.account == account && it.nextAttempt <= System.currentTimeMillis() } }
                ?: break
            val result = LastFM.scrobble(event.artist, event.track, event.timestamp, event.album, duration = event.duration)
            synchronized(lock) {
                val items = read(prefs)
                val index = items.indexOfFirst { it.id == event.id }
                if (index >= 0) {
                    if (result.isSuccess || isPermanent(result.exceptionOrNull())) items.removeAt(index)
                    else {
                        val attempts = items[index].attempts + 1
                        if (attempts >= MAX_ATTEMPTS) items.removeAt(index)
                        else {
                            val delay = (BASE_DELAY_MS * (1L shl (attempts - 1).coerceAtMost(10))).coerceAtMost(MAX_DELAY_MS)
                            items[index] = items[index].copy(attempts = attempts, nextAttempt = System.currentTimeMillis() + delay)
                        }
                    }
                    write(prefs, items)
                }
            }
        }
        val remaining = synchronized(lock) { read(prefs) }
        val pending = remaining.any { it.account == account }
        if (pending) schedule(context, (remaining.filter { it.account == account }.minOfOrNull { it.nextAttempt } ?: System.currentTimeMillis()) - System.currentTimeMillis())
        pending
    }

    private fun isPermanent(error: Throwable?): Boolean {
        val code = (error as? LastFM.LastFmException)?.code ?: return false
        return code in setOf(4, 9, 10, 13, 26) || (code in 400..499 && code != 408 && code != 429)
    }

    private fun read(prefs: android.content.SharedPreferences): MutableList<Event> {
        val array = runCatching { JSONArray(prefs.getString(KEY, "[]")) }.getOrNull() ?: return mutableListOf()
        val unique = LinkedHashMap<String, Event>()
        for (index in 0 until array.length()) runCatching { Event.from(array.getJSONObject(index)) }.getOrNull()?.let { unique[it.id] = it }
        return unique.values.toMutableList()
    }

    private fun write(prefs: android.content.SharedPreferences, events: List<Event>) {
        prefs.edit().putString(KEY, JSONArray().also { array -> events.forEach { array.put(it.json()) } }.toString()).commit()
    }
}

class LastFmScrobbleWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = try {
        LastFmScrobbleQueue.flush(applicationContext)
        Result.success()
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        Result.retry()
    }
}
