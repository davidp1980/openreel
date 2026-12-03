package com.shieldstream.tv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerBackActionTest {

    @Test
    fun `back priority closes active overlays and scrub before hiding controls or exiting`() {
        assertEquals(
            PlayerBackAction.CANCEL_SCRUB,
            playerBackAction(
                scrubbing = true,
                channelListOpen = true,
                tracksOpen = true,
                syncOpen = true,
                liveActionsOpen = true,
                nextUpShowing = true,
                controlsVisible = true,
                isLive = false,
                isPlaying = true,
                hasPlayer = true,
            ),
        )
        assertEquals(
            PlayerBackAction.CLOSE_CHANNEL_LIST,
            playerBackAction(
                scrubbing = false,
                channelListOpen = true,
                tracksOpen = true,
                syncOpen = true,
                liveActionsOpen = true,
                nextUpShowing = true,
                controlsVisible = true,
                isLive = true,
                isPlaying = true,
                hasPlayer = true,
            ),
        )
        assertEquals(
            PlayerBackAction.CLOSE_TRACKS,
            playerBackAction(
                scrubbing = false,
                channelListOpen = false,
                tracksOpen = true,
                syncOpen = true,
                liveActionsOpen = true,
                nextUpShowing = true,
                controlsVisible = true,
                isLive = false,
                isPlaying = true,
                hasPlayer = true,
            ),
        )
        assertEquals(
            PlayerBackAction.CLOSE_SYNC,
            playerBackAction(
                scrubbing = false,
                channelListOpen = false,
                tracksOpen = false,
                syncOpen = true,
                liveActionsOpen = true,
                nextUpShowing = true,
                controlsVisible = true,
                isLive = false,
                isPlaying = true,
                hasPlayer = true,
            ),
        )
        assertEquals(
            PlayerBackAction.CLOSE_LIVE_ACTIONS,
            playerBackAction(
                scrubbing = false,
                channelListOpen = false,
                tracksOpen = false,
                syncOpen = false,
                liveActionsOpen = true,
                nextUpShowing = false,
                controlsVisible = true,
                isLive = true,
                isPlaying = true,
                hasPlayer = true,
            ),
        )
        assertEquals(
            PlayerBackAction.DISMISS_NEXT_UP,
            playerBackAction(
                scrubbing = false,
                channelListOpen = false,
                tracksOpen = false,
                syncOpen = false,
                liveActionsOpen = false,
                nextUpShowing = true,
                controlsVisible = true,
                isLive = false,
                isPlaying = true,
                hasPlayer = true,
            ),
        )
    }

    @Test
    fun `vod hides visible controls while playing before exiting on next back`() {
        assertEquals(
            PlayerBackAction.HIDE_CONTROLS,
            playerBackAction(
                scrubbing = false,
                channelListOpen = false,
                tracksOpen = false,
                syncOpen = false,
                liveActionsOpen = false,
                nextUpShowing = false,
                controlsVisible = true,
                isLive = false,
                isPlaying = true,
                hasPlayer = true,
            ),
        )
        assertEquals(
            PlayerBackAction.EXIT_PLAYER,
            playerBackAction(
                scrubbing = false,
                channelListOpen = false,
                tracksOpen = false,
                syncOpen = false,
                liveActionsOpen = false,
                nextUpShowing = false,
                controlsVisible = false,
                isLive = false,
                isPlaying = true,
                hasPlayer = true,
            ),
        )
    }

    @Test
    fun `paused, resolving, error, or live tv without modal overlays exits directly`() {
        assertEquals(
            PlayerBackAction.EXIT_PLAYER,
            playerBackAction(
                scrubbing = false,
                channelListOpen = false,
                tracksOpen = false,
                syncOpen = false,
                liveActionsOpen = false,
                nextUpShowing = false,
                controlsVisible = true,
                isLive = false,
                isPlaying = false,
                hasPlayer = true,
            ),
        )
        assertEquals(
            PlayerBackAction.EXIT_PLAYER,
            playerBackAction(
                scrubbing = false,
                channelListOpen = false,
                tracksOpen = false,
                syncOpen = false,
                liveActionsOpen = false,
                nextUpShowing = false,
                controlsVisible = true,
                isLive = false,
                isPlaying = true,
                hasPlayer = false,
            ),
        )
        assertEquals(
            PlayerBackAction.EXIT_PLAYER,
            playerBackAction(
                scrubbing = false,
                channelListOpen = false,
                tracksOpen = false,
                syncOpen = false,
                liveActionsOpen = false,
                nextUpShowing = false,
                controlsVisible = true,
                isLive = true,
                isPlaying = true,
                hasPlayer = true,
            ),
        )
    }
}
