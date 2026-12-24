package com.cfpanel.android.core.network

import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import retrofit2.Response
import java.io.IOException

@Serializable
private data class CloudflareErrorEnvelope(
    val errors: List<CloudflareApiErrorDto> = emptyList(),
)

suspend fun <T> safeCloudflareCall(
    json: Json,
    block: suspend () -> Response<CloudflareResponseDto<T>>,
): AppResult<T> {
    return when (val full = safeCloudflareEnvelopeCall(json, block)) {
        is AppResult.Error -> full
        is AppResult.Success -> {
            val result = full.data.result
            if (result != null) {
                AppResult.Success(result)
            } else {
                AppResult.Error(AppError.ApiError(message = "Empty result from Cloudflare API."))
            }
        }
    }
}

suspend fun <T> safeCloudflareEnvelopeCall(
    json: Json,
    block: suspend () -> Response<CloudflareResponseDto<T>>,
): AppResult<CloudflareResponseDto<T>> {
    return try {
        val response = block()
        when (response.code()) {
            401 -> AppResult.Error(AppError.Unauthorized)
            403 -> AppResult.Error(AppError.Forbidden)
            429 -> {
                val retryAfter = response.headers()["Retry-After"]?.trim()?.toLongOrNull()
                AppResult.Error(AppError.RateLimited(retryAfterSeconds = retryAfter))
            }
            in 200..299 -> {
                val body = response.body()
                if (body != null && body.success && body.result != null) {
                    AppResult.Success(body)
                } else {
                    val firstError = body?.errors.orEmpty().firstOrNull()
                    AppResult.Error(
                        AppError.ApiError(
                            code = firstError?.code,
                            message = LogSanitizer.sanitize(firstError?.message)
                                .ifBlank { "Cloudflare API returned an unsuccessful response." },
                        ),
                    )
                }
            }
            else -> {
                val parsedError = parseErrorBody(json, response.errorBody()?.string())
                AppResult.Error(
                    AppError.ApiError(
                        code = parsedError?.code ?: response.code(),
                        message = LogSanitizer.sanitize(parsedError?.message)
                            .ifBlank { "HTTP ${response.code()}" },
                    ),
                )
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: DisallowedRequestException) {
        AppResult.Error(AppError.Unknown(LogSanitizer.sanitize(e.message)))
    } catch (e: InsecureTlsHandshakeException) {
        AppResult.Error(AppError.Unknown(LogSanitizer.sanitize(e.message)))
    } catch (e: ResponseTooLargeException) {
        AppResult.Error(AppError.Unknown(LogSanitizer.sanitize(e.message)))
    } catch (_: IOException) {
        AppResult.Error(AppError.NetworkUnavailable)
    } catch (e: Exception) {
        AppResult.Error(AppError.Unknown(LogSanitizer.sanitize(e.message)))
    }
}

suspend fun <T> safeGraphQlCall(
    block: suspend () -> Response<GraphQlResponseDto<T>>,
): AppResult<T> {
    return try {
        val response = block()
        when (response.code()) {
            401 -> AppResult.Error(AppError.Unauthorized)
            403 -> AppResult.Error(AppError.Forbidden)
            429 -> {
                val retryAfter = response.headers()["Retry-After"]?.trim()?.toLongOrNull()
                AppResult.Error(AppError.RateLimited(retryAfterSeconds = retryAfter))
            }
            in 200..299 -> {
                val body = response.body()
                val firstError = body?.errors.orEmpty().firstOrNull()
                if (firstError != null) {
                    val sanitized = LogSanitizer.sanitize(firstError.message)
                    if (sanitized.contains("auth", ignoreCase = true) ||
                        sanitized.contains("permission", ignoreCase = true) ||
                        sanitized.contains("forbidden", ignoreCase = true) ||
                        sanitized.contains("access", ignoreCase = true)
                    ) {
                        AppResult.Error(AppError.Forbidden)
                    } else {
                        AppResult.Error(AppError.ApiError(message = sanitized.ifBlank { "GraphQL query error." }))
                    }
                } else if (body?.data != null) {
                    AppResult.Success(body.data)
                } else {
                    AppResult.Error(AppError.ApiError(message = "Empty GraphQL response."))
                }
            }
            else -> AppResult.Error(AppError.ApiError(code = response.code(), message = "HTTP ${response.code()}"))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: DisallowedRequestException) {
        AppResult.Error(AppError.Unknown(LogSanitizer.sanitize(e.message)))
    } catch (e: InsecureTlsHandshakeException) {
        AppResult.Error(AppError.Unknown(LogSanitizer.sanitize(e.message)))
    } catch (e: ResponseTooLargeException) {
        AppResult.Error(AppError.Unknown(LogSanitizer.sanitize(e.message)))
    } catch (_: IOException) {
        AppResult.Error(AppError.NetworkUnavailable)
    } catch (e: Exception) {
        AppResult.Error(AppError.Unknown(LogSanitizer.sanitize(e.message)))
    }
}

private fun parseErrorBody(json: Json, rawBody: String?): CloudflareApiErrorDto? {
    if (rawBody.isNullOrBlank()) return null
    return runCatching {
        json.decodeFromString<CloudflareErrorEnvelope>(rawBody)
            .errors
            .firstOrNull()
    }.getOrNull()
}
