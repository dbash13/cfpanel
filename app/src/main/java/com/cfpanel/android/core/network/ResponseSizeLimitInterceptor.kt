package com.cfpanel.android.core.network

import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.Source
import okio.buffer
import java.io.IOException

class ResponseTooLargeException(message: String) : IOException(message)

/**
 * Protects the app against unexpectedly large API payloads.
 */
class ResponseSizeLimitInterceptor(
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val body = response.body ?: return response

        val declaredLength = body.contentLength()
        if (declaredLength > maxBytes) {
            body.close()
            throw ResponseTooLargeException("Response exceeds maximum allowed size of $maxBytes bytes.")
        }

        val limitedSource = MaxBytesSource(body.source(), maxBytes)
        val wrappedBody = limitedSource.buffer().asResponseBody(body.contentType(), declaredLength)
        return response.newBuilder().body(wrappedBody).build()
    }

    private class MaxBytesSource(
        delegate: Source,
        private val maxBytes: Long,
    ) : ForwardingSource(delegate) {
        private var totalRead: Long = 0L

        override fun read(sink: Buffer, byteCount: Long): Long {
            val bytesRead = super.read(sink, byteCount)
            if (bytesRead > 0L) {
                totalRead += bytesRead
                if (totalRead > maxBytes) {
                    throw ResponseTooLargeException("Response stream exceeded $maxBytes bytes.")
                }
            }
            return bytesRead
        }
    }

    companion object {
        const val DEFAULT_MAX_BYTES: Long = 5L * 1024L * 1024L // 5 MiB
    }
}
