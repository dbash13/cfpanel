package com.cfpanel.android.core.data

import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.model.TokenVerification
import com.cfpanel.android.core.network.CloudflareApi
import com.cfpanel.android.core.network.safeCloudflareCall
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

interface TokenVerificationRepository {
    suspend fun verifyToken(rawToken: String): AppResult<TokenVerification>
}

@Singleton
class DefaultTokenVerificationRepository @Inject constructor(
    private val cloudflareApi: CloudflareApi,
    private val json: Json,
) : TokenVerificationRepository {

    override suspend fun verifyToken(rawToken: String): AppResult<TokenVerification> {
        val trimmed = rawToken.trim()
        if (trimmed.isBlank()) {
            return AppResult.Error(AppError.Unauthorized)
        }

        return when (val result = safeCloudflareCall(json) { cloudflareApi.verifyToken("Bearer $trimmed") }) {
            is AppResult.Error -> result
            is AppResult.Success -> {
                val dto = result.data
                if (!dto.status.equals("active", ignoreCase = true)) {
                    AppResult.Error(
                        AppError.ApiError(
                            message = "Token status is '${dto.status}'. An active token is required.",
                        ),
                    )
                } else {
                    AppResult.Success(
                        TokenVerification(
                            tokenId = dto.id,
                            status = dto.status,
                            expiresOn = dto.expiresOn,
                            notBefore = dto.notBefore,
                        ),
                    )
                }
            }
        }
    }
}
