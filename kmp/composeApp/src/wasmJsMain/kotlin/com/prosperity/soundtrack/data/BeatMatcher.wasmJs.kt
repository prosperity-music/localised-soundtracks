package com.prosperity.soundtrack.data

import com.prosperity.soundtrack.model.BeatMatchResult
import com.prosperity.soundtrack.model.BeatMatchStatus
import com.prosperity.soundtrack.model.FetchedSong
import kotlin.math.abs
import kotlin.math.roundToInt

@JsFun("(ytId, startSec) => { if (window.__lsPlayYtHook) window.__lsPlayYtHook(ytId, startSec); }")
private external fun jsPlayYtHook(ytId: String, startSec: Int)

@JsFun("(url) => { if (window.__lsPlayAudioUrl) window.__lsPlayAudioUrl(url); }")
private external fun jsPlayAudioUrl(url: String)

@JsFun("() => { if (window.__lsStopPreview) window.__lsStopPreview(); }")
private external fun jsStopPreview()

actual object BeatMatcher {
    actual fun findYtDlp(): String? = null
    actual fun findFfmpeg(): String? = null

    actual fun pickSegmentStarts(durationSec: Int, attempt: Int): List<Int> =
        BeatMath.pickSegmentStarts(durationSec, attempt)

    actual fun scoreFingerprints(
        fpA: SongBeatFingerprint,
        fpB: SongBeatFingerprint,
        durA: Int,
        durB: Int,
    ): Triple<Int, Int, Int> = BeatMath.scoreFingerprints(fpA, fpB, durA, durB)

    actual suspend fun getOrExtractFingerprint(song: FetchedSong, attempt: Int): SongBeatFingerprint? = null

    actual suspend fun compareSongs(
        groupId: Long,
        refLang: String,
        refSong: FetchedSong,
        targetLang: String,
        targetSong: FetchedSong,
        attempt: Int,
    ): BeatMatchResult {
        val defaultHook = ((refSong.durationSec.takeIf { it > 0 } ?: 120) * 0.42f).roundToInt().coerceAtLeast(15)
        if (refLang == targetLang) {
            return BeatMatchResult(
                groupId, targetLang, refLang, 100, BeatMatchStatus.APPROVED, attempt,
                "Reference track", hookStartSec = defaultHook, targetHookStartSec = defaultHook,
            )
        }
        val durDiff = if (refSong.durationSec > 0 && targetSong.durationSec > 0) {
            abs(refSong.durationSec - targetSong.durationSec)
        } else 0
        if (durDiff > 15) {
            return BeatMatchResult(
                groupId, targetLang, refLang, 12, BeatMatchStatus.FAILED, attempt,
                "Duration mismatch (${durDiff}s diff)", hookStartSec = defaultHook, targetHookStartSec = defaultHook,
            )
        }
        return BeatMatchResult(
            groupId = groupId,
            lang = targetLang,
            referenceLang = refLang,
            matchPercent = 100,
            status = BeatMatchStatus.APPROVED,
            attempt = attempt,
            detail = "Queued for GitHub Actions Beat Lab on Submit",
            hookStartSec = defaultHook,
            targetHookStartSec = defaultHook,
        )
    }

    actual fun prefetchYtUrls(ytIds: List<String>) {}

    actual fun stopPlayback() {
        jsStopPreview()
    }

    actual fun playHook(
        song: FetchedSong,
        startSec: Int,
        onState: (loading: Boolean, playing: Boolean, error: String?) -> Unit,
    ) {
        stopPlayback()
        if (song.ytId.isNotBlank()) {
            onState(false, true, null)
            jsPlayYtHook(song.ytId, startSec.coerceAtLeast(0))
        } else if (song.previewUrl.isNotBlank()) {
            onState(false, true, null)
            jsPlayAudioUrl(song.previewUrl)
        } else {
            onState(false, false, "No preview URL for this track")
        }
    }
}
