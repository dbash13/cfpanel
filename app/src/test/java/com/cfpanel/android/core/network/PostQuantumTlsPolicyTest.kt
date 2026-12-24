package com.cfpanel.android.core.network

import io.mockk.every
import io.mockk.mockk
import okhttp3.CipherSuite
import okhttp3.Handshake
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.TlsVersion
import org.junit.Assert.assertEquals
import org.junit.Test

class PostQuantumTlsPolicyTest {

    @Test
    fun `enforces strict TLS 1_3 only with RFC 8446 AEAD ciphers`() {
        val specs = PostQuantumTlsPolicy.buildConnectionSpecs()
        assertEquals(1, specs.size)
        val spec = specs.first()
        assertEquals(listOf(TlsVersion.TLS_1_3), spec.tlsVersions)
        assertEquals(
            listOf(
                CipherSuite.TLS_AES_256_GCM_SHA384,
                CipherSuite.TLS_CHACHA20_POLY1305_SHA256,
                CipherSuite.TLS_AES_128_GCM_SHA256,
            ),
            spec.cipherSuites,
        )
    }

    @Test
    fun `enforcement interceptor allows TLS 1_3 with AES 256 and AES 128 GCM`() {
        val interceptor = PostQuantumTlsEnforcementInterceptor()
        assertEquals(200, interceptor.intercept(mockChain(TlsVersion.TLS_1_3, CipherSuite.TLS_AES_256_GCM_SHA384)).code)
        assertEquals(200, interceptor.intercept(mockChain(TlsVersion.TLS_1_3, CipherSuite.TLS_AES_128_GCM_SHA256)).code)
    }

    @Test(expected = InsecureTlsHandshakeException::class)
    fun `enforcement interceptor rejects TLS 1_2 downgrade`() {
        val interceptor = PostQuantumTlsEnforcementInterceptor()
        val chain = mockChain(TlsVersion.TLS_1_2, CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384)
        interceptor.intercept(chain)
    }

    @Test(expected = InsecureTlsHandshakeException::class)
    fun `enforcement interceptor rejects non TLS 1_3 cipher suite`() {
        val interceptor = PostQuantumTlsEnforcementInterceptor()
        val chain = mockChain(TlsVersion.TLS_1_3, CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256)
        interceptor.intercept(chain)
    }

    private fun mockChain(tlsVersion: TlsVersion, cipherSuite: CipherSuite): Interceptor.Chain {
        val req = Request.Builder().url("https://api.cloudflare.com/client/v4/zones").get().build()
        val handshake = Handshake.get(tlsVersion, cipherSuite, emptyList(), emptyList())
        val resp = Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_2)
            .code(200)
            .message("OK")
            .handshake(handshake)
            .body("{}".toResponseBody("application/json".toMediaType()))
            .build()
        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns req
        every { chain.proceed(req) } returns resp
        return chain
    }
}
