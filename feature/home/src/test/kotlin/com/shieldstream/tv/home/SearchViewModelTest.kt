package com.shieldstream.tv.home

import com.shieldstream.tv.domain.CatalogRepository
import com.shieldstream.tv.domain.SettingsRepository
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.strings.Texts
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun `refining query keeps existing results visible while next search loads`() = runTest {
        val firstResults = listOf(item("1", "Matrix"))
        val secondResults = listOf(item("2", "The Matrix Reloaded"))
        val secondSearch = CompletableDeferred<List<CatalogItem>>()

        val catalog = mockk<CatalogRepository> {
            coEvery { trending() } returns emptyList()
            coEvery { search("ma") } returns firstResults
            coEvery { search("mat") } coAnswers { secondSearch.await() }
        }
        val settings = mockk<SettingsRepository> {
            every { searchQwerty } returns flowOf(false)
        }
        val vm = SearchViewModel(catalog, settings, mockk<Texts>(relaxed = true))
        runCurrent()

        vm.setQuery("ma")
        advanceTimeBy(300)
        runCurrent()
        assertEquals(SearchUiState.Results("ma", firstResults), vm.uiState.value)

        vm.setQuery("mat")
        advanceTimeBy(300)
        runCurrent()
        // Previous results remain displayed while "mat" is still in flight (no blank Loading flash).
        assertTrue(vm.uiState.value is SearchUiState.Results)
        assertEquals(SearchUiState.Results("ma", firstResults), vm.uiState.value)

        secondSearch.complete(secondResults)
        runCurrent()
        assertEquals(SearchUiState.Results("mat", secondResults), vm.uiState.value)
    }

    private fun item(id: String, title: String) = CatalogItem(
        id = id,
        imdbId = null,
        type = MediaType.MOVIE,
        title = title,
        overview = "",
        posterUrl = "https://image.tmdb.org/t/p/w342/$id.jpg",
        backdropUrl = null,
        year = 2000,
        rating = 8.0f,
    )
}
