package com.prosperity.soundtrack.model

import com.prosperity.soundtrack.currentTimeMillis
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DbBundle(
    val version: Int = 1,
    val count: Int = 0,
    val movies: List<MovieEntry> = emptyList(),
)

@Serializable
data class MovieEntry(
    val movie: String = "",
    @SerialName("movie_slug") val movieSlug: String = "",
    val year: Int = 0,
    @SerialName("music_director") val musicDirector: String = "",
    val languages: List<String> = emptyList(),
    val artwork: Artwork? = null,
    val songs: List<SongEntry> = emptyList(),
    @SerialName("tmdb_id") val tmdbId: Int? = null,
    @SerialName("added_at") val addedAt: Long? = null,
    @SerialName("contributed_by") val contributedBy: String = "",
)

@Serializable
data class Artwork(
    @SerialName("tv_wide_url") val tvWideUrl: String = "",
    @SerialName("tv_position") val tvPosition: String = "center",
    @SerialName("phone_cover_url") val phoneCoverUrl: String = "",
    @SerialName("phone_covers_by_lang") val phoneCoversByLang: Map<String, String> = emptyMap(),
    @SerialName("tv_wide_by_lang") val tvWideByLang: Map<String, WideSlot> = emptyMap(),
)

@Serializable
data class WideSlot(
    val url: String = "",
    val position: String = "center",
)

@Serializable
data class SongEntry(
    val slug: String = "",
    @SerialName("canonical_title") val canonicalTitle: String = "",
    @SerialName("approx_duration_sec") val approxDurationSec: Int = 0,
    @SerialName("tv_wide_url") val tvWideUrl: String = "",
    @SerialName("tv_position") val tvPosition: String = "center",
    val versions: Map<String, SongVersion> = emptyMap(),
)

@Serializable
data class SongVersion(
    val title: String = "",
    val id: String = "",
    @SerialName("yt_id") val ytId: String = "",
    @SerialName("alt_ids") val altIds: List<String> = emptyList(),
    @SerialName("alt_yt_ids") val altYtIds: List<String> = emptyList(),
    @SerialName("duration_sec") val durationSec: Int = 0,
    val singers: String = "",
    val album: String = "",
    @SerialName("album_id") val albumId: String = "",
    @SerialName("yt_album_id") val ytAlbumId: String = "",
    @SerialName("cover_url") val coverUrl: String = "",
    @SerialName("tv_wide_url") val tvWideUrl: String = "",
    @SerialName("tv_position") val tvPosition: String = "",
)

@Serializable
data class ArtworkPatch(
    @SerialName("movie_slug") val movieSlug: String = "",
    val mode: String = "movie",
    val lang: String = "",
    @SerialName("song_slug") val songSlug: String = "",
    val phone: String = "",
    val wide: String = "",
    val position: String = "center",
)

data class PendingIssue(
    val number: Int,
    val title: String,
    val userLogin: String,
    val labels: List<String>,
    val patch: ArtworkPatch,
    val uniqueUp: Int,
    val uniqueDown: Int,
    val myVote: String?, // "+1" | "-1" | null
    val myVoteIds: List<Long>,
)

data class IssueComment(
    val id: Long,
    val userLogin: String,
    val createdAt: String,
    val body: String,
    val up: Int,
    val down: Int,
    val myVote: String?,
    val myIds: List<Long>,
)

data class SearchAlbumResult(
    val source: String, // "saavn" | "ytm" | "itunes"
    val id: String,
    val title: String,
    val year: Int? = null,
    val language: String = "",
    val subtitle: String = "",
    val image: String = "",
    val songCount: Int = 0,
)

data class PagedAlbumResult(
    val items: List<SearchAlbumResult>,
    val total: Int = 0,
    val nextToken: String? = null,
)

data class FetchedSong(
    val title: String,
    val singers: String,
    val durationSec: Int = 0,
    val language: String = "",
    val jioSaavnId: String = "",
    val ytId: String = "",
    val coverUrl: String = "",
    val previewUrl: String = "",
    val album: String = "",
    val albumId: String = "",
    val ytAlbumId: String = "",
)

data class FetchedAlbum(
    val title: String,
    val year: Int? = null,
    val language: String = "",
    val musicDirector: String = "",
    val imageUrl: String = "",
    val songs: List<FetchedSong> = emptyList(),
)

data class SelectedAlbumEntry(
    val id: String,
    val source: String, // "saavn" | "ytm"
    val title: String,
    val language: String,
    val year: Int? = null,
    val imageUrl: String = "",
    val album: FetchedAlbum,
)

