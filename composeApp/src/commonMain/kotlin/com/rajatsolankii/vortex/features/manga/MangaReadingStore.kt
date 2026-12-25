package com.rajatsolankii.vortex.features.manga

import com.rajatsolankii.vortex.core.storage.ProfileScopedKey
import com.rajatsolankii.vortex.features.profiles.ProfileRepository
import com.rajatsolankii.vortex.features.taste.TasteStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.time.Clock

@Serializable
private data class PersistedMangaStore(
    val entries: Map<String, MangaSavedEntry> = emptyMap(),
    val linkedSources: Map<String, PairKey> = emptyMap(),
)

@Serializable
private data class PairKey(
    val sourceId: String,
    val sourceMangaId: String,
)

/**
 * Per-profile local reading library, progress, chapter/page bookmarks, and reader preferences.
 * Backed by [TasteStorage] + [ProfileScopedKey] so it works identically on Android and iOS.
 */
object MangaReadingStore {
    private const val STORE_KEY = "manga_reading_store_v1"
    private const val PREFS_KEY = "manga_reader_prefs_v1"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private var loadedProfileId: Int? = null
    private var prefsLoaded = false

    private val _entries = MutableStateFlow<Map<String, MangaSavedEntry>>(emptyMap())
    val entries: StateFlow<Map<String, MangaSavedEntry>> = _entries.asStateFlow()

    private val _prefs = MutableStateFlow(MangaReaderPrefs())
    val prefs: StateFlow<MangaReaderPrefs> = _prefs.asStateFlow()

    private var linkedSources: Map<String, PairKey> = emptyMap()

    fun ensureLoaded() {
        if (!prefsLoaded) {
            prefsLoaded = true
            _prefs.value = TasteStorage.load(PREFS_KEY)
                ?.let { raw -> runCatching { json.decodeFromString<MangaReaderPrefs>(raw) }.getOrNull() }
                ?: MangaReaderPrefs()
        }
        val profileId = ProfileRepository.activeProfileId
        if (loadedProfileId == profileId) return
        loadedProfileId = profileId
        val loaded = TasteStorage.load(ProfileScopedKey.of(STORE_KEY, profileId))
            ?.let { raw -> runCatching { json.decodeFromString<PersistedMangaStore>(raw) }.getOrNull() }
            ?: PersistedMangaStore()
        _entries.value = loaded.entries
        linkedSources = loaded.linkedSources
    }

    fun entry(mangaId: String): MangaSavedEntry? {
        ensureLoaded()
        return _entries.value[mangaId]
    }

    fun continueReading(): List<MangaSavedEntry> {
        ensureLoaded()
        return _entries.value.values
            .filter { it.hasProgress && !it.hiddenFromContinue }
            .sortedByDescending { it.updatedAtMs }
    }

    fun hideFromContinue(mangaId: String) {
        ensureLoaded()
        val existing = _entries.value[mangaId] ?: return
        _entries.update { it + (mangaId to existing.copy(hiddenFromContinue = true)) }
        persist()
    }

    fun bookmarked(): List<MangaSavedEntry> {
        ensureLoaded()
        return _entries.value.values
            .filter { it.bookmarked }
            .sortedByDescending { it.updatedAtMs }
    }

    fun linkedSource(mangaId: String): Pair<String, String>? {
        ensureLoaded()
        val pair = linkedSources[mangaId] ?: return null
        return pair.sourceId to pair.sourceMangaId
    }

    fun rememberSource(mangaId: String, sourceId: String, sourceMangaId: String) {
        ensureLoaded()
        linkedSources = linkedSources + (mangaId to PairKey(sourceId, sourceMangaId))
        persist()
    }

    fun toggleBookmark(title: MangaTitle): Boolean {
        ensureLoaded()
        val key = title.stableId
        val existing = _entries.value[key]
        val nextValue = !(existing?.bookmarked ?: false)
        val now = Clock.System.now().toEpochMilliseconds()
        val updated = (existing ?: MangaSavedEntry(
            mangaId = key,
            title = title.title,
            coverUrl = title.bestCover,
            kind = title.kind,
        )).copy(
            title = title.title,
            coverUrl = title.bestCover ?: existing?.coverUrl,
            kind = if (title.kind != MangaKind.OTHER) title.kind else existing?.kind ?: MangaKind.OTHER,
            bookmarked = nextValue,
            status = if (nextValue) (existing?.status ?: "PLANNING") else "NONE",
            updatedAtMs = now,
        )
        _entries.update { it + (key to updated) }
        persist()
        return nextValue
    }

