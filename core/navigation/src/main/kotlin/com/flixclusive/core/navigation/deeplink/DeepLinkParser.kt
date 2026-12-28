package com.flixclusive.core.navigation.deeplink

import com.flixclusive.model.media.common.MediaType
import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder

private const val SCHEME = "flixclusive"
private const val MAX_LINK_LENGTH = 4096

fun parseDeepLink(uri: String): DeepLink? {
    if (uri.length > MAX_LINK_LENGTH) return null

    val parsed = try {
        URI(uri)
    } catch (_: URISyntaxException) {
        return null
    }

    if (!SCHEME.equals(parsed.scheme, ignoreCase = true)) return null

    val host = parsed.rawAuthority?.lowercase() ?: return null
    val segments = parsed.pathSegments() ?: return null
    val parameters = parsed.queryParameters()

    return when (host) {
        "media" -> parseMedia(segments, parameters)
        "play" -> parsePlay(segments, parameters)
        "provider" -> parseProvider(segments, parameters)
        "repository" -> parseRepository(segments, parameters)
        "search" -> DeepLink.Search(parameters.valueOf("q")).takeIf { segments.isEmpty() }
        else -> parseSection(host, segments)
    }
}

private fun parseMedia(segments: List<String>, parameters: Map<String, String>): DeepLink.Media? {
    if (segments.size !in 3..4) return null

    val (keyword, providerId, mediaId) = segments
    val type = parseMediaType(keyword) ?: return null
    val season = segments.getOrNull(3)?.let {
        if (type != MediaType.SHOW) return null
        parseNumber(it) ?: return null
    }

    return DeepLink.Media(type, providerId, mediaId, parameters.valueOf("title"), season)
}

private fun parsePlay(segments: List<String>, parameters: Map<String, String>): DeepLink.Play? {
    if (segments.size != 3 && segments.size != 5) return null

    val (keyword, providerId, mediaId) = segments
    val type = parseMediaType(keyword) ?: return null
    val media = DeepLink.Media(type, providerId, mediaId, parameters.valueOf("title"))

    if (segments.size == 3) return DeepLink.Play(media, season = null, episode = null)
    if (type != MediaType.SHOW) return null

    val season = parseNumber(segments[3]) ?: return null
    val episode = parseNumber(segments[4]) ?: return null

    return DeepLink.Play(media, season, episode)
}

private fun parseProvider(segments: List<String>, parameters: Map<String, String>): DeepLink? {
    if (segments.size == 2 && segments[1] == "settings") return DeepLink.ProviderSettings(segments[0])
    if (segments != listOf("add")) return null

    val repositoryUrl = parameters.valueOf("repository") ?: return null
    val providerId = parameters.valueOf("id") ?: return null

    return DeepLink.AddProvider(repositoryUrl, providerId)
}

private fun parseRepository(segments: List<String>, parameters: Map<String, String>): DeepLink.AddRepository? {
    if (segments != listOf("add")) return null

    return parameters.valueOf("url")?.let(DeepLink::AddRepository)
}

private fun parseSection(host: String, segments: List<String>): DeepLink.Section? {
    if (segments.isNotEmpty()) return null

    return SectionTarget.entries
        .find { it.name.lowercase() == host }
        ?.let(DeepLink::Section)
}

private fun parseMediaType(keyword: String): MediaType? =
    when (keyword.lowercase()) {
        "movie" -> MediaType.MOVIE
        "show" -> MediaType.SHOW
        else -> null
    }

private fun parseNumber(value: String): Int? = value.takeIf { it.all { char -> char in '0'..'9' } }?.toIntOrNull()

private fun URI.pathSegments(): List<String>? {
    val raw = rawPath.orEmpty().split("/").drop(1)
    val segments = (if (raw.lastOrNull()?.isEmpty() == true) raw.dropLast(1) else raw).map(::decode)

    return segments.takeIf { it.none(String::isBlank) }
}

private fun URI.queryParameters(): Map<String, String> =
    rawQuery
        ?.split("&")
        ?.map { decode(it.substringBefore("=")) to decode(it.substringAfter("=", "")) }
        ?.asReversed()
        ?.toMap()
        .orEmpty()

private fun Map<String, String>.valueOf(name: String): String? = get(name)?.takeIf { it.isNotBlank() }

private fun decode(value: String): String = URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
