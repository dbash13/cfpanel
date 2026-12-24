package com.cfpanel.android.core.network

import okhttp3.CipherSuite
import okhttp3.ConnectionSpec
import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.TlsVersion
import java.io.IOException

class InsecureTlsHandshakeException(message: String) : IOException(message)

/**
 * Strict Post-Quantum (NIST FIPS 203 ML-KEM / TLS 1.3) policy for Android 14+ (API 34+).
 *
 * - Strictly enforces TLS 1.3 only (zero TLS 1.2 downgrade fallback) so Android's Mainline
 *   BoringSSL/Conscrypt negotiates hybrid Post-Quantum key exchange (X25519MLKEM768) with
 *   Cloudflare's edge.
 * - Allows the three RFC 8446 TLS 1.3 AEAD cipher suites (preferring 256-bit first). Note that
 *   BoringSSL intentionally ignores client-side TLS 1.3 cipher restriction and Cloudflare's edge
 *   frequently selects TLS_AES_128_GCM_SHA256 alongside X25519MLKEM768 on ARM64 hardware AES.
 */
object PostQuantumTlsPolicy {

    val ALLOWED_TLS_1_3_CIPHERS: Array<CipherSuite> = arrayOf(
        CipherSuite.TLS_AES_256_GCM_SHA384,
        CipherSuite.TLS_CHACHA20_POLY1305_SHA256,
        CipherSuite.TLS_AES_128_GCM_SHA256,
    )

    fun buildConnectionSpecs(): List<ConnectionSpec> = listOf(
        ConnectionSpec.Builder(ConnectionSpec.RESTRICTED_TLS)
            .tlsVersions(TlsVersion.TLS_1_3)
            .cipherSuites(*ALLOWED_TLS_1_3_CIPHERS)
            .build(),
    )

    fun isAllowedCipherSuite(cipherSuite: CipherSuite): Boolean =
        cipherSuite in ALLOWED_TLS_1_3_CIPHERS
}

/**
 * Network interceptor that fails closed if any negotiated TLS handshake downgrades below TLS 1.3
 * or negotiates a non-RFC 8446 AEAD cipher suite.
 */
class PostQuantumTlsEnforcementInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val handshake = response.handshake
        if (handshake != null) {
            if (handshake.tlsVersion != TlsVersion.TLS_1_3) {
                response.close()
                throw InsecureTlsHandshakeException(
                    "TLS downgrade rejected: expected TLS 1.3 for post-quantum key exchange, got ${handshake.tlsVersion}.",
                )
            }
            if (!PostQuantumTlsPolicy.isAllowedCipherSuite(handshake.cipherSuite)) {
                response.close()
                throw InsecureTlsHandshakeException(
                    "Unsupported TLS cipher suite rejected: ${handshake.cipherSuite}.",
                )
            }
        }
        return response
    }
}
