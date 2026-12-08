package com.rajatsolankii.vortex.features.profiles

import co.touchlab.kermit.Logger
import com.rajatsolankii.vortex.features.addons.httpPostJson
import com.rajatsolankii.vortex.features.vortex.VortexApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

enum class AvatarGalleryCategory { ANIME, MOVIES }

data class GalleryAvatar(
    val id: String,
    val name: String,
    val subtitle: String?,
    val imageUrl: String,
    val category: AvatarGalleryCategory,
)

/**
 * Profile avatars picked from anime characters (AniList) and movie & TV stars (TMDB via the
 * Vortex proxy). Both lists are searchable.
 */
object AvatarGalleryRepository {
    private const val ANILIST_ENDPOINT = "https://graphql.anilist.co"
    private const val PAGE_SIZE = 36
    private val log = Logger.withTag("AvatarGallery")
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = mutableMapOf<String, List<GalleryAvatar>>()

    suspend fun load(query: String): List<GalleryAvatar> {
        val key = query.trim().lowercase()
        cache[key]?.let { return it }
        val result = coroutineScope {
            val anime = async { safely { animeCharacters(key) } }
            val movies = async { safely { movieStars(key) } }
            anime.await() + movies.await()
        }
        if (result.isNotEmpty()) cache[key] = result
        return result
    }

    private suspend fun animeCharacters(search: String): List<GalleryAvatar> {
        val query = """
            query (${'$'}search: String, ${'$'}perPage: Int) {
              Page(page: 1, perPage: ${'$'}perPage) {
                characters(search: ${'$'}search, sort: [FAVOURITES_DESC]) {
                  id
                  name { full }
                  image { large }
                  media(perPage: 1, sort: [POPULARITY_DESC]) { nodes { title { english romaji } } }
                }
              }
            }
        """.trimIndent()
        val body = buildJsonObject {
            put("query", query)
            put("variables", buildJsonObject {
                if (search.isNotBlank()) put("search", search)
                put("perPage", PAGE_SIZE)
            })
        }.toString()
        val root = json.parseToJsonElement(httpPostJson(ANILIST_ENDPOINT, body)).jsonObject
        val characters = root.obj("data")?.obj("Page")?.get("characters") as? JsonArray ?: return emptyList()
        return characters.mapNotNull { element ->
            val character = element as? JsonObject ?: return@mapNotNull null
            val id = character["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val image = character.obj("image")?.string("large")
                ?.takeUnless { it.contains("/default.") } ?: return@mapNotNull null
            val name = character.obj("name")?.string("full") ?: return@mapNotNull null
            val title = (character.obj("media")?.get("nodes") as? JsonArray)
                ?.firstOrNull()?.jsonObject?.obj("title")
                ?.let { it.string("english") ?: it.string("romaji") }
            GalleryAvatar("anilist:$id", name, title, image, AvatarGalleryCategory.ANIME)
        }
    }

    private suspend fun movieStars(search: String): List<GalleryAvatar> {
        val response = if (search.isBlank()) {
            VortexApi.tmdb("person/popular")
        } else {
            VortexApi.tmdb("search/person", mapOf("query" to search, "include_adult" to "false"))
        }
        val results = response["results"]?.jsonArray ?: return emptyList()
        return results.mapNotNull { element ->
            val person = element as? JsonObject ?: return@mapNotNull null
            val id = person["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val image = VortexApi.image(person.string("profile_path"), "w342") ?: return@mapNotNull null
            val name = person.string("name") ?: return@mapNotNull null
            val knownFor = (person["known_for"] as? JsonArray)
                ?.firstOrNull()?.jsonObject
                ?.let { it.string("title") ?: it.string("name") }
            GalleryAvatar("tmdb:$id", name, knownFor, image, AvatarGalleryCategory.MOVIES)
        }.take(PAGE_SIZE)
    }

    private suspend fun safely(block: suspend () -> List<GalleryAvatar>): List<GalleryAvatar> =
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            log.w(error) { "Avatar gallery source failed" }
            emptyList()
        }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.string(key: String): String? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
}
