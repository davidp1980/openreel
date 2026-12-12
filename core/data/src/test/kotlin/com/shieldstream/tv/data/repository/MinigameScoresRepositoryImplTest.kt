package com.shieldstream.tv.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.shieldstream.tv.domain.ProfileRepository
import com.shieldstream.tv.model.Profile
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MinigameScoresRepositoryImplTest {

    private lateinit var context: Context
    private val active = MutableStateFlow(Profile(id = "one", name = "One", avatar = 0))

    @Before
    fun clear() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(MinigameScoresRepositoryImpl.prefsNameFor("one"), Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(MinigameScoresRepositoryImpl.prefsNameFor("two"), Context.MODE_PRIVATE)
            .edit().clear().commit()
        active.value = Profile(id = "one", name = "One", avatar = 0)
    }

    private fun repository(): MinigameScoresRepositoryImpl {
        val profiles = mockk<ProfileRepository>()
        every { profiles.active } returns active
        return MinigameScoresRepositoryImpl(context, profiles)
    }

    @Test
    fun `records higher score and ignores equal, lower, or non-positive scores`() {
        val repo = repository()
        assertEquals(0, repo.highScore("orange_war"))

        assertFalse(repo.recordScore("orange_war", 0))
        assertFalse(repo.recordScore("orange_war", -5))
        assertFalse(repo.recordScore("", 10))

        assertTrue(repo.recordScore("orange_war", 25))
        assertEquals(25, repo.highScore("orange_war"))
        assertEquals(mapOf("orange_war" to 25), repo.highScores.value)

        assertFalse(repo.recordScore("orange_war", 25))
        assertFalse(repo.recordScore("orange_war", 18))
        assertEquals(25, repo.highScore("orange_war"))

        assertTrue(repo.recordScore("orange_war", 42))
        assertEquals(42, repo.highScore("orange_war"))
    }

    @Test
    fun `keeps scores isolated per game and per profile`() {
        val repo = repository()
        assertTrue(repo.recordScore("orange_war", 30))
        assertTrue(repo.recordScore("other_game", 12))

        assertEquals(30, repo.highScore("orange_war"))
        assertEquals(12, repo.highScore("other_game"))

        active.value = Profile(id = "two", name = "Two", avatar = 1)
        assertEquals(0, repo.highScore("orange_war"))
        assertTrue(repo.recordScore("orange_war", 15))
        assertEquals(15, repo.highScore("orange_war"))

        active.value = Profile(id = "one", name = "One", avatar = 0)
        assertEquals(30, repo.highScore("orange_war"))
    }
}