    fun recordProgress(
        mangaId: String,
        title: String,
        coverUrl: String?,
        sourceId: String,
        sourceMangaId: String,
        chapterId: String,
        chapterNumber: String?,
        page: Int,
        pageCount: Int,
    ) {
        ensureLoaded()
        val now = Clock.System.now().toEpochMilliseconds()
        val existing = _entries.value[mangaId]
        val chKey = chapterProgressKey(chapterNumber, chapterId)
        val finished = pageCount > 0 && page >= pageCount - 1
        val nextRead = if (finished) {
            (existing?.readChapterKeys ?: emptySet()) + chKey
        } else {
            existing?.readChapterKeys ?: emptySet()
        }
        val updated = (existing ?: MangaSavedEntry(
            mangaId = mangaId,
            title = title,
            coverUrl = coverUrl,
        )).copy(
            title = title.ifBlank { existing?.title.orEmpty() },
            coverUrl = coverUrl ?: existing?.coverUrl,
            lastSourceId = sourceId,
            lastSourceMangaId = sourceMangaId,
            lastChapterId = chapterId,
            lastChapterNumber = chapterNumber,
            lastPage = page.coerceAtLeast(0),
            lastPageCount = pageCount.coerceAtLeast(0),
            readChapterKeys = nextRead,
            status = if (existing?.bookmarked == true) "READING" else (existing?.status ?: "READING"),
            hiddenFromContinue = false,
            updatedAtMs = now,
        )
        linkedSources = linkedSources + (mangaId to PairKey(sourceId, sourceMangaId))
        _entries.update { it + (mangaId to updated) }
        persist()
    }

    fun toggleChapterRead(mangaId: String, title: String, coverUrl: String?, chapter: MangaChapter) {
        ensureLoaded()
        val existing = _entries.value[mangaId] ?: MangaSavedEntry(mangaId = mangaId, title = title, coverUrl = coverUrl)
        val key = chapterProgressKey(chapter.chapterNumber, chapter.id)
        val next = if (key in existing.readChapterKeys) existing.readChapterKeys - key else existing.readChapterKeys + key
        _entries.update { it + (mangaId to existing.copy(readChapterKeys = next, updatedAtMs = Clock.System.now().toEpochMilliseconds())) }
        persist()
    }

    fun toggleChapterBookmark(mangaId: String, title: String, coverUrl: String?, chapter: MangaChapter) {
        ensureLoaded()
        val existing = _entries.value[mangaId] ?: MangaSavedEntry(mangaId = mangaId, title = title, coverUrl = coverUrl)
        val key = chapterProgressKey(chapter.chapterNumber, chapter.id)
        val next = if (key in existing.bookmarkedChapterKeys) existing.bookmarkedChapterKeys - key else existing.bookmarkedChapterKeys + key
        _entries.update { it + (mangaId to existing.copy(bookmarkedChapterKeys = next)) }
        persist()
    }

    fun togglePageBookmark(mangaId: String, chapterId: String, page: Int): Boolean {
        ensureLoaded()
        val existing = _entries.value[mangaId] ?: return false
        val currentPages = existing.bookmarkedPages[chapterId].orEmpty()
        val adding = page !in currentPages
        val updatedPages = if (adding) currentPages + page else currentPages - page
        val nextMap = if (updatedPages.isEmpty()) {
            existing.bookmarkedPages - chapterId
        } else {
            existing.bookmarkedPages + (chapterId to updatedPages)
        }
        _entries.update { it + (mangaId to existing.copy(bookmarkedPages = nextMap)) }
        persist()
        return adding
    }

    fun isChapterRead(entry: MangaSavedEntry?, chapter: MangaChapter): Boolean =
        entry != null && chapterProgressKey(chapter.chapterNumber, chapter.id) in entry.readChapterKeys

    fun isChapterBookmarked(entry: MangaSavedEntry?, chapter: MangaChapter): Boolean =
        entry != null && chapterProgressKey(chapter.chapterNumber, chapter.id) in entry.bookmarkedChapterKeys

    fun isPageBookmarked(mangaId: String, chapterId: String, page: Int): Boolean =
        page in (_entries.value[mangaId]?.bookmarkedPages?.get(chapterId).orEmpty())

    fun updatePrefs(transform: (MangaReaderPrefs) -> MangaReaderPrefs) {
        ensureLoaded()
        val next = transform(_prefs.value)
        _prefs.value = next
        TasteStorage.save(PREFS_KEY, json.encodeToString(next))
    }

    fun chapterProgressKey(chapterNumber: String?, chapterId: String): String =
        chapterNumber?.trim()?.takeIf(String::isNotBlank)?.let { "n:$it" } ?: "id:$chapterId"

    private fun persist() {
        val profileId = loadedProfileId ?: ProfileRepository.activeProfileId
        val payload = PersistedMangaStore(entries = _entries.value, linkedSources = linkedSources)
        TasteStorage.save(ProfileScopedKey.of(STORE_KEY, profileId), json.encodeToString(payload))
    }
}
