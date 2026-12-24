package com.cfpanel.android.core.data

import com.cfpanel.android.core.model.AppError
import com.cfpanel.android.core.model.AppResult
import com.cfpanel.android.core.network.CloudflareApi
import com.cfpanel.android.core.network.CloudflareResponseDto
import com.cfpanel.android.core.network.TokenVerifyResultDto
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class DefaultTokenVerificationRepositoryTest {

    private val api = mockk<CloudflareApi>()
    private val json = Json { ignoreUnknownKeys = true }
    private val repository = DefaultTokenVerificationRepository(api, json)

    @Test
    fun `blank token fails fast without network call`() = runTest {
        val result = repository.verifyToken("   ")

        assertEquals(AppResult.Error(AppError.Unauthorized), result)
        coVerify(exactly = 0) { api.verifyToken(any()) }
    }

    @Test
    fun `active token returns verification details`() = runTest {
        coEvery { api.verifyToken("Bearer fake-test-token") } returns Response.success(
            CloudflareResponseDto(
                success = true,
                result = TokenVerifyResultDto(
                    id = "tok-123",
                    status = "active",
                    expiresOn = "2027-01-01T00:00:00Z",
                ),
            ),
        )

        val result = repository.verifyToken(" fake-test-token ")

        assertTrue(result is AppResult.Success)
        val data = (result as AppResult.Success).data
        assertEquals("tok-123", data.tokenId)
        assertEquals("active", data.status)
        assertEquals("2027-01-01T00:00:00Z", data.expiresOn)
    }

    @Test
    fun `disabled token is rejected`() = runTest {
        coEvery { api.verifyToken("Bearer fake-disabled-token") } returns Response.success(
            CloudflareResponseDto(
                success = true,
                result = TokenVerifyResultDto(
                    id = "tok-124",
                    status = "disabled",
                ),
            ),
        )

        val result = repository.verifyToken("fake-disabled-token")

        assertTrue(result is AppResult.Error)
        assertTrue((result as AppResult.Error).error is AppError.ApiError)
    }

    @Test
    fun `http 401 maps to unauthorized`() = runTest {
        coEvery { api.verifyToken(any()) } returns Response.error(
            401,
            """{"success":false,"errors":[{"code":1000,"message":"Invalid"}]}"""
                .toResponseBody("application/json".toMediaType()),
        )

        val result = repository.verifyToken("fake-bad-token")

        assertEquals(AppResult.Error(AppError.Unauthorized), result)
    }

    @Test
    fun `http 429 maps to rate limited with retry after`() = runTest {
        val rawResponse = okhttp3.Response.Builder()
            .code(429)
            .message("Too Many Requests")
            .protocol(okhttp3.Protocol.HTTP_2)
            .request(okhttp3.Request.Builder().url("https://api.cloudflare.com/client/v4/user/tokens/verify").build())
            .headers(Headers.headersOf("Retry-After", "45"))
            .build()
        coEvery { api.verifyToken(any()) } returns Response.error(
            "".toResponseBody("application/json".toMediaType()),
            rawResponse,
        )

        val result = repository.verifyToken("fake-rate-limited-token")

        assertEquals(AppResult.Error(AppError.RateLimited(45L)), result)
    }

    @Test
    fun `io exception maps to network unavailable`() = runTest {
        coEvery { api.verifyToken(any()) } throws IOException("No route to host")

        val result = repository.verifyToken("fake-offline-token")

        assertEquals(AppResult.Error(AppError.NetworkUnavailable), result)
    }
}
