package com.cfpanel.android.core.network

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class CloudflareHostAllowlistInterceptorTest {

    private val interceptor = CloudflareHostAllowlistInterceptor()

    @Test
    fun `allows https GET to api cloudflare com`() {
        val request = Request.Builder()
            .url("https://api.cloudflare.com/client/v4/user/tokens/verify")
            .get()
            .build()
        val chain = mockChain(request)

        val response = interceptor.intercept(chain)

        assertEquals(200, response.code)
        verify(exactly = 1) { chain.proceed(request) }
    }

    @Test
    fun `allows https POST strictly to graphql endpoint`() {
        val request = Request.Builder()
            .url("https://api.cloudflare.com/client/v4/graphql")
            .post("""{"query":"{ viewer { zones { zoneTag } } }"}""".toRequestBody("application/json".toMediaType()))
            .build()
        val chain = mockChain(request)

        val response = interceptor.intercept(chain)

        assertEquals(200, response.code)
        verify(exactly = 1) { chain.proceed(request) }
    }

    @Test(expected = DisallowedRequestException::class)
    fun `blocks cleartext http requests`() {
        val request = Request.Builder()
            .url("http://api.cloudflare.com/client/v4/user/tokens/verify")
            .get()
            .build()
        interceptor.intercept(mockChain(request))
    }

    @Test(expected = DisallowedRequestException::class)
    fun `blocks non allowlisted hosts`() {
        val request = Request.Builder()
            .url("https://example.com/client/v4/user/tokens/verify")
            .get()
            .build()
        interceptor.intercept(mockChain(request))
    }

    @Test
    fun `allows v2 allowlisted purge_cache POST`() {
        val request = Request.Builder()
            .url("https://api.cloudflare.com/client/v4/zones/abc/purge_cache")
            .post("""{"purge_everything":true}""".toRequestBody("application/json".toMediaType()))
            .build()
        val chain = mockChain(request)

        val response = interceptor.intercept(chain)

        assertEquals(200, response.code)
        verify(exactly = 1) { chain.proceed(request) }
    }

    @Test
    fun `allows v2 allowlisted worker script settings PATCH`() {
        val request = Request.Builder()
            .url("https://api.cloudflare.com/client/v4/accounts/acc123/workers/scripts/my-worker/script-settings")
            .patch("""{"logpush":true}""".toRequestBody("application/json".toMediaType()))
            .build()
        val chain = mockChain(request)

        val response = interceptor.intercept(chain)

        assertEquals(200, response.code)
        verify(exactly = 1) { chain.proceed(request) }
    }

    @Test
    fun `allows v2 allowlisted ip access rule block POST`() {
        val request = Request.Builder()
            .url("https://api.cloudflare.com/client/v4/zones/z1/firewall/access_rules/rules")
            .post("""{"mode":"block"}""".toRequestBody("application/json".toMediaType()))
            .build()
        val chain = mockChain(request)

        val response = interceptor.intercept(chain)

        assertEquals(200, response.code)
        verify(exactly = 1) { chain.proceed(request) }
    }

    @Test
    fun `allows GET to cloudflare DoH and status endpoints`() {
        val dohReq = Request.Builder()
            .url("https://cloudflare-dns.com/dns-query?name=example.com&type=A")
            .get()
            .build()
        val statusReq = Request.Builder()
            .url("https://www.cloudflarestatus.com/api/v2/summary.json")
            .get()
            .build()

        assertEquals(200, interceptor.intercept(mockChain(dohReq)).code)
        assertEquals(200, interceptor.intercept(mockChain(statusReq)).code)
    }

    @Test(expected = DisallowedRequestException::class)
    fun `blocks POST to cloudflare DoH endpoint`() {
        val req = Request.Builder()
            .url("https://cloudflare-dns.com/dns-query")
            .post("{}".toRequestBody("application/json".toMediaType()))
            .build()
        interceptor.intercept(mockChain(req))
    }

    @Test(expected = DisallowedRequestException::class)
    fun `blocks non allowlisted mutating POST`() {
        val request = Request.Builder()
            .url("https://api.cloudflare.com/client/v4/zones/abc/custom_hostnames")
            .post("""{}""".toRequestBody("application/json".toMediaType()))
            .build()
        interceptor.intercept(mockChain(request))
    }

    @Test
    fun `allows v2 allowlisted dns record create POST and delete DELETE`() {
        val createReq = Request.Builder()
            .url("https://api.cloudflare.com/client/v4/zones/abc/dns_records")
            .post("""{"type":"A"}""".toRequestBody("application/json".toMediaType()))
            .build()
        val deleteReq = Request.Builder()
            .url("https://api.cloudflare.com/client/v4/zones/abc/dns_records/rec1")
            .delete()
            .build()
        assertEquals(200, interceptor.intercept(mockChain(createReq)).code)
        assertEquals(200, interceptor.intercept(mockChain(deleteReq)).code)
    }

    @Test(expected = DisallowedRequestException::class)
    fun `blocks DELETE requests`() {
        val request = Request.Builder()
            .url("https://api.cloudflare.com/client/v4/zones/abc")
            .delete()
            .build()
        interceptor.intercept(mockChain(request))
    }

    private fun mockChain(request: Request): Interceptor.Chain {
        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns request
        every { chain.proceed(request) } returns Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_2)
            .code(200)
            .message("OK")
            .body("{}".toResponseBody("application/json".toMediaType()))
            .build()
        return chain
    }
}
