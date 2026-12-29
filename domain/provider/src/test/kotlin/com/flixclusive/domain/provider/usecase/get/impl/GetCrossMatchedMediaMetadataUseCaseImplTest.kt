package com.flixclusive.domain.provider.usecase.get.impl

import android.content.Context
import com.flixclusive.core.database.entity.provider.InstalledProvider
import com.flixclusive.domain.provider.usecase.get.GetInstalledProviderUseCase
import com.flixclusive.domain.provider.usecase.get.GetProviderPluginUseCase
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.provider.ProviderPlugin
import com.flixclusive.provider.capability.CrossMatchProviderApi
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isA
import strikt.assertions.isSameInstanceAs

class GetCrossMatchedMediaMetadataUseCaseImplTest {
    private val context = mockk<Context> {
        every { getString(any(), *anyVararg()) } returns "error"
    }
    private val api = mockk<CrossMatchProviderApi> {
        coEvery { getById(any(), any()) } returns null
    }
    private val plugin = mockk<ProviderPlugin> {
        coEvery { getCrossMatchApi(context) } returns api
    }
    private val getProviderPlugin = mockk<GetProviderPluginUseCase> {
        coEvery { this@mockk.invoke(TARGET_ID) } returns plugin
    }
    private val getInstalledProvider = mockk<GetInstalledProviderUseCase> {
        coEvery { this@mockk.invoke(TARGET_ID) } returns mockk<InstalledProvider> {
            every { isCrossMatchEnabled } returns true
        }
    }

    private val getCrossMatchedMediaMetadata = GetCrossMatchedMediaMetadataUseCaseImpl(
        context = context,
        getProviderPlugin = getProviderPlugin,
        getInstalledProvider = getInstalledProvider,
    )

    private val match = media(title = "Match", providerId = TARGET_ID)

    @Test
    fun `a blank title without an ID match should fail without a fuzzy search`() =
        runTest {
            val media = media(title = " ")
            coEvery { api.getByFuzzy(any()) } returns match

            val result = runCatching { getCrossMatchedMediaMetadata(media, TARGET_ID) }

            expectThat(result.exceptionOrNull()).isA<IllegalStateException>()
            coVerify(exactly = 0) { api.getByFuzzy(any()) }
        }

    @Test
    fun `a blank title with an ID match should return it`() =
        runTest {
            coEvery { api.getById(any(), any()) } returns match

            val result = getCrossMatchedMediaMetadata(media(title = ""), TARGET_ID)

            expectThat(result).isSameInstanceAs(match)
        }

    @Test
    fun `a title should be searched for when there is no ID match`() =
        runTest {
            val media = media(title = "Title")
            coEvery { api.getByFuzzy(media) } returns match

            val result = getCrossMatchedMediaMetadata(media, TARGET_ID)

            expectThat(result).isSameInstanceAs(match)
            coVerify(exactly = 1) { api.getByFuzzy(media) }
        }

    private fun media(title: String, providerId: String = "source") =
        PartialMedia(
            type = MediaType.MOVIE,
            id = "media-id",
            title = title,
            providerId = providerId,
            posterImage = null,
        )

    private companion object {
        const val TARGET_ID = "target"
    }
}
