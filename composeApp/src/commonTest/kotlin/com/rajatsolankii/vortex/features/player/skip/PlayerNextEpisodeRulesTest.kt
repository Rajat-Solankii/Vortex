package com.rajatsolankii.vortex.features.player.skip

import com.rajatsolankii.vortex.features.details.MetaVideo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlayerNextEpisodeRulesTest {

    @Test
    fun resolvePreviousEpisodeReturnsOnlyAiredPreviousAcrossSeasons() {
        val episodes = listOf(
            MetaVideo(id = "s1e1", title = "Ep 1", season = 1, episode = 1, released = "2020-01-01"),
            MetaVideo(id = "s1e2", title = "Ep 2", season = 1, episode = 2, released = "2020-01-08"),
            MetaVideo(id = "s2e1", title = "Ep 3", season = 2, episode = 1, released = "2020-02-01"),
            MetaVideo(id = "s2e2", title = "Ep 4", season = 2, episode = 2, released = "2099-01-01"),
            MetaVideo(id = "s2e3", title = "Ep 5", season = 2, episode = 3, released = "2099-01-08"),
        )

        assertNull(PlayerNextEpisodeRules.resolvePreviousEpisode(episodes, 1, 1))
        assertEquals("s1e1", PlayerNextEpisodeRules.resolvePreviousEpisode(episodes, 1, 2)?.id)
        assertEquals("s1e2", PlayerNextEpisodeRules.resolvePreviousEpisode(episodes, 2, 1)?.id)
        assertEquals("s2e1", PlayerNextEpisodeRules.resolvePreviousEpisode(episodes, 2, 3)?.id)
        assertNull(PlayerNextEpisodeRules.resolvePreviousEpisode(episodes, null, null))
    }
}
