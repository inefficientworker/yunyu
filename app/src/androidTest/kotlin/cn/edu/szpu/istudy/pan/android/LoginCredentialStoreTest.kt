package cn.edu.szpu.istudy.pan.android

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertFalse
import junit.framework.TestCase.assertNull
import junit.framework.TestCase.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test

class LoginCredentialStoreTest {
    @Test
    fun credentialsPersistAsCiphertextAndCanBeCleared() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val storageName = "test_login_credentials"
        val store = LoginCredentialStore(context, storageName)
        val credentials = LoginCredentials("测试账号", "dummy password")
        try {
            assertTrue(store.replace(credentials))
            val prefs = context.getSharedPreferences(storageName, Context.MODE_PRIVATE)
            val ciphertext = prefs.getString("encrypted", "").orEmpty()
            assertTrue(ciphertext.isNotEmpty())
            assertFalse(ciphertext.contains(credentials.username))
            assertFalse(ciphertext.contains(credentials.password))

            val reloaded = LoginCredentialStore(context, storageName).load()
            assertEquals(credentials.username, reloaded?.username)
            assertEquals(credentials.password, reloaded?.password)
            assertTrue(store.replace(null))
            assertNull(store.load())
            assertTrue(prefs.all.isEmpty())
        } finally {
            store.replace(null)
        }
    }
}
