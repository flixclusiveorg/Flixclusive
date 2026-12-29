package com.flixclusive.data.provider

import com.flixclusive.model.media.Movie
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaType
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isNull
import strikt.assertions.isSameInstanceAs
import kotlin.time.Duration.Companion.minutes

class MediaMetadataHolderTest {
    private var now = 0L
    private val holder = MediaMetadataHolder(currentTimeMs = { now })

    @Test
    fun `a held show should be found by its partial`() {
        val show = show("1")
        holder.put(OWNER, show)

        expectThat(holder.get(OWNER, partial("1"))).isSameInstanceAs(show)
    }

    @Test
    fun `another profile, provider or media type should not see a held show`() {
        holder.put(OWNER, show("1"))
        expectThat(holder.get(OWNER, partial("1"))).isSameInstanceAs(holder.get(OWNER, show("1"))!!)

        expectThat(holder.get("owner-2", partial("1"))).isNull()
        expectThat(holder.get(OWNER, partial("1", providerId = "provider-2"))).isNull()
        expectThat(holder.get(OWNER, partial("1", type = MediaType.MOVIE))).isNull()
    }

    @Test
    fun `a movie and a show with the same id should both be held`() {
        val movie = Movie(id = "1", title = "Movie", providerId = PROVIDER, posterImage = null)
        val show = show("1")
        holder.put(OWNER, movie)
        holder.put(OWNER, show)

        expectThat(holder.get(OWNER, partial("1", type = MediaType.MOVIE))).isSameInstanceAs(movie)
        expectThat(holder.get(OWNER, partial("1"))).isSameInstanceAs(show)
    }

    @Test
    fun `a partial should not replace a held show`() {
        val show = show("1")
        holder.put(OWNER, show)
        holder.put(OWNER, partial("1"))

        expectThat(holder.get(OWNER, partial("1"))).isSameInstanceAs(show)
    }

    @Test
    fun `the least recently used entry should be dropped when full`() {
        val shows = List(MediaMetadataHolder.MAX_ENTRIES + 1) { show("$it") }
        shows.dropLast(1).forEach { holder.put(OWNER, it) }
        holder.get(OWNER, partial("0"))
        holder.put(OWNER, shows.last())

        expectThat(holder.get(OWNER, partial("0"))).isSameInstanceAs(shows.first())
        expectThat(holder.get(OWNER, partial("1"))).isNull()
        expectThat(holder.get(OWNER, partial(shows.last().id))).isSameInstanceAs(shows.last())
    }

    @Test
    fun `an old entry should only be returned when its age is accepted`() {
        val show = show("1")
        holder.put(OWNER, show)

        now = 30.minutes.inWholeMilliseconds
        expectThat(holder.get(OWNER, partial("1"), maxAge = 30.minutes)).isSameInstanceAs(show)

        now += 1
        expectThat(holder.get(OWNER, partial("1"), maxAge = 30.minutes)).isNull()
        expectThat(holder.get(OWNER, partial("1"))).isSameInstanceAs(show)
    }

    @Test
    fun `an entry from the future should count as old`() {
        now = 1.minutes.inWholeMilliseconds
        val show = show("1")
        holder.put(OWNER, show)

        now = 0
        expectThat(holder.get(OWNER, partial("1"), maxAge = 30.minutes)).isNull()
        expectThat(holder.get(OWNER, partial("1"))).isSameInstanceAs(show)
    }

    @Test
    fun `removing a provider should keep the entries of others`() {
        val other = show("1", providerId = "provider-2")
        holder.put(OWNER, show("1"))
        holder.put(OWNER, other)

        holder.removeProvider(PROVIDER)

        expectThat(holder.get(OWNER, partial("1"))).isNull()
        expectThat(holder.get(OWNER, partial("1", providerId = "provider-2"))).isSameInstanceAs(other)
    }

    @Test
    fun `clearing should drop everything`() {
        val show = show("1")
        holder.put(OWNER, show)
        expectThat(holder.get(OWNER, partial("1"))).isSameInstanceAs(show)

        holder.clear()

        expectThat(holder.get(OWNER, partial("1"))).isNull()
    }

    private fun show(id: String, providerId: String = PROVIDER) = Show(
        id = id,
        title = "Show $id",
        providerId = providerId,
        posterImage = null,
        seasons = emptyList(),
        totalEpisodes = 0,
        totalSeasons = 0,
    )

    private fun partial(
        id: String,
        providerId: String = PROVIDER,
        type: MediaType = MediaType.SHOW,
    ) = PartialMedia(type = type, id = id, title = "", providerId = providerId, posterImage = null)

    private companion object {
        const val OWNER = "owner-1"
        const val PROVIDER = "provider-1"
    }
}
