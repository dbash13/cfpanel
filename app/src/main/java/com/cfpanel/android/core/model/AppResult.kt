package com.cfpanel.android.core.model

sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Error(val error: AppError) : AppResult<Nothing>
}

sealed interface AppError {
    data object Unauthorized : AppError
    data object Forbidden : AppError
    data class RateLimited(val retryAfterSeconds: Long? = null) : AppError
    data object NetworkUnavailable : AppError
    data class ApiError(val code: Int? = null, val message: String) : AppError
    data class Unknown(val message: String? = null) : AppError
}
