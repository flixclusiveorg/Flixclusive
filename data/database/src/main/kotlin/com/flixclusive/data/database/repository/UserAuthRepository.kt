package com.flixclusive.data.database.repository

import com.flixclusive.core.database.entity.user.User
import kotlinx.coroutines.flow.StateFlow

interface UserAuthRepository {
    val isSessionResolved: StateFlow<Boolean>

    val isSessionRejected: StateFlow<Boolean>

    suspend fun resolveSession()

    suspend fun hasOldSession(): Boolean

    suspend fun restoreSession()

    suspend fun signIn(user: User)

    suspend fun signOut()
}
