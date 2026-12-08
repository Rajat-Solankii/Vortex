package com.rajatsolankii.vortex.features.debrid

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
internal data class RealDebridAddTorrentDto(
    val id: String? = null,
    val uri: String? = null,
)

@Serializable
internal data class RealDebridTorrentInfoDto(
    val id: String? = null,
    val filename: String? = null,
    @SerialName("original_filename") val originalFilename: String? = null,
    val hash: String? = null,
    val bytes: Long? = null,
    @SerialName("original_bytes") val originalBytes: Long? = null,
    val host: String? = null,
    val split: Int? = null,
    val progress: Int? = null,
    val status: String? = null,
    val files: List<RealDebridTorrentFileDto>? = null,
    val links: List<String>? = null,
)

@Serializable
internal data class RealDebridTorrentFileDto(
    val id: Int? = null,
    val path: String? = null,
    val bytes: Long? = null,
    val selected: Int? = null,
) {
    fun displayName(): String =
        path.orEmpty().substringAfterLast('/').ifBlank { path.orEmpty() }
}

@Serializable
internal data class RealDebridUnrestrictLinkDto(
    val id: String? = null,
    val filename: String? = null,
    val mimeType: String? = null,
    val filesize: Long? = null,
    val link: String? = null,
    val host: String? = null,
    val chunks: Int? = null,
    val crc: Int? = null,
    val download: String? = null,
    val streamable: Int? = null,
    val type: String? = null,
)
