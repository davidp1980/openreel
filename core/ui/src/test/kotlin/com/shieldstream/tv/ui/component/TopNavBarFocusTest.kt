package com.shieldstream.tv.ui.component

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.shieldstream.tv.model.AppLanguage
import com.shieldstream.tv.model.Lang
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TopNavBarFocusTest {
    private val composeRule = createComposeRule()
    private val registerActivity = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                val context = ApplicationProvider.getApplicationContext<android.content.Context>()
                shadowOf(context.packageManager).addActivityIfNotPresent(
                    ComponentName(context, ComponentActivity::class.java),
                )
                base.evaluate()
            }
        }
    }

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(registerActivity).around(composeRule)

    private lateinit var previousLanguage: AppLanguage

    @Before
    fun saveLanguage() {
        previousLanguage = Lang.current
        Lang.current = AppLanguage.EN
    }

    @After
    fun restoreLanguage() {
        Lang.current = previousLanguage
    }

    @Test
    fun `arrow keys move linearly across profile tabs search and settings and stop at edges`() {
        val focusedTabs = mutableListOf<NavTab>()
        val selectedRequester = FocusRequester()
        val tabs = listOf(NavTab.HOME, NavTab.MOVIES, NavTab.TV, NavTab.SEARCH)

        composeRule.setContent {
            LaunchedEffect(Unit) { selectedRequester.requestFocus() }
            TopNavBar(
                selected = NavTab.HOME,
                onSelect = {},
                onSettings = {},
                selectedRequester = selectedRequester,
                profileInitial = "A",
                tabs = tabs,
                onFocusTab = { focusedTabs += it },
            )
        }
        composeRule.waitForIdle()

        val profileNode = composeRule.onNode(
            hasClickAction().and(hasAnyDescendant(hasText("A"))),
            useUnmergedTree = true,
        )
        val homeNode = composeRule.onNode(
            hasClickAction().and(hasAnyDescendant(hasText("Home"))),
            useUnmergedTree = true,
        )
        val moviesNode = composeRule.onNode(
            hasClickAction().and(hasAnyDescendant(hasText("Movies"))),
            useUnmergedTree = true,
        )
        val tvNode = composeRule.onNode(
            hasClickAction().and(hasAnyDescendant(hasText("TV Shows"))),
            useUnmergedTree = true,
        )
        val searchNode = composeRule.onNode(
            hasClickAction().and(hasAnyDescendant(hasContentDescription("Search"))),
            useUnmergedTree = true,
        )
        val settingsNode = composeRule.onNode(
            hasClickAction().and(hasAnyDescendant(hasContentDescription("Settings"))),
            useUnmergedTree = true,
        )

        homeNode.assertIsFocused()

        // Left from Home reaches Profile, and another Left stays on Profile.
        pressKey(homeNode, Key.DirectionLeft)
        profileNode.assertIsFocused()
        pressKey(profileNode, Key.DirectionLeft)
        profileNode.assertIsFocused()

        // Right steps linearly: Profile -> Home -> Movies -> TV Shows -> Search -> Settings.
        pressKey(profileNode, Key.DirectionRight)
        homeNode.assertIsFocused()
        pressKey(homeNode, Key.DirectionRight)
        moviesNode.assertIsFocused()
        pressKey(moviesNode, Key.DirectionRight)
        tvNode.assertIsFocused()
        pressKey(tvNode, Key.DirectionRight)
        searchNode.assertIsFocused()
        pressKey(searchNode, Key.DirectionRight)
        settingsNode.assertIsFocused()

        // Right on Settings stays contained on Settings.
        pressKey(settingsNode, Key.DirectionRight)
        settingsNode.assertIsFocused()

        // Left from Settings returns to Search, then TV Shows.
        pressKey(settingsNode, Key.DirectionLeft)
        searchNode.assertIsFocused()
        pressKey(searchNode, Key.DirectionLeft)
        tvNode.assertIsFocused()

        assertEquals(
            listOf(NavTab.HOME, NavTab.HOME, NavTab.MOVIES, NavTab.TV, NavTab.SEARCH, NavTab.SEARCH, NavTab.TV),
            focusedTabs,
        )
    }

    @Test
    fun `down invokes onSelect on tabs and onDown on profile and settings`() {
        val selectedTabs = mutableListOf<NavTab>()
        var downCount = 0
        val selectedRequester = FocusRequester()
        val tabs = listOf(NavTab.HOME, NavTab.MOVIES, NavTab.SEARCH)

        composeRule.setContent {
            LaunchedEffect(Unit) { selectedRequester.requestFocus() }
            TopNavBar(
                selected = NavTab.HOME,
                onSelect = { selectedTabs += it },
                onSettings = {},
                selectedRequester = selectedRequester,
                profileInitial = "A",
                tabs = tabs,
                onDown = { downCount++ },
            )
        }
        composeRule.waitForIdle()

        val profileNode = composeRule.onNode(
            hasClickAction().and(hasAnyDescendant(hasText("A"))),
            useUnmergedTree = true,
        )
        val homeNode = composeRule.onNode(
            hasClickAction().and(hasAnyDescendant(hasText("Home"))),
            useUnmergedTree = true,
        )
        val moviesNode = composeRule.onNode(
            hasClickAction().and(hasAnyDescendant(hasText("Movies"))),
            useUnmergedTree = true,
        )
        val searchNode = composeRule.onNode(
            hasClickAction().and(hasAnyDescendant(hasContentDescription("Search"))),
            useUnmergedTree = true,
        )
        val settingsNode = composeRule.onNode(
            hasClickAction().and(hasAnyDescendant(hasContentDescription("Settings"))),
            useUnmergedTree = true,
        )

        pressKey(homeNode, Key.DirectionDown)
        pressKey(homeNode, Key.DirectionLeft)
        pressKey(profileNode, Key.DirectionDown)
        pressKey(profileNode, Key.DirectionRight)
        pressKey(homeNode, Key.DirectionRight)
        pressKey(moviesNode, Key.DirectionDown)
        pressKey(moviesNode, Key.DirectionRight)
        pressKey(searchNode, Key.DirectionDown)
        pressKey(searchNode, Key.DirectionRight)
        pressKey(settingsNode, Key.DirectionDown)

        assertEquals(listOf(NavTab.HOME, NavTab.MOVIES, NavTab.SEARCH), selectedTabs)
        assertEquals(2, downCount)
    }

    @Test
    fun `up from content enters the currently selected tab`() {
        val selectedRequester = FocusRequester()
        val tabs = listOf(NavTab.HOME, NavTab.MOVIES, NavTab.TV, NavTab.SEARCH)

        composeRule.setContent {
            val contentRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) { contentRequester.requestFocus() }
            Column {
                TopNavBar(
                    selected = NavTab.MOVIES,
                    onSelect = {},
                    onSettings = {},
                    selectedRequester = selectedRequester,
                    contentRequester = contentRequester,
                    profileInitial = "A",
                    tabs = tabs,
                )
                Box(
                    Modifier
                        .size(200.dp)
                        .testTag("content")
                        .focusRequester(contentRequester)
                        .focusTarget(),
                )
            }
        }
        composeRule.waitForIdle()

        val content = composeRule.onNodeWithTag("content")
        content.assertIsFocused()

        pressKey(content, Key.DirectionUp)
        composeRule.onNode(
            hasClickAction().and(hasAnyDescendant(hasText("Movies"))),
            useUnmergedTree = true,
        ).assertIsFocused()
    }

    private fun pressKey(node: androidx.compose.ui.test.SemanticsNodeInteraction, key: Key) {
        node.performKeyInput {
            keyDown(key)
            keyUp(key)
        }
        composeRule.waitForIdle()
    }
}
