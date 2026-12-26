package com.prosperity.soundtrack.data

import com.prosperity.soundtrack.model.BeatMatchResult
import com.prosperity.soundtrack.model.BeatMatchStatus
import com.prosperity.soundtrack.model.FetchedSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.roundToInt

actual object BeatMatcher {
    private const val SAMPLE_RATE = BeatMath.SAMPLE_RATE
    private const val SEGMENT_SEC = BeatMath.SEGMENT_SEC
    private const val APPROVE_THRESHOLD = BeatMath.APPROVE_THRESHOLD
    private const val DEFAULT_WEB_UA =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"

    private data class ResolvedAudio(val url: String, val userAgent: String = DEFAULT_WEB_UA)

    private val streamUrlCache = LinkedHashMap<String, ResolvedAudio>()
    private val envelopeCache = ConcurrentHashMap<String, FloatArray>()
    private val fpCache = ConcurrentHashMap<String, SongBeatFingerprint>()
    @Volatile private var fpDiskLoaded = false
    private val fpDiskFile: File by lazy {
        File(System.getProperty("user.home"), ".localised-soundtrack/fingerprints.json")
    }

    private fun ensureFpDiskLoaded() {
        if (fpDiskLoaded) return
        synchronized(fpDiskFile) {
            if (fpDiskLoaded) return
            fpDiskLoaded = true
            try {
                if (fpDiskFile.exists()) {
                    val list = SoundtrackApi.json.decodeFromString<List<SongBeatFingerprint>>(fpDiskFile.readText())
                    list.forEach { fpCache["${it.key}_${it.starts.joinToString(",")}"] = it }
                }
            } catch (_: Exception) {}
        }
    }

    private fun saveFpToDisk(fp: SongBeatFingerprint) {
        fpCache["${fp.key}_${fp.starts.joinToString(",")}"] = fp
        try {
            synchronized(fpDiskFile) {
                fpDiskFile.parentFile?.mkdirs()
                val snapshot = fpCache.values.distinctBy { "${it.key}_${it.starts.joinToString(",")}" }.takeLast(400)
                fpDiskFile.writeText(SoundtrackApi.json.encodeToString(snapshot))
            }
        } catch (_: Exception) {}
    }

    private fun quantizeEnvelope(env: FloatArray): List<Int> {
        val maxVal = env.maxOrNull()?.takeIf { it > 1e-6f } ?: 1f
        return env.map { ((it / maxVal) * 255f).roundToInt().coerceIn(0, 255) }
    }

    private fun buildFingerprintCode(envelopes: List<List<Int>>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        envelopes.forEach { env ->
            env.chunked(32).forEach { bin ->
                val avg = (bin.average().roundToInt() / 16).coerceIn(0, 15)
                digest.update(avg.toByte())
            }
        }
        val hex = digest.digest().take(4).joinToString("") { "%02X".format(it) }
        return "BF-$hex"
    }

    actual fun findYtDlp(): String? {
        val home = System.getProperty("user.home")
        val candidates = listOf(
            File(home, ".localised-soundtrack/tools/yt-dlp.exe"),
            File("yt-dlp.exe"),
        )
        candidates.firstOrNull { it.exists() }?.let { return it.absolutePath }
        return findOnPath("yt-dlp.exe") ?: findOnPath("yt-dlp")
    }

    actual fun findFfmpeg(): String? {
        val localAppData = System.getenv("LOCALAPPDATA") ?: ""
        val home = System.getProperty("user.home")
        val candidates = mutableListOf(
            File(localAppData, "Microsoft/WinGet/Links/ffmpeg.exe"),
            File(home, ".localised-soundtrack/tools/ffmpeg.exe"),
        )
        File(localAppData, "Microsoft/WinGet/Packages").takeIf { it.exists() }?.listFiles()?.forEach { pkg ->
            if (pkg.name.startsWith("Gyan.FFmpeg", ignoreCase = true)) {
                pkg.walkTopDown().maxDepth(4).firstOrNull { it.name.equals("ffmpeg.exe", ignoreCase = true) }?.let {
                    candidates.add(it)
                }
            }
        }
        candidates.firstOrNull { it.exists() }?.let { return it.absolutePath }
        return findOnPath("ffmpeg.exe") ?: findOnPath("ffmpeg")
    }

    private fun findOnPath(exe: String): String? {
        val pathEnv = System.getenv("PATH") ?: return null
        return pathEnv.split(File.pathSeparatorChar)
            .map { File(it, exe) }
            .firstOrNull { it.exists() }
            ?.absolutePath
    }

    private fun runCmd(cmd: List<String>, timeoutSec: Long = 35L): Pair<Int, ByteArray> {
        val pb = ProcessBuilder(cmd)
        pb.redirectError(ProcessBuilder.Redirect.DISCARD)
        val proc = pb.start()
        val out = proc.inputStream.readBytes()
        val finished = proc.waitFor(timeoutSec, java.util.concurrent.TimeUnit.SECONDS)
        if (!finished) {
            proc.destroyForcibly()
            return -1 to ByteArray(0)
        }
        return proc.exitValue() to out
    }

    private fun runCmdWithErr(cmd: List<String>, timeoutSec: Long = 45L): Triple<Int, ByteArray, String> {
        val pb = ProcessBuilder(cmd)
        val proc = pb.start()
        var errText = ""
        val errThread = thread(isDaemon = true) {
            errText = try { proc.errorStream.bufferedReader().readText() } catch (_: Exception) { "" }
        }
        val out = proc.inputStream.readBytes()
        val finished = proc.waitFor(timeoutSec, java.util.concurrent.TimeUnit.SECONDS)
        if (!finished) {
            proc.destroyForcibly()
            errThread.join(200)
            return Triple(-1, ByteArray(0), "timeout(${timeoutSec}s)")
        }
        errThread.join(300)
        return Triple(proc.exitValue(), out, errText.trim())
    }

    private fun logBeatDebug(msg: String) {
        try {
            val f = File(System.getProperty("user.home"), ".localised-soundtrack/beat_debug.log")
            f.parentFile?.mkdirs()
            f.appendText("[${java.time.Instant.now()}] $msg\n")
        } catch (_: Exception) {}
    }

    @Volatile private var cachedVisitorData: String? = null

    private fun getVisitorData(): String {
        cachedVisitorData?.let { if (it.isNotBlank()) return it }
        val vd = try {
            val conn = (URL("https://music.youtube.com/").openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0")
            }
            val html = conn.inputStream.bufferedReader().readText()
            Regex("\"VISITOR_DATA\":\"([^\"]+)\"").find(html)?.groupValues?.get(1) ?: ""
        } catch (_: Exception) {
            ""
        }
        if (vd.isNotBlank()) cachedVisitorData = vd
        return vd
    }

    private fun resolveInnerTubeAudioUrl(videoId: String): ResolvedAudio? {
        val vd = getVisitorData()
        val clients = listOf(
            Triple("101", "1.02", DEFAULT_WEB_UA) to
                """{"videoId":"$videoId","context":{"client":{"clientName":"VISIONOS","clientVersion":"1.02","osName":"visionOS","osVersion":"26.5.23O471","deviceMake":"Apple","deviceModel":"RealityDevice17,1","visitorData":"$vd","hl":"en","gl":"IN"}}}""",
            Triple(
                "28",
                "1.65.10",
                "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            ) to
                """{"videoId":"$videoId","context":{"client":{"clientName":"ANDROID_VR","clientVersion":"1.65.10","osName":"Android","osVersion":"12L","deviceMake":"Oculus","deviceModel":"Quest 3","androidSdkVersion":"32","userAgent":"com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip","visitorData":"$vd","hl":"en","gl":"IN"}}}""",
        )
        for ((meta, body) in clients) {
            val (clientId, clientVer, ua) = meta
            val url = try {
                val conn = (URL("https://music.youtube.com/youtubei/v1/player?prettyPrint=false").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 5000
                    readTimeout = 5000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("User-Agent", ua)
                    setRequestProperty("X-YouTube-Client-Name", clientId)
                    setRequestProperty("X-YouTube-Client-Version", clientVer)
                    if (vd.isNotBlank()) setRequestProperty("X-Goog-Visitor-Id", vd)
                }
                conn.outputStream.use { it.write(body.toByteArray()) }
                if (conn.responseCode !in 200..299) null else {
                    val raw = conn.inputStream.bufferedReader().readText()
                    val root = SoundtrackApi.json.parseToJsonElement(raw).jsonObject
                    val formats = root["streamingData"]?.jsonObject?.get("adaptiveFormats")?.jsonArray
                    formats?.mapNotNull { el ->
                        val obj = el.jsonObject
                        val mime = obj["mimeType"]?.jsonPrimitive?.content ?: ""
                        val u = obj["url"]?.jsonPrimitive?.content ?: ""
                        if (mime.startsWith("audio/") && u.startsWith("http")) {
                            val isM4a = mime.contains("mp4", ignoreCase = true)
                            val bitrate = obj["bitrate"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
                            Triple(isM4a, bitrate, u)
                        } else null
                    }?.sortedWith(compareByDescending<Triple<Boolean, Int, String>> { it.first }.thenByDescending { it.second })
                        ?.firstOrNull()?.third
                }
            } catch (_: Exception) {
                null
            }
            if (!url.isNullOrBlank()) return ResolvedAudio(url, ua)
        }
        return null
    }

    @Volatile private var prefetching = false

    actual fun prefetchYtUrls(ytIds: List<String>) {
        val missing = synchronized(streamUrlCache) {
            ytIds.distinct().filter { it.isNotBlank() && it !in streamUrlCache }
        }
        if (missing.isEmpty() || prefetching) return
        val ytDlp = findYtDlp()
        prefetching = true
        thread(isDaemon = true) {
            try {
                val stillMissing = mutableListOf<String>()
                for (id in missing) {
                    val fast = resolveInnerTubeAudioUrl(id)
                    if (fast != null) {
                        synchronized(streamUrlCache) { streamUrlCache[id] = fast }
                    } else {
                        stillMissing.add(id)
                    }
                }
                if (stillMissing.isNotEmpty() && ytDlp != null) {
                    stillMissing.chunked(6).forEach { batch ->
                        val cmd = mutableListOf(
                            ytDlp, "-f", "bestaudio", "--no-playlist", "--no-warnings", "--ignore-errors",
                            "--print", "%(id)s\t%(url)s",
                        )
                        batch.forEach { cmd.add("https://music.youtube.com/watch?v=$it") }
                        val (code, bytes) = runCmd(cmd, timeoutSec = 40L)
                        if (code == 0 || bytes.isNotEmpty()) {
                            String(bytes).lineSequence().forEach { line ->
                                val parts = line.split('\t', limit = 2)
                                if (parts.size == 2 && parts[1].startsWith("http")) {
                                    synchronized(streamUrlCache) {
                                        streamUrlCache[parts[0].trim()] = ResolvedAudio(parts[1].trim(), DEFAULT_WEB_UA)
                                    }
                                }
                            }
                        }
                    }
                }
            } finally {
                prefetching = false
            }
        }
    }

    private fun resolveAudioUrl(ytDlp: String, song: FetchedSong): ResolvedAudio? {
        if (song.ytId.isNotBlank()) {
            synchronized(streamUrlCache) {
                streamUrlCache[song.ytId]?.let { return it }
            }
            resolveInnerTubeAudioUrl(song.ytId)?.let { fast ->
                synchronized(streamUrlCache) { streamUrlCache[song.ytId] = fast }
                return fast
            }
            for (watchUrl in listOf(
                "https://music.youtube.com/watch?v=${song.ytId}",
                "https://www.youtube.com/watch?v=${song.ytId}",
            )) {
                val (code, bytes) = runCmd(
                    listOf(ytDlp, "-f", "bestaudio", "--no-playlist", "--no-warnings", "-g", watchUrl),
                    timeoutSec = 25L,
                )
                if (code == 0) {
                    val url = String(bytes).lineSequence().firstOrNull { it.startsWith("http") }?.trim()
                    if (!url.isNullOrBlank()) {
                        val res = ResolvedAudio(url, DEFAULT_WEB_UA)
                        synchronized(streamUrlCache) { streamUrlCache[song.ytId] = res }
                        return res
                    }
                }
            }
        }
        if (song.previewUrl.isNotBlank()) return ResolvedAudio(song.previewUrl, DEFAULT_WEB_UA)
        val query = "${song.title} ${song.singers.substringBefore(",")}".trim()
        if (query.isNotBlank()) {
            val cacheKey = "search:${song.jioSaavnId.ifBlank { query }}"
            synchronized(streamUrlCache) {
                streamUrlCache[cacheKey]?.let { return it }
            }
            val (code, bytes) = runCmd(
                listOf(ytDlp, "-f", "bestaudio", "--no-playlist", "-g", "ytsearch1:$query"),
                timeoutSec = 25L,
            )
            if (code == 0) {
                val url = String(bytes).lineSequence().firstOrNull { it.startsWith("http") }?.trim()
                if (!url.isNullOrBlank()) {
                    val res = ResolvedAudio(url, DEFAULT_WEB_UA)
                    synchronized(streamUrlCache) { streamUrlCache[cacheKey] = res }
                    return res
                }
            }
        }
        return null
    }

    actual fun pickSegmentStarts(durationSec: Int, attempt: Int): List<Int> =
        BeatMath.pickSegmentStarts(durationSec, attempt)

    actual fun scoreFingerprints(
        fpA: SongBeatFingerprint,
        fpB: SongBeatFingerprint,
        durA: Int,
        durB: Int,
    ): Triple<Int, Int, Int> = BeatMath.scoreFingerprints(fpA, fpB, durA, durB)

    private fun extractBeatEnvelopeCached(ffmpeg: String, songKey: String, audio: ResolvedAudio, startSec: Int): FloatArray? {
        val cacheKey = "${songKey}_$startSec"
        envelopeCache[cacheKey]?.let { return it }
        val env = extractBeatEnvelope(ffmpeg, songKey, audio, startSec) ?: return null
        envelopeCache[cacheKey] = env
        return env
    }

    private fun extractBeatEnvelope(ffmpeg: String, songKey: String, audio: ResolvedAudio, startSec: Int): FloatArray? {
        val filters = listOf(
            "pan=mono|c0=c0-c1,highpass=f=60,lowpass=f=1800,aresample=$SAMPLE_RATE",
            "pan=mono|c0=0.5*c0+0.5*c1,highpass=f=60,lowpass=f=1800,aresample=$SAMPLE_RATE",
        )
        for (flt in filters) {
            val (code, pcm, err) = runCmdWithErr(
                listOf(
                    ffmpeg,
                    "-hide_banner", "-loglevel", "error",
                    "-user_agent", audio.userAgent,
                    "-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "2",
                    "-ss", startSec.toString(),
                    "-t", SEGMENT_SEC.toString(),
                    "-i", audio.url,
                    "-vn", "-af", flt,
                    "-f", "s16le", "-acodec", "pcm_s16le", "pipe:1",
                ),
                timeoutSec = 45L,
            )
            if (code == 0 && pcm.size >= 400) {
                val samples = pcmToOnsetEnvelope(pcm)
                val energy = samples.sum()
                if (energy > 1e-3f) return samples
                logBeatDebug("lowEnergy key=$songKey st=$startSec pcm=${pcm.size} energy=$energy")
            } else {
                logBeatDebug("ffmpegFail key=$songKey st=$startSec code=$code pcm=${pcm.size} err=${err.take(220)}")
            }
        }
        return null
    }

    private fun pcmToOnsetEnvelope(pcm: ByteArray): FloatArray {
        val count = pcm.size / 2
        val buf = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        val raw = FloatArray(count)
        for (i in 0 until count) {
            raw[i] = buf.getShort(i * 2) / 32768f
        }
        val env = FloatArray(count)
        for (i in 1 until count) {
            env[i] = abs(raw[i] - raw[i - 1])
        }
        val smooth = FloatArray(count)
        for (i in 0 until count) {
            var s = 0f
            var c = 0
            for (k in (i - 2).coerceAtLeast(0)..(i + 2).coerceAtMost(count - 1)) {
                s += env[k]
                c++
            }
            smooth[i] = s / c
        }
        return smooth
    }

    actual suspend fun getOrExtractFingerprint(song: FetchedSong, attempt: Int): SongBeatFingerprint? = withContext(Dispatchers.IO) {
        ensureFpDiskLoaded()
        val songKey = song.ytId.ifBlank { song.jioSaavnId.ifBlank { song.title } }
        val dur = song.durationSec.takeIf { it > 0 } ?: 120
        val starts = pickSegmentStarts(dur, attempt)
        val cacheKey = "${songKey}_${starts.joinToString(",")}"
        fpCache[cacheKey]?.let { return@withContext it }

        val ytDlp = findYtDlp() ?: return@withContext null
        val ffmpeg = findFfmpeg() ?: return@withContext null
        val audio = resolveAudioUrl(ytDlp, song)
        var envs = if (audio != null) {
            coroutineScope {
                starts.map { st ->
                    async(Dispatchers.IO) {
                        extractBeatEnvelopeCached(ffmpeg, songKey, audio, st)?.let(::quantizeEnvelope)
                    }
                }.awaitAll()
            }
        } else List(starts.size) { null }

        if (envs.any { it == null } && song.ytId.isNotBlank()) {
            synchronized(streamUrlCache) { streamUrlCache.remove(song.ytId) }
            val tmpFile = File.createTempFile("ls_beat_${song.ytId}_", ".m4a")
            try {
                val (dlCode, _, _) = runCmdWithErr(
                    listOf(
                        ytDlp, "-f", "bestaudio", "--no-playlist", "--no-warnings", "-q",
                        "-o", tmpFile.absolutePath, "--force-overwrites",
                        "https://www.youtube.com/watch?v=${song.ytId}",
                    ),
                    timeoutSec = 45L,
                )
                if (dlCode == 0 && tmpFile.exists() && tmpFile.length() > 1024L) {
                    val localAudio = ResolvedAudio(tmpFile.absolutePath, DEFAULT_WEB_UA)
                    envs = starts.map { st ->
                        extractBeatEnvelope(ffmpeg, songKey, localAudio, st)?.let(::quantizeEnvelope)
                    }
                }
            } finally {
                tmpFile.delete()
            }
        }
        if (envs.any { it == null }) return@withContext null
        val nonNull = envs.filterNotNull()
        val fp = SongBeatFingerprint(
            key = songKey,
            durationSec = dur,
            starts = starts,
            envelopes = nonNull,
            code = buildFingerprintCode(nonNull),
        )
        saveFpToDisk(fp)
        fp
    }

    actual suspend fun compareSongs(
        groupId: Long,
        refLang: String,
        refSong: FetchedSong,
        targetLang: String,
        targetSong: FetchedSong,
        attempt: Int,
    ): BeatMatchResult = withContext(Dispatchers.IO) {
        val defaultHook = ((refSong.durationSec.takeIf { it > 0 } ?: 120) * 0.42f).roundToInt().coerceAtLeast(15)
        if (refLang == targetLang) {
            val fpRef = getOrExtractFingerprint(refSong, attempt)
            return@withContext BeatMatchResult(
                groupId, targetLang, refLang, 100, BeatMatchStatus.APPROVED, attempt,
                "Reference track", hookStartSec = defaultHook, targetHookStartSec = defaultHook,
                fpCode = fpRef?.code ?: "",
            )
        }
        val durDiff = if (refSong.durationSec > 0 && targetSong.durationSec > 0) {
            abs(refSong.durationSec - targetSong.durationSec)
        } else 0
        if (durDiff > 15) {
            return@withContext BeatMatchResult(
                groupId, targetLang, refLang, 12, BeatMatchStatus.FAILED, attempt,
                "Duration mismatch (${durDiff}s diff)", hookStartSec = defaultHook, targetHookStartSec = defaultHook,
            )
        }

        val (fpA, fpB) = coroutineScope {
            val a = async(Dispatchers.IO) { getOrExtractFingerprint(refSong, attempt) }
            val b = async(Dispatchers.IO) { getOrExtractFingerprint(targetSong, attempt) }
            a.await() to b.await()
        }
        if (fpA == null || fpB == null) {
            return@withContext BeatMatchResult(
                groupId, targetLang, refLang, 0, BeatMatchStatus.FAILED, attempt,
                "Could not extract beat segments", hookStartSec = defaultHook, targetHookStartSec = defaultHook,
            )
        }

        val (pct, bestSegStart, targetHook) = scoreFingerprints(fpA, fpB, refSong.durationSec, targetSong.durationSec)
        val status = if (pct >= APPROVE_THRESHOLD) BeatMatchStatus.APPROVED else BeatMatchStatus.FAILED
        val segInfo = fpA.starts.joinToString(",") { "${it}s" }
        BeatMatchResult(
            groupId = groupId,
            lang = targetLang,
            referenceLang = refLang,
            matchPercent = pct,
            status = status,
            attempt = attempt,
            detail = "3×10s ($segInfo) · ${if (durDiff > 0) "Δ${durDiff}s" else "exact dur"} · ${fpB.code}",
            hookStartSec = bestSegStart,
            targetHookStartSec = targetHook,
            fpCode = fpB.code,
        )
    }

    @Volatile private var activeLine: SourceDataLine? = null
    @Volatile private var activePlayToken: Long = 0L

    actual fun stopPlayback() {
        activePlayToken++
        try {
            activeLine?.stop()
            activeLine?.close()
        } catch (_: Exception) {}
        activeLine = null
    }

    actual fun playHook(
        song: FetchedSong,
        startSec: Int,
        onState: (loading: Boolean, playing: Boolean, error: String?) -> Unit,
    ) {
        stopPlayback()
        val token = activePlayToken
        val report: (Boolean, Boolean, String?) -> Unit = { loading, playing, err ->
            javax.swing.SwingUtilities.invokeLater {
                if (token == activePlayToken || (!loading && !playing)) {
                    onState(loading, playing, err)
                }
            }
        }
        report(true, false, null)
        thread(isDaemon = true) {
            try {
                val ytDlp = findYtDlp() ?: error("yt-dlp not found")
                val ffmpeg = findFfmpeg() ?: error("ffmpeg not found")
                val audio = resolveAudioUrl(ytDlp, song) ?: error("No playable stream")
                if (token != activePlayToken) return@thread

                val isShortPreview = song.ytId.isBlank() && song.previewUrl.isNotBlank()
                val effectiveStart = if (isShortPreview) 0 else startSec.coerceAtLeast(0)
                val fmt = AudioFormat(44100f, 16, 2, true, false)
                val line = AudioSystem.getSourceDataLine(fmt)
                line.open(fmt, 16384)
                line.start()
                activeLine = line

                fun streamFromFfmpeg(proc: Process): Boolean {
                    var started = false
                    val buf = ByteArray(8192)
                    proc.inputStream.use { stream ->
                        while (token == activePlayToken) {
                            val n = stream.read(buf)
                            if (n <= 0) break
                            if (!started) {
                                started = true
                                report(false, true, null)
                            }
                            line.write(buf, 0, n)
                        }
                    }
                    proc.destroyForcibly()
                    return started
                }

                val directCmd = listOf(
                    ffmpeg,
                    "-hide_banner", "-loglevel", "error",
                    "-user_agent", audio.userAgent,
                    "-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "2",
                    "-ss", effectiveStart.toString(),
                    "-t", "25",
                    "-i", audio.url,
                    "-vn",
                    "-af", "afade=t=in:st=0:d=0.25",
                    "-ar", "44100", "-ac", "2",
                    "-f", "s16le", "-acodec", "pcm_s16le", "pipe:1",
                )
                var started = streamFromFfmpeg(
                    ProcessBuilder(directCmd).redirectError(ProcessBuilder.Redirect.DISCARD).start()
                )

                if (!started && token == activePlayToken && song.ytId.isNotBlank()) {
                    synchronized(streamUrlCache) { streamUrlCache.remove(song.ytId) }
                    val ytProc = ProcessBuilder(
                        ytDlp, "-f", "bestaudio", "--no-playlist", "--no-warnings", "-q", "-o", "-",
                        "https://www.youtube.com/watch?v=${song.ytId}",
                    ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
                    val pipeFfProc = ProcessBuilder(
                        ffmpeg,
                        "-hide_banner", "-loglevel", "error",
                        "-i", "pipe:0",
                        "-ss", effectiveStart.toString(),
                        "-t", "25",
                        "-vn",
                        "-af", "afade=t=in:st=0:d=0.25",
                        "-ar", "44100", "-ac", "2",
                        "-f", "s16le", "-acodec", "pcm_s16le", "pipe:1",
                    ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
                    val pump = thread(isDaemon = true) {
                        try {
                            ytProc.inputStream.copyTo(pipeFfProc.outputStream)
                        } catch (_: Exception) {}
                        try { pipeFfProc.outputStream.close() } catch (_: Exception) {}
                    }
                    started = streamFromFfmpeg(pipeFfProc)
                    ytProc.destroyForcibly()
                    pump.join(300)
                }

                if (token == activePlayToken) {
                    line.drain()
                    line.close()
                    activeLine = null
                    report(false, false, if (!started) "Audio stream empty (${song.ytId.ifBlank { song.jioSaavnId }})" else null)
                }
            } catch (e: Exception) {
                try {
                    val logFile = File(System.getProperty("user.home"), ".localised-soundtrack/playback.log")
                    logFile.parentFile?.mkdirs()
                    logFile.appendText("[${java.time.Instant.now()}] ${song.title} (yt=${song.ytId}): ${e.stackTraceToString()}\n")
                } catch (_: Exception) {}
                if (token == activePlayToken) {
                    report(false, false, e.message ?: "Playback error")
                }
            }
        }
    }
}
