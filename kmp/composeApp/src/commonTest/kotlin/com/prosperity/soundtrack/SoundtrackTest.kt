package com.prosperity.soundtrack

import com.prosperity.soundtrack.data.BeatMatcher
import com.prosperity.soundtrack.data.SoundtrackApi
import com.prosperity.soundtrack.model.*
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SoundtrackTest {
    @Test
    fun verifyDbInfoAndHelpers() = runBlocking {
        val movies = SoundtrackApi.loadDb()
        assertTrue(movies.isNotEmpty(), "Expected movies to load from db.min.json")
        val info = SoundtrackApi.loadInfoMd()
        assertTrue(info.isNotBlank(), "Expected I.md to load")
        assertTrue(tmdb("https://image.tmdb.org/t/p/original/abc.jpg", "w500").contains("/w500/"))
        assertEquals("2:05", fmtDur(125))
    }

    @Test
    fun verifyDirectAlbumSearchApisAndDurations() = runBlocking {
        val jio = SoundtrackApi.searchJioSaavnAlbums("RRR")
        assertTrue(jio.isNotEmpty(), "Expected JioSaavn album search results")
        val jioAlbum = SoundtrackApi.getJioSaavnAlbum(jio.first().id)
        assertTrue(jioAlbum.songs.isNotEmpty(), "Expected JioSaavn album tracks")

        val ytm = SoundtrackApi.searchYtmAlbums("RRR")
        assertTrue(ytm.isNotEmpty(), "Expected YT Music album search results")
        assertTrue(ytm.all { it.id.startsWith("MPREb_") }, "Expected only MPREb_ album IDs from YT Music")
        val ytmAlbum = SoundtrackApi.getYtmAlbum(ytm.first().id)
        assertTrue(ytmAlbum.songs.isNotEmpty(), "Expected YT Music album tracks")
        assertTrue(ytmAlbum.songs.any { it.durationSec > 0 }, "Expected YT Music track durations to be parsed")
    }

    @Test
    fun verifyBeatMatcherToolsAndSegments() {
        assertNotNull(BeatMatcher.findYtDlp(), "Expected yt-dlp.exe to be installed")
        assertNotNull(BeatMatcher.findFfmpeg(), "Expected ffmpeg.exe to be installed")

        val seg0 = BeatMatcher.pickSegmentStarts(200, attempt = 0)
        val seg1 = BeatMatcher.pickSegmentStarts(200, attempt = 1)
        assertEquals(3, seg0.size)
        assertEquals(3, seg1.size)
        assertTrue(seg0.all { it in 10..180 }, "Segments must exclude first 10s and last 10s")
        assertTrue(seg0 != seg1, "Retry must pick different 3 segments")
    }
}
