package com.deutschpath.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import com.deutschpath.core.data.preferences.UserPreferencesRepositoryImpl
import com.deutschpath.core.model.UserPreferences
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UserPreferencesRepositoryImplTest {
    private var readFailure: IOException? = null
    private val repository = UserPreferencesRepositoryImpl(
        object : DataStore<Preferences> {
            override val data = flow {
                readFailure?.let { throw it }
                emit(preferencesOf(booleanPreferencesKey("daily_reminder_enabled") to true))
            }

            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = transform(data.first())
        },
    )

    @Test
    fun `settings that cannot be read show defaults on screen and fail for work that needs the saved ones`() = runTest {
        readFailure = IOException("unreadable")

        assertEquals(UserPreferences(), repository.observePreferences().first())
        assertTrue(runCatching { repository.savedPreferences() }.exceptionOrNull() is IOException)
    }

    @Test
    fun `saved settings are returned as they are stored`() = runTest {
        assertTrue(repository.savedPreferences().dailyReminderEnabled)
    }
}
