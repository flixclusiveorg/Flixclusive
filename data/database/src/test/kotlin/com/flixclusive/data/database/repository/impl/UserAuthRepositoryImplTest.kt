package com.flixclusive.data.database.repository.impl

import com.flixclusive.core.database.entity.user.User
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.testing.database.DatabaseTestDefaults
import com.flixclusive.core.testing.dispatcher.DispatcherTestDefaults
import com.flixclusive.core.util.log.LogRule
import com.flixclusive.data.database.repository.UserRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isFalse
import strikt.assertions.isTrue

class UserAuthRepositoryImplTest {
    @get:Rule
    val logRule = LogRule()

    private val testDispatcher = StandardTestDispatcher()
    private val first = DatabaseTestDefaults.getUser(id = "a")
    private val second = DatabaseTestDefaults.getUser(id = "b")
    private val userRepository = mockk<UserRepository>()
    private val userSessionDataStore = mockk<UserSessionDataStore>(relaxUnitFun = true)
    private val userAuthRepository = UserAuthRepositoryImpl(
        userRepository = userRepository,
        userSessionDataStore = userSessionDataStore,
        appDispatchers = DispatcherTestDefaults.createTestAppDispatchers(testDispatcher),
    )

    @Test
    fun `a valid old session should be kept`() =
        runTest(testDispatcher) {
            givenUsers(first, second)
            givenSession(userId = second.id, timeout = Long.MAX_VALUE)

            expectThat(userAuthRepository.isSessionResolved.value).isFalse()
            userAuthRepository.resolveSession()

            expectThat(userAuthRepository.isSessionResolved.value).isTrue()
            coVerify(exactly = 1) { userSessionDataStore.saveCurrentUserId(second.id, second.legacyId) }
            coVerify(exactly = 0) { userSessionDataStore.clearCurrentUser() }
        }

    @Test
    fun `an expired session with one user should sign that user in`() =
        runTest(testDispatcher) {
            givenUsers(first)
            givenSession(userId = first.id, timeout = 0L)

            userAuthRepository.resolveSession()

            coVerify(exactly = 1) { userSessionDataStore.saveCurrentUserId(first.id, first.legacyId) }
            coVerify(exactly = 0) { userSessionDataStore.clearCurrentUser() }
        }

    @Test
    fun `an expired session with two users should sign out`() =
        runTest(testDispatcher) {
            givenUsers(first, second)
            givenSession(userId = first.id, timeout = 0L)

            userAuthRepository.resolveSession()

            coVerify(exactly = 1) { userSessionDataStore.clearCurrentUser() }
            coVerify(exactly = 0) { userSessionDataStore.saveCurrentUserId(any(), any()) }
        }

    @Test
    fun `a database failure should sign out and resolve the session`() =
        runTest(testDispatcher) {
            every { userRepository.observeUsers() } returns flow { throw IllegalStateException() }

            expectThat(userAuthRepository.isSessionResolved.value).isFalse()
            userAuthRepository.resolveSession()

            expectThat(userAuthRepository.isSessionResolved.value).isTrue()
            coVerify(exactly = 1) { userSessionDataStore.clearCurrentUser() }
        }

    @Test
    fun `the session should be resolved even when signing out also fails`() =
        runTest(testDispatcher) {
            every { userRepository.observeUsers() } returns flow { throw IllegalStateException() }
            coEvery { userSessionDataStore.clearCurrentUser() } throws IllegalStateException()

            userAuthRepository.resolveSession()

            expectThat(userAuthRepository.isSessionResolved.value).isTrue()
        }

    @Test
    fun `an expired session that cannot be signed out should be rejected until a sign in succeeds`() =
        runTest(testDispatcher) {
            givenUsers(first, second)
            givenSession(userId = first.id, timeout = 0L)
            coEvery { userSessionDataStore.clearCurrentUser() } throws IllegalStateException()

            expectThat(userAuthRepository.isSessionRejected.value).isFalse()
            userAuthRepository.resolveSession()

            expectThat(userAuthRepository.isSessionResolved.value).isTrue()
            expectThat(userAuthRepository.isSessionRejected.value).isTrue()

            coEvery {
                userSessionDataStore.saveCurrentUserId(second.id, second.legacyId)
            } throws IllegalStateException()
            runCatching { userAuthRepository.signIn(second) }

            expectThat(userAuthRepository.isSessionRejected.value).isTrue()

            coEvery { userSessionDataStore.saveCurrentUserId(second.id, second.legacyId) } returns Unit
            userAuthRepository.signIn(second)

            expectThat(userAuthRepository.isSessionRejected.value).isFalse()
        }

    private fun givenUsers(vararg users: User) {
        every { userRepository.observeUsers() } returns flowOf(users.toList())
        users.forEach { coEvery { userRepository.getUser(it.id) } returns it }
    }

    private fun givenSession(userId: String?, timeout: Long) {
        every { userSessionDataStore.currentUserId } returns flowOf(userId)
        every { userSessionDataStore.sessionTimeout } returns flowOf(timeout)
    }
}
