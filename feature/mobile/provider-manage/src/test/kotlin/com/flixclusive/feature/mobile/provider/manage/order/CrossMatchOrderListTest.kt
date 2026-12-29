package com.flixclusive.feature.mobile.provider.manage.order

import com.flixclusive.model.provider.Language
import com.flixclusive.model.provider.ProviderMetadata
import com.flixclusive.model.provider.ProviderStatus
import com.flixclusive.model.provider.ProviderType
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo

class CrossMatchOrderListTest {
    @Test
    fun `a late save should not undo the order on screen`() {
        val displayed = listOf(provider("c"), provider("a"), provider("b"))
        val saved = listOf(provider("a"), provider("c"), provider("b"))

        expectThat(displayed.updatedWith(saved).map { it.id }).isEqualTo(listOf("c", "a", "b"))
    }

    @Test
    fun `provider details should refresh without changing the order`() {
        val displayed = listOf(provider("b"), provider("a"))
        val updated = listOf(provider("a", name = "New name"), provider("b"))

        expectThat(displayed.updatedWith(updated).map { it.name }).isEqualTo(listOf("b", "New name"))
    }

    @Test
    fun `an added or removed provider should use the incoming list`() {
        val displayed = listOf(provider("b"), provider("a"))
        val added = listOf(provider("a"), provider("b"), provider("c"))
        val removed = listOf(provider("a"))

        expectThat(displayed.updatedWith(added)).isEqualTo(added)
        expectThat(displayed.updatedWith(removed)).isEqualTo(removed)
    }

    private fun provider(id: String, name: String = id) = ProviderMetadata(
        id = id,
        name = name,
        repositoryUrl = "",
        buildUrl = "",
        versionName = "1.0.0",
        versionCode = 1,
        language = Language.Multiple,
        providerType = ProviderType.All,
        status = ProviderStatus.Working,
    )
}
