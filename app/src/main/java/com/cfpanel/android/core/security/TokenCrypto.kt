package com.cfpanel.android.core.security

import android.content.Context
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

interface TokenCrypto {
    fun encrypt(plaintext: String, associatedData: String): String
    fun decrypt(ciphertext: String, associatedData: String): String
}

/**
 * Encrypts and decrypts Cloudflare API tokens using Google Tink AEAD backed by Android Keystore.
 * Each token is cryptographically bound to its profile ID via Associated Data (AAD).
 */
@Singleton
class TinkTokenCrypto @Inject constructor(
    @ApplicationContext private val context: Context,
) : TokenCrypto {

    private val aead: Aead by lazy {
        AeadConfig.register()
        val keysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, PREF_FILE_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
        keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    override fun encrypt(plaintext: String, associatedData: String): String {
        val encrypted = aead.encrypt(
            plaintext.toByteArray(StandardCharsets.UTF_8),
            associatedData.toByteArray(StandardCharsets.UTF_8),
        )
        return Base64.getEncoder().encodeToString(encrypted)
    }

    override fun decrypt(ciphertext: String, associatedData: String): String {
        val decoded = Base64.getDecoder().decode(ciphertext)
        val decrypted = aead.decrypt(
            decoded,
            associatedData.toByteArray(StandardCharsets.UTF_8),
        )
        return String(decrypted, StandardCharsets.UTF_8)
    }

    companion object {
        private const val KEYSET_NAME = "cfpanel_token_keyset"
        private const val PREF_FILE_NAME = "cfpanel_tink_keyset_prefs"
        private const val MASTER_KEY_URI = "android-keystore://cfpanel_master_key"
    }
}
