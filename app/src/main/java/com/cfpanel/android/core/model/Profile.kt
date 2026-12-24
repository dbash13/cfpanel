package com.cfpanel.android.core.model

data class UserProfile(
    val id: String,
    val name: String,
    val tokenId: String,
    val tokenStatus: String,
    val expiresOn: String? = null,
    val notBefore: String? = null,
    val createdAtEpochMs: Long,
)

data class TokenVerification(
    val tokenId: String,
    val status: String,
    val expiresOn: String? = null,
    val notBefore: String? = null,
)
