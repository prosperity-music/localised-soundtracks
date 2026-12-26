package com.prosperity.soundtrack.data

import com.prosperity.soundtrack.model.BeatMatchResult
import com.prosperity.soundtrack.model.FetchedSong

expect object BeatMatcher {
    fun findYtDlp(): String?
    fun findFfmpeg(): String?
    fun pickSegmentStarts(durationSec: Int, attempt: Int): List<Int>
    fun scoreFingerprints(fpA: SongBeatFingerprint, fpB: SongBeatFingerprint, durA: Int, durB: Int): Triple<Int, Int, Int>
    suspend fun getOrExtractFingerprint(song: FetchedSong, attempt: Int = 0): SongBeatFingerprint?
    suspend fun compareSongs(
        groupId: Long,
        refLang: String,
        refSong: FetchedSong,
        targetLang: String,
        targetSong: FetchedSong,
        attempt: Int = 0,
    ): BeatMatchResult
    fun prefetchYtUrls(ytIds: List<String>)
    fun stopPlayback()
    fun playHook(
        song: FetchedSong,
        startSec: Int,
        onState: (loading: Boolean, playing: Boolean, error: String?) -> Unit,
    )
}
