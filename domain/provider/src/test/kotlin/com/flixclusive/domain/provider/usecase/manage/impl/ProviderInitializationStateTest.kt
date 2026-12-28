package com.flixclusive.domain.provider.usecase.manage.impl

import com.flixclusive.core.common.provider.ProviderFile
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.testing.database.DatabaseTestDefaults
import com.flixclusive.core.testing.dispatcher.DispatcherTestDefaults
import com.flixclusive.core.util.log.LogRule
import com.flixclusive.data.provider.repository.ProviderRepository
import com.flixclusive.data.provider.repository.ProviderResponseWrapper
import com.flixclusive.domain.provider.usecase.manage.LoadProviderUseCase
import com.flixclusive.domain.provider.usecase.manage.ProviderResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import strikt.api.expectThat
import strikt.assertions.isA
import strikt.assertions.isEqualTo
import strikt.assertions.isFalse
import strikt.assertions.isNull
import strikt.assertions.isTrue

class ProviderInitializationStateTest {
    @get:Rule
    val logRule = LogRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val loadGate = CompletableDeferred<ProviderResult>()
    private val installed = DatabaseTestDefaults.getInstalledProvider(id = "a", ownerId = OWNER_ID)
    private val currentUserId = MutableStateFlow(OWNER_ID)
    private val providerRepository = mockk<ProviderRepository> {
        coEvery { getProviders(OWNER_ID) } returns
            listOf(ProviderResponseWrapper(provider = installed, plugin = null, metadata = null))
    }
    private val initializeProviders = InitializeProvidersUseCaseImpl(
        userSessionDataStore = mockk<UserSessionDataStore> {
            every { currentUserId } returns this@ProviderInitializationStateTest.currentUserId
        },
        loadProviderUseCase = mockk<LoadProviderUseCase> {
            every { this@mockk.invoke(installed) } returns flow { emit(loadGate.await()) }
        },
        providerRepository = providerRepository,
        installedRepoRepository = mockk(),
        appDispatchers = DispatcherTestDefaults.createTestAppDispatchers(testDispatcher),
    )

    @Before
    fun setUp() {
        mockkObject(ProviderFile)
        every { ProviderFile.getDebugProvidersDirPath() } returns folder.root.absolutePath
    }

    @After
    fun tearDown() {
        unmockkObject(ProviderFile)
    }

    @Test
    fun `initializing should be reported until every provider is loaded, even when loading is skipped`() =
        runTest(testDispatcher) {
            backgroundScope.launch { initializeProviders(skipLoading = true).collect() }
            runCurrent()

            expectThat(initializeProviders.isLoading.value).isFalse()
            expectThat(initializeProviders.isInitializing.value).isTrue()

            loadGate.complete(ProviderResult.Success(provider = mockk()))
            runCurrent()

            expectThat(initializeProviders.isInitializing.value).isFalse()
        }

    @Test
    fun `initializing should end when it fails`() =
        runTest(testDispatcher) {
            coEvery { providerRepository.getProviders(OWNER_ID) } throws IllegalStateException()

            runCatching { initializeProviders(skipLoading = true).collect() }

            expectThat(initializeProviders.isInitializing.value).isFalse()
        }

    @Test
    fun `initialized user should be null during a load and set after it`() =
        runTest(testDispatcher) {
            backgroundScope.launch { initializeProviders().collect() }
            runCurrent()

            expectThat(initializeProviders.initializedUserId.value).isNull()

            loadGate.complete(ProviderResult.Success(provider = mockk()))
            runCurrent()

            expectThat(initializeProviders.initializedUserId.value).isEqualTo(OWNER_ID)
        }

    @Test
    fun `initialized user should be set and loading should end when it fails`() =
        runTest(testDispatcher) {
            coEvery { providerRepository.getProviders(OWNER_ID) } throws IllegalStateException()

            val result = runCatching { initializeProviders().collect() }

            expectThat(result.exceptionOrNull()).isA<IllegalStateException>()
            expectThat(initializeProviders.initializedUserId.value).isEqualTo(OWNER_ID)
            expectThat(initializeProviders.isLoading.value).isFalse()
        }

    @Test
    fun `initialized user should stay null when the load is cancelled`() =
        runTest(testDispatcher) {
            val job = launch { initializeProviders().collect() }
            runCurrent()

            job.cancel()
            runCurrent()

            expectThat(initializeProviders.initializedUserId.value).isNull()
            expectThat(initializeProviders.isLoading.value).isFalse()
            expectThat(initializeProviders.isInitializing.value).isFalse()
        }

    @Test
    fun `a concurrent call should wait for the running load and not load twice`() =
        runTest(testDispatcher) {
            val first = launch { initializeProviders().collect() }
            runCurrent()
            val second = launch { initializeProviders(skipLoading = true).collect() }
            runCurrent()

            expectThat(second.isCompleted).isFalse()
            expectThat(initializeProviders.isLoading.value).isTrue()

            loadGate.complete(ProviderResult.Success(provider = mockk()))
            runCurrent()

            expectThat(first.isCompleted).isTrue()
            expectThat(second.isCompleted).isTrue()
            coVerify(exactly = 1) { providerRepository.getProviders(OWNER_ID) }
        }

    @Test
    fun `a later call should load again`() =
        runTest(testDispatcher) {
            loadGate.complete(ProviderResult.Success(provider = mockk()))

            initializeProviders().collect()
            initializeProviders(skipLoading = true).collect()

            coVerify(exactly = 2) { providerRepository.getProviders(OWNER_ID) }
        }

    @Test
    fun `a waiting call should load the user that changed during the running load`() =
        runTest(testDispatcher) {
            coEvery { providerRepository.getProviders(OTHER_ID) } returns emptyList()
            backgroundScope.launch { initializeProviders().collect() }
            runCurrent()
            val second = launch { initializeProviders().collect() }
            runCurrent()

            currentUserId.value = OTHER_ID
            loadGate.complete(ProviderResult.Success(provider = mockk()))
            runCurrent()

            expectThat(second.isCompleted).isTrue()
            expectThat(initializeProviders.initializedUserId.value).isEqualTo(OTHER_ID)
            coVerify(exactly = 1) { providerRepository.getProviders(OTHER_ID) }
        }

    @Test
    fun `a call waiting behind a cancelled load should load by itself`() =
        runTest(testDispatcher) {
            val first = launch { initializeProviders().collect() }
            runCurrent()
            val second = launch { initializeProviders().collect() }
            runCurrent()

            first.cancel()
            runCurrent()
            loadGate.complete(ProviderResult.Success(provider = mockk()))
            runCurrent()

            expectThat(second.isCompleted).isTrue()
            expectThat(initializeProviders.initializedUserId.value).isEqualTo(OWNER_ID)
            coVerify(exactly = 2) { providerRepository.getProviders(OWNER_ID) }
        }

    private companion object {
        const val OWNER_ID = "owner-1"
        const val OTHER_ID = "owner-2"
    }
}
