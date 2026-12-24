package com.cfpanel.android.core.network

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

class DisallowedRequestException(message: String) : IOException(message)

/**
 * Enforces strict HTTPS, Cloudflare API host allowlist, and an explicit allowlist of
 * permitted HTTP methods/paths (read-only by default + strictly scoped v2 quick-edit paths).
 */
class CloudflareHostAllowlistInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url

        if (!url.scheme.equals(ALLOWED_SCHEME, ignoreCase = true)) {
            throw DisallowedRequestException("Only HTTPS requests are permitted.")
        }

        val host = url.host.lowercase()
        val method = request.method.uppercase()
        val path = url.encodedPath

        // Strictly allowlisted public read-only Cloudflare endpoints (DoH 1.1.1.1 & Status API)
        if (host == DOH_HOST) {
            if (method == "GET" && path == DOH_PATH) {
                return chain.proceed(request)
            }
            throw DisallowedRequestException("Only GET $DOH_PATH is permitted on $DOH_HOST.")
        }

        if (host == STATUS_HOST) {
            if (method == "GET" && path == STATUS_PATH) {
                return chain.proceed(request)
            }
            throw DisallowedRequestException("Only GET $STATUS_PATH is permitted on $STATUS_HOST.")
        }

        if (host != ALLOWED_HOST) {
            throw DisallowedRequestException("Host is not in the Cloudflare API allowlist.")
        }

        val isReadMethod = method == "GET" || method == "HEAD"
        val isGraphQlQuery = method == "POST" && path == GRAPHQL_PATH
        val isAllowedV2Mutation = when (method) {
            "POST" -> PURGE_CACHE_REGEX.matches(path) ||
                IP_ACCESS_RULES_REGEX.matches(path) ||
                DNS_RECORDS_COLLECTION_REGEX.matches(path) ||
                PAGES_DEPLOYMENT_RETRY_REGEX.matches(path)
            "PATCH" -> DNS_RECORD_REGEX.matches(path) ||
                ZONE_SETTING_REGEX.matches(path) ||
                RULESET_RULE_REGEX.matches(path) ||
                WORKER_SCRIPT_SETTINGS_REGEX.matches(path)
            "DELETE" -> DNS_RECORD_REGEX.matches(path)
            else -> false
        }

        if (!isReadMethod && !isGraphQlQuery && !isAllowedV2Mutation) {
            throw DisallowedRequestException("HTTP method '$method' on '$path' is not permitted.")
        }

        return chain.proceed(request)
    }

    companion object {
        const val ALLOWED_SCHEME = "https"
        const val ALLOWED_HOST = "api.cloudflare.com"
        const val GRAPHQL_PATH = "/client/v4/graphql"
        const val DOH_HOST = "cloudflare-dns.com"
        const val DOH_PATH = "/dns-query"
        const val STATUS_HOST = "www.cloudflarestatus.com"
        const val STATUS_PATH = "/api/v2/summary.json"

        private val PURGE_CACHE_REGEX = Regex("^/client/v4/zones/[^/]+/purge_cache$")
        private val IP_ACCESS_RULES_REGEX = Regex("^/client/v4/zones/[^/]+/firewall/access_rules/rules$")
        private val DNS_RECORDS_COLLECTION_REGEX = Regex("^/client/v4/zones/[^/]+/dns_records$")
        private val DNS_RECORD_REGEX = Regex("^/client/v4/zones/[^/]+/dns_records/[^/]+$")
        private val ZONE_SETTING_REGEX = Regex(
            "^/client/v4/zones/[^/]+/settings/(security_level|development_mode|always_use_https|min_tls_version|browser_check|tls_1_3|always_online|brotli|http3|automatic_https_rewrites|ipv6|websockets)$",
        )
        private val RULESET_RULE_REGEX = Regex("^/client/v4/zones/[^/]+/rulesets/[^/]+/rules/[^/]+$")
        private val WORKER_SCRIPT_SETTINGS_REGEX = Regex("^/client/v4/accounts/[^/]+/workers/scripts/[^/]+/script-settings$")
        private val PAGES_DEPLOYMENT_RETRY_REGEX = Regex("^/client/v4/accounts/[^/]+/pages/projects/[^/]+/deployments/[^/]+/retry$")
    }
}