data class WizardSongSlot(
    val jio: FetchedSong? = null,
    val ytm: FetchedSong? = null,
    val altJio: List<FetchedSong> = emptyList(),
    val altYtm: List<FetchedSong> = emptyList(),
) {
    val displayTitle: String get() = jio?.title?.ifBlank { null } ?: ytm?.title ?: ""
    val displayDurationSec: Int get() = jio?.durationSec?.takeIf { it > 0 } ?: ytm?.durationSec ?: 0
    fun toFetchedSong(): FetchedSong? {
        val base = jio ?: ytm ?: return null
        return base.copy(
            ytId = ytm?.ytId?.ifBlank { null } ?: base.ytId,
            durationSec = if (base.durationSec > 0) base.durationSec else (ytm?.durationSec ?: 0),
            album = base.album.ifBlank { ytm?.album ?: "" },
            albumId = jio?.albumId?.ifBlank { null } ?: base.albumId,
            ytAlbumId = ytm?.ytAlbumId?.ifBlank { null } ?: base.ytAlbumId,
        )
    }
}

data class WizardSongGroup(
    val id: Long,
    val canonicalTitle: String,
    val approxDurationSec: Int,
    val versions: Map<String, WizardSongSlot> = emptyMap(), // lang -> Jio + YTM slot
)

enum class BeatMatchStatus { PENDING, RUNNING, APPROVED, FAILED }

data class BeatMatchResult(
    val groupId: Long,
    val lang: String,
    val referenceLang: String,
    val matchPercent: Int = 0,
    val status: BeatMatchStatus = BeatMatchStatus.PENDING,
    val attempt: Int = 0,
    val detail: String = "",
    val hookStartSec: Int = 0,
    val targetHookStartSec: Int = 0,
    val fpCode: String = "",
)

enum class AddWizardStep { SEARCH, ARRANGE, BEAT_CHECK, ARTWORK }

data class EditSlot(
    val id: Long,
    val url: String = "",
    val langs: Set<String> = emptySet(),
    val songs: Set<String> = setOf("__remaining__"),
    val position: String = "center",
)

enum class SortOption(val label: String) {
    YEAR("Sort: Newest"),
    NAME("Sort: A–Z"),
    SONGS("Sort: Most Songs"),
    LANGS("Sort: Most Languages"),
}

fun tmdb(url: String?, size: String = "w500"): String {
    if (url.isNullOrBlank()) return ""
    return url.replace("/t/p/original/", "/t/p/$size/")
}

fun fmtDur(sec: Int): String {
    if (sec <= 0) return ""
    val m = sec / 60
    val s = sec % 60
    return "$m:${s.toString().padStart(2, '0')}"
}

fun isNewMovie(m: MovieEntry, nowMs: Long = currentTimeMillis()): Boolean {
    val added = m.addedAt ?: return false
    return (nowMs - added) <= 7L * 24 * 60 * 60 * 1000
}

fun isRecentlyAdded(m: MovieEntry, nowMs: Long = currentTimeMillis()): Boolean {
    val added = m.addedAt ?: return false
    return (nowMs - added) <= 48L * 60 * 60 * 1000
}

fun getMovieCoverEntries(m: MovieEntry, activeLang: String): List<Pair<String, String?>> {
    if (activeLang != "all" && activeLang != "__new__") {
        val u = tmdb(m.artwork?.phoneCoversByLang?.get(activeLang) ?: m.artwork?.phoneCoverUrl, "w500")
        return if (u.isNotBlank()) listOf(u to activeLang) else emptyList()
    }
    val seen = LinkedHashSet<String>()
    val out = mutableListOf<Pair<String, String?>>()
    fun add(raw: String?, lang: String?) {
        val u = tmdb(raw, "w500")
        if (u.isNotBlank() && seen.add(u)) out.add(u to lang)
    }
    val primaryLang = m.languages.firstOrNull()
    add(m.artwork?.phoneCoverUrl, primaryLang)
    m.artwork?.phoneCoversByLang?.forEach { (l, url) -> add(url, l) }
    return out
}

fun getMovieCovers(m: MovieEntry, activeLang: String): List<String> =
    getMovieCoverEntries(m, activeLang).map { it.first }

data class UserContribution(
    val number: Int,
    val title: String,
    val state: String,
    val labels: List<String>,
    val createdAt: String,
    val htmlUrl: String,
    val isAppliedLive: Boolean,
    val body: String = "",
    val failReason: String = "",
)

data class TmdbMovieItem(
    val tmdbId: Int,
    val title: String,
    val year: Int? = null,
    val lang: String = "",
    val posterUrl: String = "",
    val backdropUrl: String = "",
)

data class TmdbMovieDetail(
    val tmdbId: Int,
    val title: String,
    val year: Int? = null,
    val musicDirector: String = "",
    val posters: List<String> = emptyList(),
    val backdrops: List<String> = emptyList(),
)
