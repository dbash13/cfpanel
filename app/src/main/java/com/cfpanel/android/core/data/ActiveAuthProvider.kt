package com.cfpanel.android.core.data

import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.security.ProfileVaultRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

data class ActiveAuthContext(
    val profileId: String,
    val bearerHeader: String,
)

@Singleton
class ActiveAuthProvider @Inject constructor(
    private val profileVaultRepository: ProfileVaultRepository,
) {
    suspend fun getActiveAuth(): AppResult<ActiveAuthContext> {
        val profile = profileVaultRepository.activeProfile.first()
            ?: return AppResult.Error(AppError.Unauthorized)
        return when (val tokenResult = profileVaultRepository.getTokenForProfile(profile.id)) {
            is AppResult.Error -> tokenResult
            is AppResult.Success -> AppResult.Success(
                ActiveAuthContext(
                    profileId = profile.id,
                    bearerHeader = "Bearer ${tokenResult.data}",
                ),
            )
        }
    }
}
