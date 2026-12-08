package com.rajatsolankii.vortex.features.watchprogress

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.rajatsolankii.vortex.features.tracking.WatchProgressSource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ContinueWatchingEnrichmentStorageTest {
    private lateinit var preferences: RecordingPreferences

    @BeforeTest
    fun initialize() {
        val context = RuntimeEnvironment.getApplication()
        val stored = context.getSharedPreferences("nuvio_cw_enrichment", Context.MODE_PRIVATE)
        stored.edit().clear().commit()
        preferences = RecordingPreferences(stored)
        ContinueWatchingEnrichmentStorage.initialize(object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = preferences
        })
        ContinueWatchingEnrichmentCache.clearLocalState()
    }

    @AfterTest
    fun clearState() {
        ContinueWatchingEnrichmentCache.clearLocalState()
    }

    @Test
    fun equalSnapshotsSkipWritesAndForceStillPersists() {
        val nextUp = item("cached")
        assertTrue(save(nextUp))
        val editCount = preferences.editCount

        assertTrue(save(nextUp.copy()))

        assertEquals(editCount, preferences.editCount)
        assertTrue(save(nextUp, force = true))
        assertTrue(preferences.editCount > editCount)
    }

    private fun save(
        nextUp: CachedNextUpItem,
        profileId: Int = 1,
        source: WatchProgressSource = WatchProgressSource.NUVIO_SYNC,
        generation: Int = ContinueWatchingEnrichmentCache.generation.value,
        force: Boolean = false,
    ): Boolean = ContinueWatchingEnrichmentCache.saveSnapshots(
        profileId = profileId,
        source = source,
        generation = generation,
        nextUp = listOf(nextUp),
        inProgress = emptyList(),
        force = force,
    )

    private fun item(name: String) = CachedNextUpItem(
        contentId = "show",
        contentType = "series",
        name = name,
        videoId = "show:1:2",
        lastWatched = 1L,
        sortTimestamp = 2L,
    )

    private class RecordingPreferences(
        private val delegate: SharedPreferences,
    ) : SharedPreferences by delegate {
        var readCount = 0
        var editCount = 0

        override fun getString(key: String, defValue: String?): String? {
            readCount += 1
            return delegate.getString(key, defValue)
        }

        override fun edit(): SharedPreferences.Editor {
            editCount += 1
            return delegate.edit()
        }
    }
}
