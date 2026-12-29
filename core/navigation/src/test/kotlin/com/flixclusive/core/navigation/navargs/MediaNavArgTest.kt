package com.flixclusive.core.navigation.navargs

import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.Movie
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.Cast
import com.flixclusive.model.media.common.Genre
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.media.common.tv.Season
import org.junit.Test
import strikt.api.Assertion
import strikt.api.expectThat
import strikt.assertions.isA
import strikt.assertions.isEqualTo
import strikt.assertions.isGreaterThan
import strikt.assertions.isLessThan
import strikt.assertions.isSameInstanceAs
import java.io.ByteArrayOutputStream
import java.io.ObjectOutputStream
import java.io.Serializable

class MediaNavArgTest {
    private val episode = Episode(id = "s1e1", number = 1, season = 1, isReleased = true, overview = OVERVIEW)

    private val show = Show(
        id = "show-1",
        title = "Big Show",
        providerId = "provider-1",
        posterImage = "poster",
        externalIds = mapOf(MediaIdSource.TMDB to "1", MediaIdSource.IMDB to "tt1"),
        customProperties = mapOf("addon" to "cinemeta", "empty" to null),
        genres = listOf(Genre("Drama")),
        casts = List(50) { Cast(name = "Cast $it", biography = OVERVIEW) },
        backdropImage = "backdrop",
        logoImage = "logo",
        homePage = "home",
        language = "en",
        releaseDate = 1_000L,
        rating = 8.5,
        adult = true,
        overview = OVERVIEW,
        certification = "TV-MA",
        seasons = List(10) { season ->
            Season.Full(
                id = "s$season",
                number = season,
                isReleased = true,
                episodes = List(100) {
                    Episode(
                        id = "s${season}e$it",
                        number = it,
                        season = season,
                        isReleased = true,
                        overview = "$season-$it $OVERVIEW",
                    )
                },
            )
        },
        totalEpisodes = 1_000,
        totalSeasons = 10,
    )

    private val movie = Movie(
        id = "movie-1",
        title = "Movie",
        providerId = "provider-1",
        posterImage = null,
        externalIds = mapOf(MediaIdSource.TMDB to "2"),
        customProperties = mapOf("key" to "value"),
        recommendations = listOf(show),
    )

    @Test
    fun `navigation arguments of a big show should stay small`() {
        val request = PlaybackRequest.FromProvider(media = show, episode = episode)

        expectThat(request.serializedSize()).isGreaterThan(LIMIT_BYTES)
        expectThat(show.serializedSize()).isGreaterThan(LIMIT_BYTES)

        expectThat(request.toNavArg().serializedSize()).isLessThan(LIMIT_BYTES)
        expectThat(show.toNavArg().serializedSize()).isLessThan(LIMIT_BYTES)
    }

    @Test
    fun `a show should keep every field a partial can hold`() {
        expectThat(show.toNavArg()).isA<PartialMedia>().and { hasFieldsOf(show, MediaType.SHOW) }
    }

    @Test
    fun `a movie should keep every field a partial can hold`() {
        expectThat(movie.toNavArg()).isA<PartialMedia>().and { hasFieldsOf(movie, MediaType.MOVIE) }
    }

    @Test
    fun `a partial should be passed as it is`() {
        val partial = PartialMedia(
            type = MediaType.SHOW,
            id = "show-1",
            title = "Big Show",
            providerId = "provider-1",
            posterImage = null,
        )

        expectThat(partial.toNavArg()).isSameInstanceAs(partial)
    }

    @Test
    fun `a provider request should keep its episode and preferred stream`() {
        val request = PlaybackRequest.FromProvider(
            media = show,
            episode = episode,
            preferredStreamUrl = "url",
            headers = mapOf("a" to "b"),
        )

        expectThat(request.toNavArg()).isA<PlaybackRequest.FromProvider>().and {
            get { media }.isA<PartialMedia>().get { id }.isEqualTo(show.id)
            get { this.episode }.isEqualTo(episode)
            get { preferredStreamUrl }.isEqualTo("url")
            get { headers }.isEqualTo(mapOf("a" to "b"))
        }
    }

    @Test
    fun `a download request should be passed as it is`() {
        val request = PlaybackRequest.FromDownload(downloadItemId = "download-1")

        expectThat(request.toNavArg()).isSameInstanceAs(request)
    }

    private fun Assertion.Builder<PartialMedia>.hasFieldsOf(media: MediaMetadata, type: MediaType) {
        get { this.type }.isEqualTo(type)
        get { id }.isEqualTo(media.id)
        get { title }.isEqualTo(media.title)
        get { providerId }.isEqualTo(media.providerId)
        get { posterImage }.isEqualTo(media.posterImage)
        get { adult }.isEqualTo(media.adult)
        get { externalIds }.isEqualTo(media.externalIds)
        get { customProperties }.isEqualTo(media.customProperties)
        get { genres }.isEqualTo(media.genres)
        get { homePage }.isEqualTo(media.homePage)
        get { backdropImage }.isEqualTo(media.backdropImage)
        get { logoImage }.isEqualTo(media.logoImage)
        get { releaseDate }.isEqualTo(media.releaseDate)
        get { rating }.isEqualTo(media.rating)
        get { language }.isEqualTo(media.language)
        get { overview }.isEqualTo(media.overview)
        get { certification }.isEqualTo(media.certification)
    }

    private fun Serializable.serializedSize(): Int {
        val bytes = ByteArrayOutputStream()
        ObjectOutputStream(bytes).use { it.writeObject(this) }
        return bytes.size()
    }

    private companion object {
        const val LIMIT_BYTES = 20 * 1024
        val OVERVIEW = "An episode overview of a usual length. ".repeat(8)
    }
}
