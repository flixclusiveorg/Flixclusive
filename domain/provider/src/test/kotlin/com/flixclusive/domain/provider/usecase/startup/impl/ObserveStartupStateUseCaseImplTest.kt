package com.flixclusive.domain.provider.usecase.startup.impl

import app.cash.turbine.test
import com.flixclusive.core.datastore.DataStoreManager
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.datastore.model.system.SystemPreferences
import com.flixclusive.data.database.repository.UserAuthRepository
import com.flixclusive.domain.provider.usecase.manage.InitializeProvidersUseCase
import com.flixclusive.domain.provider.usecase.startup.StartupState
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo

class ObserveStartupStateUseCaseImplTest {
    private val isSessionResolved = MutableStateFlow(true)
    private val isSessionRejected = MutableStateFlow(false)
    private val currentUserId = MutableStateFlow<String?>(USER_ID)
    private val initializedUserId = MutableStateFlow<String?>(null)
    private val observeStartupState = ObserveStartupStateUseCaseImpl(
        userAuthRepository = mockk<UserAuthRepository> {
            every { this@mockk.isSessionResolved } returns this@ObserveStartupStateUseCaseImplTest.isSessionResolved
            every { this@mockk.isSessionRejected } returns this@ObserveStartupStateUseCaseImplTest.isSessionRejected
        },
        dataStoreManager = mockk<DataStoreManager> {
            every { getSystemPrefs() } returns flowOf(SystemPreferences(isFirstTimeUserLaunch = false))
        },
        userSessionDataStore = mockk<UserSessionDataStore> {
            every { this@mockk.currentUserId } returns this@ObserveStartupStateUseCaseImplTest.currentUserId
        },
        initializeProviders = mockk<InitializeProvidersUseCase> {
            every { this@mockk.initializedUserId } returns this@ObserveStartupStateUseCaseImplTest.initializedUserId
        },
    )

    @Test
    fun `a rejected user should need a profile until the rejection clears`() =
        runTest {
            isSessionRejected.value = true

            observeStartupState().test {
                expectThat(awaitItem()).isEqualTo(StartupState.NeedsProfile)

                isSessionRejected.value = false
                expectThat(awaitItem()).isEqualTo(StartupState.LoadingProviders(USER_ID))

                initializedUserId.value = USER_ID
                expectThat(awaitItem()).isEqualTo(StartupState.Ready(USER_ID))
            }
        }

    @Test
    fun `a session resolved as rejected should never accept the stored user`() =
        runTest {
            isSessionResolved.value = false
            initializedUserId.value = USER_ID

            observeStartupState().test {
                expectThat(awaitItem()).isEqualTo(StartupState.RestoringSession)

                isSessionRejected.value = true
                isSessionResolved.value = true

                expectThat(awaitItem()).isEqualTo(StartupState.NeedsProfile)
                expectNoEvents()
            }
        }

    @Test
    fun `a user with nothing initialized should be loading providers`() =
        runTest {
            observeStartupState().test {
                expectThat(awaitItem()).isEqualTo(StartupState.LoadingProviders(USER_ID))
            }
        }

    @Test
    fun `no user with something initialized should need a profile`() =
        runTest {
            currentUserId.value = null
            initializedUserId.value = USER_ID

            observeStartupState().test {
                expectThat(awaitItem()).isEqualTo(StartupState.NeedsProfile)
            }
        }

    private companion object {
        const val USER_ID = "a"
    }
}
