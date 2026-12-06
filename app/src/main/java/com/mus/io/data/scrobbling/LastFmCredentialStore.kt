package com.nejuni.juni.data.scrobbling

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class LastFmCredentials(val username: String = "", val sessionKey: String = "", val enabled: Boolean = false)

/** Stores the Last.fm session token encrypted with an Android Keystore key. */
object LastFmCredentialStore {
    private const val FILE = "lastfm_account.enc"
    private const val ALIAS = "juni.lastfm.session.v1"
    fun read(context: Context): LastFmCredentials = runCatching {
        val bytes = File(context.noBackupFilesDir, FILE).readBytes()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        JSONObject(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)).let {
            LastFmCredentials(it.optString("username"), it.optString("sessionKey"), it.optBoolean("enabled"))
        }
    }.getOrDefault(LastFmCredentials())
    fun write(context: Context, value: LastFmCredentials) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val payload = JSONObject().put("username", value.username).put("sessionKey", value.sessionKey).put("enabled", value.enabled).toString().toByteArray()
        File(context.noBackupFilesDir, FILE).writeBytes(cipher.iv + cipher.doFinal(payload))
    }
    fun clear(context: Context) { File(context.noBackupFilesDir, FILE).delete() }
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build())
            generateKey()
        }
    }
}
