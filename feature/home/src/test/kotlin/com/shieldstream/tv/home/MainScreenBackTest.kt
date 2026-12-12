package com.shieldstream.tv.home

import com.shieldstream.tv.ui.component.NavTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MainScreenBackTest {

    @Test
    fun `kids profiles cannot select or restore the calendar or live tabs`() {
        val kidsTabs = availableNavTabs(kidsProfile = true)
        assertFalse(NavTab.CALENDAR in kidsTabs)
        assertFalse(NavTab.LIVE in kidsTabs)
        assertTrue(NavTab.DOCUMENTARIES in kidsTabs)
        assertTrue(NavTab.MINIGAMES in kidsTabs)
        assertTrue(NavTab.DOCUMENTARIES in availableNavTabs(kidsProfile = false))
        assertTrue(NavTab.MINIGAMES in availableNavTabs(kidsProfile = false))
        assertEquals(NavTab.entries, availableNavTabs(kidsProfile = false))
        assertEquals(NavTab.HOME, visibleNavTab(NavTab.CALENDAR, kidsProfile = true))
        assertEquals(NavTab.HOME, visibleNavTab(NavTab.LIVE, kidsProfile = true))
        assertEquals(NavTab.DOCUMENTARIES, visibleNavTab(NavTab.DOCUMENTARIES, kidsProfile = true))
        assertEquals(NavTab.DOCUMENTARIES, visibleNavTab(NavTab.DOCUMENTARIES, kidsProfile = false))
        assertEquals(NavTab.MINIGAMES, visibleNavTab(NavTab.MINIGAMES, kidsProfile = true))
        assertEquals(NavTab.MINIGAMES, visibleNavTab(NavTab.MINIGAMES, kidsProfile = false))
        assertEquals(NavTab.CALENDAR, visibleNavTab(NavTab.CALENDAR, kidsProfile = false))
        assertEquals(NavTab.LIVE, visibleNavTab(NavTab.LIVE, kidsProfile = false))
    }

    @Test
    fun `exit confirmation requires the top navigation bar to be focused`() {
        assertTrue(shouldRequestExit(categoryOpen = false, navFocused = true))
        assertFalse(shouldRequestExit(categoryOpen = false, navFocused = false))
        assertFalse(shouldRequestExit(categoryOpen = true, navFocused = true))
        assertFalse(shouldRequestExit(categoryOpen = true, navFocused = false))
    }

    @Test
    fun `main back action follows dismiss, category, nav, home tab, exit priority`() {
        assertEquals(
            MainBackAction.DISMISS_EXIT_DIALOG,
            mainBackAction(
                categoryOpen = true,
                showExitConfirmation = true,
                navFocused = false,
                navFocusable = true,
                tab = NavTab.SEARCH,
            ),
        )
        assertEquals(
            MainBackAction.CLOSE_CATEGORY,
            mainBackAction(
                categoryOpen = true,
                showExitConfirmation = false,
                navFocused = false,
                navFocusable = true,
                tab = NavTab.MOVIES,
            ),
        )
        assertEquals(
            MainBackAction.FOCUS_NAV,
            mainBackAction(
                categoryOpen = false,
                showExitConfirmation = false,
                navFocused = false,
                navFocusable = true,
                tab = NavTab.SEARCH,
            ),
        )
        assertEquals(
            MainBackAction.RETURN_HOME_TAB,
            mainBackAction(
                categoryOpen = false,
                showExitConfirmation = false,
                navFocused = true,
                navFocusable = true,
                tab = NavTab.MY_LIST,
            ),
        )
        assertEquals(
            MainBackAction.REQUEST_EXIT,
            mainBackAction(
                categoryOpen = false,
                showExitConfirmation = false,
                navFocused = true,
                navFocusable = true,
                tab = NavTab.HOME,
            ),
        )
        assertEquals(
            MainBackAction.REQUEST_EXIT,
            mainBackAction(
                categoryOpen = false,
                showExitConfirmation = false,
                navFocused = false,
                navFocusable = false,
                tab = NavTab.HOME,
            ),
        )
    }
}
