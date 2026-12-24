package com.cfpanel.android.core.security

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.TokenVerification
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class DataStoreProfileVaultRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeTokenCrypto : TokenCrypto {
        override fun encrypt(plaintext: String, associatedData: String): String =
            "enc:$associatedData:${plaintext.reversed()}"

        override fun decrypt(ciphertext: String, associatedData: String): String {
            val prefix = "enc:$associatedData:"
            require(ciphertext.startsWith(prefix)) { "AAD mismatch" }
            return ciphertext.removePrefix(prefix).reversed()
        }
    }

    private fun createRepository(scope: TestScope): DataStoreProfileVaultRepository {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope.backgroundScope,
            produceFile = { tempFolder.newFile("vault_test.preferences_pb") },
        )
        return DataStoreProfileVaultRepository(
            dataStore = dataStore,
            tokenCrypto = FakeTokenCrypto(),
            json = Json { ignoreUnknownKeys = true },
        )
    }

    @Test
    fun `supports multiple profiles with isolated encrypted tokens and active switching`() = runTest(UnconfinedTestDispatcher()) {
        val repo = createRepository(this)

        val first = (repo.saveProfile(
            name = "Personal",
            rawToken = "dummy-token-one",
            verification = TokenVerification(tokenId = "id-1", status = "active"),
        ) as AppResult.Success).data

        val second = (repo.saveProfile(
            name = "Work",
            rawToken = "dummy-token-two",
            verification = TokenVerification(tokenId = "id-2", status = "active"),
        ) as AppResult.Success).data

        assertEquals(2, repo.profiles.first().size)
        assertEquals(second.id, repo.activeProfile.first()?.id)
        assertEquals(AppResult.Success("dummy-token-two"), repo.getActiveToken())
        assertEquals(AppResult.Success("dummy-token-one"), repo.getTokenForProfile(first.id))

        repo.setActiveProfile(first.id)
        assertEquals(first.id, repo.activeProfile.first()?.id)
        assertEquals(AppResult.Success("dummy-token-one"), repo.getActiveToken())

        // Delete active profile -> falls back to remaining profile and wipes deleted token
        repo.deleteProfile(first.id)
        assertEquals(1, repo.profiles.first().size)
        assertEquals(second.id, repo.activeProfile.first()?.id)
        assertEquals(AppResult.Error(AppError.Unauthorized), repo.getTokenForProfile(first.id))

        // Delete last profile -> active profile becomes null
        repo.deleteProfile(second.id)
        assertTrue(repo.profiles.first().isEmpty())
        assertNull(repo.activeProfile.first())
    }

    @Test
    fun `persists biometric lock preference`() = runTest(UnconfinedTestDispatcher()) {
        val repo = createRepository(this)

        assertFalse(repo.biometricLockEnabled.first())
        repo.setBiometricLockEnabled(true)
        assertTrue(repo.biometricLockEnabled.first())
    }
}
