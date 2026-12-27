package com.shieldstream.tv.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Video3dTest {

    @Test
    fun `detects stereoscopic 3D formats and tags`() {
        val releases = listOf(
            "Avatar.2009.1080p.HSBS.x264",
            "Avatar.2009.1080p.Half-SBS.DTS",
            "Avatar.2009.1080p.Full.SBS.x264",
            "Avatar.2009.1080p.SBS.BluRay",
            "Avatar.2009.1080p.HOU.x264",
            "Avatar.2009.1080p.Half-OU.x264",
            "Avatar.2009.1080p.Over-Under.x264",
            "Avatar.2009.1080p.HTAB.x264",
            "Avatar.2009.1080p.Top-And-Bottom.x264",
            "Avatar.2009.1080p.BD3D.REMUX",
            "Avatar.2009.3DBD.1080p",
            "Avatar.2009.BluRay.3D.1080p",
            "Avatar.2009.3D.MVC.1080p",
            "Avatar.2009.Anaglyph.720p",
            "Avatar.2009.1080p.3D.x264",
            "Avatar.2009.[3D].1080p.x264",
        )
        releases.forEach { release ->
            assertTrue("Expected 3D for: $release", Video3d.is3d(releaseText = release))
        }
        assertTrue(
            Video3d.is3d(
                header = "Torrentio\n1080p 3D",
                releaseText = "Avatar.2009.BluRay.x264",
            ),
        )
    }

    @Test
    fun `does not flag regular 2D releases or SBS broadcast networks`() {
        val releases = listOf(
            "Dune.Part.Two.2024.2160p.UHD.BluRay.DV.HDR10+.TrueHD.Atmos",
            "Oppenheimer.2023.1080p.WEB-DL.DDP5.1.H.264",
            "Running.Man.E700.1080p.SBS.WEB-DL.H264",
            "Show.2025.720p.SBS.HDTV.x264",
            "News.2025.1080p.SBS-On-Demand.WEB-DL",
        )
        releases.forEach { release ->
            assertFalse("Expected 2D for: $release", Video3d.is3d(releaseText = release))
        }
    }

    @Test
    fun `avoids false positives for 2D rips of titles containing 3D`() {
        assertFalse(
            Video3d.is3d(
                header = "OpenReel\nSaw.3D.2010.1080p.BluRay.x264",
                releaseText = "Saw.3D.2010.1080p.BluRay.x264",
                itemTitles = listOf("Saw 3D"),
            ),
        )
        assertTrue(
            Video3d.is3d(
                header = "OpenReel\nSaw.3D.2010.1080p.3D.HSBS.BluRay.x264",
                releaseText = "Saw.3D.2010.1080p.3D.HSBS.BluRay.x264",
                itemTitles = listOf("Saw 3D"),
            ),
        )
        assertTrue(
            Video3d.is3d(
                header = "Torrentio\n1080p 3D",
                releaseText = "Saw.3D.2010.1080p.BluRay.x264",
                itemTitles = listOf("Saw 3D"),
            ),
        )
    }
}
