package com.flixclusive.feature.mobile.player.util.extensions

import com.flixclusive.core.database.entity.watched.EpisodeProgress
import com.flixclusive.core.database.entity.watched.EpisodeProgressWithMetadata
import com.flixclusive.core.database.entity.watched.MovieProgress
import com.flixclusive.core.database.entity.watched.MovieProgressWithMetadata
import com.flixclusive.core.database.entity.watched.WatchStatus
import com.flixclusive.data.database.repository.WatchProgressRepository
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Episode
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isNull

class WatchProgressTest {
    private val repository = mockk<WatchProgressRepository>()
    private val show = media(id = "show-1", type = MediaType.SHOW)
    private val movie = media(id = "movie-1", type = MediaType.MOVIE)
    private val earlier = episodeProgress(id = 1, episode = 1)
    private val furthest = episodeProgress(id = 2, episode = 4)

    init {
        coEvery { repository.get("show-1", OWNER_ID, MediaType.SHOW) } returns
            EpisodeProgressWithMetadata(watchData = furthest, media = mockk(), externalIds = emptyList())
        coEvery { repository.getEpisodeProgress("show-1", any(), any(), OWNER_ID) } returns null
        coEvery { repository.getEpisodeProgress("show-1", 1, 1, OWNER_ID) } returns earlier
        coEvery { repository.getEpisodeProgress("show-1", 1, 4, OWNER_ID) } returns furthest
    }

    @Test
    fun `an earlier episode should use its own saved progress`() =
        runTest {
            expectThat(repository.getSavedProgress(show, episode(1), OWNER_ID)).isEqualTo(earlier)
        }

    @Test
    fun `the furthest episode should use its own saved progress`() =
        runTest {
            expectThat(repository.getSavedProgress(show, episode(4), OWNER_ID)).isEqualTo(furthest)
        }

    @Test
    fun `an episode that was never watched should have no saved progress`() =
        runTest {
            expectThat(repository.getSavedProgress(show, episode(2), OWNER_ID)).isNull()
        }

    @Test
    fun `a movie should use its saved progress`() =
        runTest {
            val progress = MovieProgress(
                id = 3,
                mediaId = "movie-1",
                ownerId = OWNER_ID,
                progress = 90_000L,
                status = WatchStatus.WATCHING,
            )
            coEvery { repository.get("movie-1", OWNER_ID, MediaType.MOVIE) } returns
                MovieProgressWithMetadata(watchData = progress, media = mockk(), externalIds = emptyList())

            expectThat(repository.getSavedProgress(movie, null, OWNER_ID)).isEqualTo(progress)
        }

    private fun media(id: String, type: MediaType) =
        PartialMedia(
            type = type,
            id = id,
            title = "Title",
            providerId = "provider-1",
            posterImage = null,
        )

    private fun episode(number: Int) = Episode(id = "e$number", number = number, season = 1, isReleased = true)

    private fun episodeProgress(id: Long, episode: Int) =
        EpisodeProgress(
            id = id,
            mediaId = "show-1",
            ownerId = OWNER_ID,
            progress = 152_000L,
            status = WatchStatus.WATCHING,
            seasonNumber = 1,
            episodeNumber = episode,
        )

    private companion object {
        const val OWNER_ID = "owner-1"
    }
}
