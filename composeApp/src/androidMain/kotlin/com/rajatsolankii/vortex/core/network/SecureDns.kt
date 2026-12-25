package com.rajatsolankii.vortex.core.network

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Resolves hostnames with DNS-over-HTTPS (Cloudflare, then Google) instead of the network's DNS.
 * Some providers answer video hosts with a block page (for example Airtel's RPZ sinkhole), which
 * made streams fail to connect; encrypted DNS returns the real address. Answers are cached for
 * their TTL, and the system resolver is the last resort.
 */
object SecureDns : Dns {
    private const val MIN_TTL_SECONDS = 60L
    private const val MAX_TTL_SECONDS = 6 * 60 * 60L

    // Resolvers are reached by IP, so this client never needs DNS itself.
    private val endpoints = listOf(
        "https://1.1.1.1/dns-query",
        "https://8.8.8.8/resolve",
    )

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .callTimeout(3, TimeUnit.SECONDS)
            .dns(Dns.SYSTEM)
            .build()
    }

    private data class Entry(val addresses: List<InetAddress>, val expiresAtMs: Long)

    private val cache = ConcurrentHashMap<String, Entry>()

    override fun lookup(hostname: String): List<InetAddress> = lookup(hostname, Dns.SYSTEM)

    fun withFallback(fallback: Dns): Dns = Dns { hostname -> lookup(hostname, fallback) }

    fun lookup(hostname: String, fallback: Dns): List<InetAddress> {
        val host = hostname.lowercase()
        if (isLiteralOrLocal(host)) return fallback.lookup(hostname)
        val now = System.currentTimeMillis()
        cache[host]?.takeIf { it.expiresAtMs > now }?.let { return it.addresses }
        for (endpoint in endpoints) {
            val resolved = runCatching { query(endpoint, host) }.getOrNull() ?: continue
            if (resolved.first.isEmpty()) continue
            cache[host] = Entry(resolved.first, now + resolved.second * 1000L)
            return resolved.first
        }
        return fallback.lookup(hostname)
    }

    /** Addresses and TTL (seconds) for [host] from a JSON DoH [endpoint]. */
    private fun query(endpoint: String, host: String): Pair<List<InetAddress>, Long>? {
        val url = endpoint.toHttpUrl().newBuilder()
            .addQueryParameter("name", host)
            .addQueryParameter("type", "A")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/dns-json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            val json = JSONObject(body)
            if (json.optInt("Status", -1) != 0) return null
            val answers = json.optJSONArray("Answer") ?: return null
            val addresses = mutableListOf<InetAddress>()
            var ttl = MAX_TTL_SECONDS
            for (i in 0 until answers.length()) {
                val answer = answers.optJSONObject(i) ?: continue
                if (answer.optInt("type") != 1) continue // A records only
                val ip = answer.optString("data").takeIf { it.isNotBlank() } ?: continue
                addresses += InetAddress.getByAddress(host, ip.split('.').map { it.toInt().toByte() }.toByteArray())
                ttl = minOf(ttl, answer.optLong("TTL", MIN_TTL_SECONDS))
            }
            return addresses to ttl.coerceIn(MIN_TTL_SECONDS, MAX_TTL_SECONDS)
        }
    }

    private fun isLiteralOrLocal(host: String): Boolean =
        host == "localhost" ||
            host.endsWith(".local") ||
            host.all { it.isDigit() || it == '.' } ||
            ':' in host
}
