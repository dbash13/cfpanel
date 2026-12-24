package com.cfpanel.android.core.designsystem.components

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.cfpanel.android.R
import com.cfpanel.android.core.model.AppError

sealed interface UiText {
    data class Resource(
        @StringRes val resId: Int,
        val args: List<Any> = emptyList(),
    ) : UiText

    data class Dynamic(val value: String) : UiText
}

@Composable
fun UiText.asString(): String = when (this) {
    is UiText.Resource -> stringResource(resId, *args.toTypedArray())
    is UiText.Dynamic -> value
}

fun AppError.toUiText(): UiText = when (this) {
    AppError.Unauthorized -> UiText.Resource(R.string.error_unauthorized)
    AppError.Forbidden -> UiText.Resource(R.string.error_forbidden)
    is AppError.RateLimited -> if (retryAfterSeconds != null) {
        UiText.Resource(R.string.error_rate_limited_seconds, listOf(retryAfterSeconds))
    } else {
        UiText.Resource(R.string.error_rate_limited)
    }
    AppError.NetworkUnavailable -> UiText.Resource(R.string.error_network_unavailable)
    is AppError.ApiError -> UiText.Dynamic(message)
    is AppError.Unknown -> if (!message.isNullOrBlank()) {
        UiText.Dynamic(message)
    } else {
        UiText.Resource(R.string.error_unknown)
    }
}
