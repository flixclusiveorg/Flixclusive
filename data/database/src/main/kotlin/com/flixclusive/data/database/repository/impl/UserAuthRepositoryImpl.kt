package com.flixclusive.data.database.repository.impl

import com.flixclusive.core.common.dispatchers.AppDispatchers
import com.flixclusive.core.database.entity.user.User
import com.flixclusive.core.datastore.UserSessionDataStore
import com.flixclusive.core.util.log.errorLog
import com.flixclusive.data.database.repository.UserAuthRepository
import com.flixclusive.data.database.repository.UserRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class UserAuthRepositoryImpl @Inject constructor(
    private val userRepository: UserRepository,
    private val userSessionDataStore: UserSessionDataStore,
    private val appDispatchers: AppDispatchers,
) : UserAuthRepository {
    private val _isSessionResolved = MutableStateFlow(false)
    override val isSessionResolved: StateFlow<Boolean> = _isSessionResolved.asStateFlow()

    private val _isSessionRejected = MutableStateFlow(false)
    override val isSessionRejected: StateFlow<Boolean> = _isSessionRejected.asStateFlow()

    override suspend fun resolveSession() {
        withContext(appDispatchers.io) {
            try {
                val users = userRepository.observeUsers().first()

                if (hasOldSession()) {
                    restoreSession()
                } else if (users.size == 1) {
                    signIn(users.first())
                } else {
                    signOut()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorLog("Failed to resolve the user session")
                errorLog(e)
                runCatching { signOut() }.onFailure {
                    errorLog(it)
                    _isSessionRejected.value = true
                }
            } finally {
                _isSessionResolved.value = true
            }
        }
    }

    override suspend fun restoreSession() {
        withContext(appDispatchers.io) {
            val savedUserId = userSessionDataStore.currentUserId.first()!!
            val user = userRepository.getUser(id = savedUserId)!!
            signIn(user)
        }
    }

    override suspend fun hasOldSession(): Boolean {
        return withContext(appDispatchers.io) {
            val savedUserId = userSessionDataStore.currentUserId.first()
            val sessionTimeout = userSessionDataStore.sessionTimeout.first()

            if (savedUserId == null) return@withContext false
            if (sessionTimeout < System.currentTimeMillis()) return@withContext false

            val user = userRepository.getUser(id = savedUserId)

            return@withContext user != null
        }
    }

    override suspend fun signIn(user: User) {
        withContext(appDispatchers.io) {
            userSessionDataStore.saveCurrentUserId(user.id, user.legacyId)
            _isSessionRejected.value = false
        }
    }

    override suspend fun signOut() {
        withContext(appDispatchers.io) {
            userSessionDataStore.clearCurrentUser()
        }
    }
}
