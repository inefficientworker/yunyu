package cn.edu.szpu.istudy.pan.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class LoginCredentials(val username: String, val password: String)

internal class LoginCredentialStore(context: Context, storageName: String = "login_credentials") {
    private val keyAlias = "${context.packageName}.$storageName"
    private val prefs = context.getSharedPreferences(storageName, Context.MODE_PRIVATE)

    suspend fun load(): LoginCredentials? = withContext(Dispatchers.IO) {
        val payload = prefs.getString("encrypted", null) ?: return@withContext null
        runCatching {
            val [iv, ciphertext] = payload.split(':', limit = 2)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                keyStore().getKey(keyAlias, null) as SecretKey,
                GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)),
            )
            val data = JSONObject(cipher.doFinal(Base64.decode(ciphertext, Base64.NO_WRAP)).decodeToString())
            LoginCredentials(data.getString("username"), data.getString("password"))
        }.getOrNull()
    }

    suspend fun replace(credentials: LoginCredentials?): Boolean = withContext(Dispatchers.IO) {
        // Remove any previous account even if encryption of the replacement fails.
        if (!prefs.edit().clear().commit()) return@withContext false
        runCatching {
            val store = keyStore()
            if (store.containsAlias(keyAlias)) {
                store.deleteEntry(keyAlias)
            }
            if (credentials != null) {
                val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
                generator.init(
                    KeyGenParameterSpec.Builder(
                        keyAlias,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                )
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, generator.generateKey())
                val data = JSONObject()
                    .put("username", credentials.username)
                    .put("password", credentials.password)
                val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
                val ciphertext = Base64
                    .encodeToString(cipher.doFinal(data.toString().encodeToByteArray()), Base64.NO_WRAP)
                prefs.edit(commit = true) { putString("encrypted", "$iv:$ciphertext") }
            }
        }.isSuccess
    }

    private fun keyStore() = KeyStore.getInstance(KEYSTORE).apply {
        load(null)
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
