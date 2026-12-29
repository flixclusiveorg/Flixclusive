package com.flixclusive.core.datastore.migration

import androidx.datastore.preferences.core.preferencesOf
import com.flixclusive.core.datastore.model.user.ProviderPreferences
import com.flixclusive.core.datastore.model.user.UserPreferences
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isFalse
import strikt.assertions.isTrue

class MigrationV220Test {
    private val migration = MigrationV220(
        legacyUserId = 1,
        userId = "user-1",
        context = mockk(),
        providerDao = mockk(),
        repositoryDao = mockk(),
    )

    @Test
    fun `preferences with newer fields should be readable and skipped`() =
        runTest {
            val saved = ProviderPreferences(crossMatchOrder = listOf("a"), linksTimeoutSeconds = 30)

            expectThat(migration.shouldMigrate(preferencesOf(json(Json.encodeToString(saved))))).isFalse()
        }

    @Test
    fun `old preferences with repositories should still migrate`() =
        runTest {
            val repository =
                """{"owner":"o","name":"n","url":"https://github.com/o/n","rawLinkFormat":"https://raw/%s"}"""

            expectThat(migration.shouldMigrate(preferencesOf(json("""{"repositories":[$repository]}""")))).isTrue()
        }

    private fun json(value: String) = UserPreferences.PROVIDER_PREFS_KEY to value
}
