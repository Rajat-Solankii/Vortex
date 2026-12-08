package com.rajatsolankii.vortex.features.debrid

import com.rajatsolankii.vortex.features.addons.RawHttpResponse
import com.rajatsolankii.vortex.features.addons.DefaultRawHttpResponseMaxBytes
import com.rajatsolankii.vortex.features.addons.httpRequestRaw
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal data class DebridApiResponse<T>(
    val status: Int,
    val body: T?,
    val rawBody: String,
) {
    val isSuccessful: Boolean
        get() = status in 200..299
}

internal object DebridApiJson {
    @OptIn(ExperimentalSerializationApi::class)
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
}

internal object RealDebridApiClient {
    private const val BASE_URL = "https://api.real-debrid.com/rest/1.0"

    suspend fun validateApiKey(apiKey: String): Boolean =
        httpRequestRaw(
            method = "GET",
            url = "$BASE_URL/user",
            headers = authHeaders(apiKey.trim()),
            body = "",
        ).status in 200..299

    suspend fun addMagnet(apiKey: String, magnet: String): DebridApiResponse<RealDebridAddTorrentDto> =
        formRequest(
            method = "POST",
            url = "$BASE_URL/torrents/addMagnet",
            apiKey = apiKey,
            fields = listOf("magnet" to magnet),
        )

    suspend fun getTorrentInfo(apiKey: String, id: String): DebridApiResponse<RealDebridTorrentInfoDto> =
        request(
            method = "GET",
            url = "$BASE_URL/torrents/info/${encodePathSegment(id)}",
            apiKey = apiKey,
        )

    suspend fun selectFiles(apiKey: String, id: String, files: String): DebridApiResponse<Unit> =
        formRequest(
            method = "POST",
            url = "$BASE_URL/torrents/selectFiles/${encodePathSegment(id)}",
            apiKey = apiKey,
            fields = listOf("files" to files),
        )

    suspend fun unrestrictLink(apiKey: String, link: String): DebridApiResponse<RealDebridUnrestrictLinkDto> =
        formRequest(
            method = "POST",
            url = "$BASE_URL/unrestrict/link",
            apiKey = apiKey,
            fields = listOf("link" to link),
        )

    suspend fun deleteTorrent(apiKey: String, id: String): DebridApiResponse<Unit> =
        request(
            method = "DELETE",
            url = "$BASE_URL/torrents/delete/${encodePathSegment(id)}",
            apiKey = apiKey,
        )

    private suspend inline fun <reified T> formRequest(
        method: String,
        url: String,
        apiKey: String,
        fields: List<Pair<String, String>>,
    ): DebridApiResponse<T> {
        val body = fields.joinToString("&") { (key, value) ->
            "${encodeFormValue(key)}=${encodeFormValue(value)}"
        }
        return request(
            method = method,
            url = url,
            apiKey = apiKey,
            body = body,
            contentType = "application/x-www-form-urlencoded",
        )
    }

    private suspend inline fun <reified T> request(
        method: String,
        url: String,
        apiKey: String,
        body: String = "",
        contentType: String? = null,
    ): DebridApiResponse<T> {
        val headers = authHeaders(apiKey) + listOfNotNull(
            contentType?.let { "Content-Type" to it },
            "Accept" to "application/json",
        )
        val response = httpRequestRaw(
            method = method,
            url = url,
            headers = headers,
            body = body,
        )
        return DebridApiResponse(
            status = response.status,
            body = response.decodeBody<T>(),
            rawBody = response.body,
        )
    }

    private fun authHeaders(apiKey: String): Map<String, String> =
        mapOf("Authorization" to "Bearer $apiKey")
}

object DebridCredentialValidator {
    suspend fun validateProvider(providerId: String, apiKey: String): Boolean {
        val normalized = apiKey.trim()
        if (normalized.isBlank()) return false
        return DebridProviderApis.apiFor(providerId)?.validateApiKey(normalized) == true
    }
}

private inline fun <reified T> RawHttpResponse.decodeBody(): T? {
    if (body.isBlank() || T::class == Unit::class) return null
    return try {
        DebridApiJson.json.decodeFromString<T>(body)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun multipartFormBody(boundary: String, vararg fields: Pair<String, String>): String =
    buildString {
        fields.forEach { (name, value) ->
            append("--").append(boundary).append("\r\n")
            append("Content-Disposition: form-data; name=\"").append(name).append("\"\r\n\r\n")
            append(value).append("\r\n")
        }
        append("--").append(boundary).append("--\r\n")
    }
