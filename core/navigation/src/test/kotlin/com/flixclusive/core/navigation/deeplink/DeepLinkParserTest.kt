package com.flixclusive.core.navigation.deeplink

import com.flixclusive.model.media.common.MediaType
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isNull

class DeepLinkParserTest {
    @Test
    fun `media links should parse to media details`() {
        expectLink("flixclusive://media/movie/p/m?title=The%20Title")
            .isEqualTo(DeepLink.Media(MediaType.MOVIE, "p", "m", "The Title"))
        expectLink("flixclusive://media/show/p/m")
            .isEqualTo(DeepLink.Media(MediaType.SHOW, "p", "m", title = null, season = null))
    }

    @Test
    fun `media show links should accept a season including specials`() {
        expectLink("flixclusive://media/show/p/m/2?title=t")
            .isEqualTo(DeepLink.Media(MediaType.SHOW, "p", "m", "t", season = 2))
        expectLink("flixclusive://media/show/p/m/0")
            .isEqualTo(DeepLink.Media(MediaType.SHOW, "p", "m", null, season = 0))
    }

    @Test
    fun `play links should parse with the episode outside the media`() {
        expectLink("flixclusive://play/movie/p/m?title=t")
            .isEqualTo(DeepLink.Play(DeepLink.Media(MediaType.MOVIE, "p", "m", "t"), null, null))
        expectLink("flixclusive://play/show/p/m")
            .isEqualTo(DeepLink.Play(DeepLink.Media(MediaType.SHOW, "p", "m", null), null, null))
        expectLink("flixclusive://play/show/p/m/1/3?title=t")
            .isEqualTo(DeepLink.Play(DeepLink.Media(MediaType.SHOW, "p", "m", "t"), 1, 3))
        expectLink("flixclusive://play/show/p/m/0/0")
            .isEqualTo(DeepLink.Play(DeepLink.Media(MediaType.SHOW, "p", "m", null), 0, 0))
    }

    @Test
    fun `provider and repository links should parse`() {
        val repository = "https%3A%2F%2Fgithub.com%2Fowner%2Frepo"

        expectLink("flixclusive://provider/p/settings").isEqualTo(DeepLink.ProviderSettings("p"))
        expectLink("flixclusive://provider/add/settings").isEqualTo(DeepLink.ProviderSettings("add"))
        expectLink("flixclusive://provider/add?repository=$repository&id=p")
            .isEqualTo(DeepLink.AddProvider("https://github.com/owner/repo", "p"))
        expectLink("flixclusive://repository/add?url=$repository")
            .isEqualTo(DeepLink.AddRepository("https://github.com/owner/repo"))
    }

    @Test
    fun `section links should parse`() {
        expectLink("flixclusive://home").isEqualTo(DeepLink.Section(SectionTarget.HOME))
        expectLink("flixclusive://library").isEqualTo(DeepLink.Section(SectionTarget.LIBRARY))
        expectLink("flixclusive://downloads").isEqualTo(DeepLink.Section(SectionTarget.DOWNLOADS))
        expectLink("flixclusive://settings").isEqualTo(DeepLink.Section(SectionTarget.SETTINGS))
    }

    @Test
    fun `search links should parse with an optional query`() {
        expectLink("flixclusive://search?q=a%20b").isEqualTo(DeepLink.Search("a b"))
        expectLink("flixclusive://search?q=a+b").isEqualTo(DeepLink.Search("a+b"))
        expectLink("flixclusive://search?q=%20").isEqualTo(DeepLink.Search(null))
        expectLink("flixclusive://search?q=").isEqualTo(DeepLink.Search(null))
        expectLink("flixclusive://search").isEqualTo(DeepLink.Search(null))
    }

    @Test
    fun `segments should be split before being decoded and keep a literal plus`() {
        expectLink("flixclusive://media/movie/my%2Fprovider/a%20b%2Bc%25")
            .isEqualTo(DeepLink.Media(MediaType.MOVIE, "my/provider", "a b+c%", null))
        expectLink("flixclusive://media/movie/a+b/m")
            .isEqualTo(DeepLink.Media(MediaType.MOVIE, "a+b", "m", null))
    }

    @Test
    fun `scheme, host and media type should ignore case while ids keep it`() {
        expectLink("FlixClusive://MEDIA/Movie/Pro/MiD")
            .isEqualTo(DeepLink.Media(MediaType.MOVIE, "Pro", "MiD", null))
    }

    @Test
    fun `a trailing slash should be accepted`() {
        expectLink("flixclusive://home/").isEqualTo(DeepLink.Section(SectionTarget.HOME))
        expectLink("flixclusive://provider/p/settings/").isEqualTo(DeepLink.ProviderSettings("p"))
    }

    @Test
    fun `unknown parameters should be ignored and the first repeated one should win`() {
        expectLink("flixclusive://search?utm=1&q=first&q=second").isEqualTo(DeepLink.Search("first"))
        expectLink("flixclusive://media/movie/p/m?title=&title=second")
            .isEqualTo(DeepLink.Media(MediaType.MOVIE, "p", "m", null))
    }

    @Test
    fun `invalid links should be rejected`() {
        listOf(
            "",
            "not a link",
            "flixclusive:home",
            "flixclusive://",
            "https://media/movie/p/m",
            "flixclusive://unknown",
            "flixclusive://user@home",
            "flixclusive://home:80",
            "flixclusive://home/extra",
            "flixclusive://home//",
            "flixclusive://search/extra",
            "flixclusive://media/movie/p/m/1",
            "flixclusive://media/show/p/m/one",
            "flixclusive://media/show/p/m/-1",
            "flixclusive://media/show/p/m/+1",
            "flixclusive://media/show/p/m/2147483648",
            "flixclusive://media/show/p/m/1/2",
            "flixclusive://media/music/p/m",
            "flixclusive://media/movie/p",
            "flixclusive://media/movie//m",
            "flixclusive://media/movie/p/%20",
            "flixclusive://media/movie/%zz/1",
            "flixclusive://media/movie/p/m//",
            "flixclusive://play/movie/p/m/1",
            "flixclusive://play/movie/p/m/1/2",
            "flixclusive://play/show/p/m/1",
            "flixclusive://play/show/p/m/1/two",
            "flixclusive://play/show/p/m/1/-2",
            "flixclusive://play/show/p/m/1/2147483648",
            "flixclusive://play/show/p/m/1/2/3",
            "flixclusive://play/music/p/m",
            "flixclusive://provider/p",
            "flixclusive://provider/p/other",
            "flixclusive://provider/%20/settings",
            "flixclusive://provider/add",
            "flixclusive://provider/add?repository=r",
            "flixclusive://provider/add?id=p",
            "flixclusive://provider/add?repository=%20&id=p",
            "flixclusive://provider/add?repository=r&id=",
            "flixclusive://repository/add",
            "flixclusive://repository/add?url=",
            "flixclusive://repository/remove?url=r",
        ).forEach {
            expectThat(parseDeepLink(it)).describedAs(it).isNull()
        }
    }

    @Test
    fun `links longer than 4096 characters should be rejected`() {
        val prefix = "flixclusive://search?q="
        val longest = prefix + "a".repeat(4096 - prefix.length)

        expectLink(longest).isEqualTo(DeepLink.Search("a".repeat(4096 - prefix.length)))
        expectThat(parseDeepLink(longest + "a")).isNull()
    }

    private fun expectLink(uri: String) = expectThat(parseDeepLink(uri)).describedAs(uri)
}
