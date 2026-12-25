package com.demonlab.lune.ai

import android.content.Context
import androidx.compose.ui.graphics.Color
import com.demonlab.lune.R
import com.demonlab.lune.ai.model.AiMix
import com.demonlab.lune.ai.model.DayType
import com.demonlab.lune.ai.model.MixCategory
import com.demonlab.lune.ai.model.TimeOfDay
import com.demonlab.lune.ai.storage.AiTelemetryStorage
import com.demonlab.lune.tools.Song
import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

class LuneAiEngine private constructor(private val context: Context) {
    private val storage = AiTelemetryStorage(context)
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e("LuneAiEngine", "Unhandled exception in AI engine coroutine", throwable)
    }
    private val engineScope = CoroutineScope(Dispatchers.Default + SupervisorJob() + exceptionHandler)

    private val _aiMixes = MutableStateFlow<List<AiMix>>(emptyList())
    val aiMixes: StateFlow<List<AiMix>> = _aiMixes.asStateFlow()

    private var lastStartedSongId: Long? = null
    private var lastStartedTimeMs: Long = 0L
    private var previousPlayedSongId: Long? = null

    private class SongFeature(
        val song: Song,
        val artistLower: String,
        val genreLower: String,
        val genreMask: Int,
        val energy: Float,
        val acoustic: Float,
        val affinity: Float,
        val clampedAffinity: Float,
        val transitions: Map<Long, Float>
    )

    private fun genreFamilyMask(genreLower: String): Int {
        if (genreLower.isEmpty()) return 0
        var mask = 0
        if (genreLower in ROCK_FAMILY) mask = mask or 1
        if (genreLower in POP_FAMILY) mask = mask or 2
        if (genreLower in ELECTRONIC_FAMILY) mask = mask or 4
        if (genreLower in URBAN_FAMILY) mask = mask or 8
        if (genreLower in CHILL_FAMILY) mask = mask or 16
        return mask
    }

    private fun buildTransitionProbabilities(interaction: com.demonlab.lune.ai.model.SongInteraction?): Map<Long, Float> {
        val raw = interaction?.nextSongTransitions ?: return emptyMap()
        if (raw.isEmpty()) return emptyMap()
        var total = 0
        for (value in raw.values) {
            total += (value as? Number)?.toInt() ?: 0
        }
        if (total <= 0) return emptyMap()
        val invTotal = 1f / total.toFloat()
        val result = HashMap<Long, Float>(raw.size)
        for ((key, value) in raw) {
            val nextId = key.toLongOrNull() ?: continue
            val count = (value as? Number)?.toInt() ?: continue
            if (count > 0) result[nextId] = count.toFloat() * invTotal
        }
        return result
    }

    private fun buildFeatures(songs: List<Song>): Array<SongFeature> {
        val now = System.currentTimeMillis()
        val currentTime = TimeOfDay.current()
        val isWeekend = DayType.current() == DayType.WEEKEND
        val locale = Locale.ROOT
        return Array(songs.size) { i ->
            val song = songs[i]
            val interaction = storage.peekInteraction(song.id)
            val affinity = interaction?.calculateDynamicScore(now, currentTime, isWeekend) ?: DEFAULT_AFFINITY
            val profile = profileSong(song)
            val genreLower = song.genre?.trim()?.lowercase(locale).orEmpty()
            SongFeature(
                song = song,
                artistLower = song.artist.lowercase(locale),
                genreLower = genreLower,
                genreMask = genreFamilyMask(genreLower),
                energy = profile.energyScore,
                acoustic = profile.acousticScore,
                affinity = affinity,
                clampedAffinity = (affinity / 45f).coerceIn(0f, 0.44f),
                transitions = buildTransitionProbabilities(interaction)
            )
        }
    }

    private fun computeSimilarity(a: SongFeature, b: SongFeature): Float {
        if (a.song.id == b.song.id) return 1.0f

        var similarity = 0.0f
        if (a.artistLower == b.artistLower) {
            similarity += 0.42f
        }
        if (a.genreLower.isNotEmpty() && b.genreLower.isNotEmpty()) {
            if (a.genreLower == b.genreLower) {
                similarity += 0.35f
            } else if ((a.genreMask and b.genreMask) != 0) {
                similarity += 0.22f
            }
        }
        val energyDelta = abs(a.energy - b.energy)
        val acousticDelta = abs(a.acoustic - b.acoustic)
        val profileHarmony = 1.0f - ((energyDelta * 0.6f) + (acousticDelta * 0.4f))
        similarity += (profileHarmony * 0.23f).coerceIn(0f, 0.23f)

        if (a.transitions.isNotEmpty()) {
            val transitionWeight = a.transitions[b.song.id] ?: 0f
            if (transitionWeight > 0f) {
                similarity += (transitionWeight * 0.20f).coerceIn(0f, 0.20f)
            }
        }
        return similarity.coerceIn(0f, 1f)
    }

    companion object {
        private const val DEFAULT_AFFINITY = 10.0f
        private const val SMART_SHUFFLE_SAMPLE_LIMIT = 512
        private const val DISCOVERY_FAMILIAR_SAMPLE_LIMIT = 64

        private val ROCK_FAMILY = setOf("rock", "alternative", "indie", "metal", "punk", "grunge", "hard rock")
        private val POP_FAMILY = setOf("pop", "dance", "electropop", "synthpop", "indie pop", "disco")
        private val ELECTRONIC_FAMILY = setOf("electronic", "edm", "house", "techno", "synthwave", "ambient", "trance")
        private val URBAN_FAMILY = setOf("hip hop", "rap", "trap", "r&b", "soul", "reggaeton", "urban")
        private val CHILL_FAMILY = setOf("acoustic", "folk", "classical", "instrumental", "ambient", "lo-fi", "chill", "jazz")

        @Volatile
        private var INSTANCE: LuneAiEngine? = null

        fun getInstance(context: Context): LuneAiEngine {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: LuneAiEngine(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    fun resetLearning() {
        storage.clearAll()
        _aiMixes.value = emptyList()
        lastStartedSongId = null
        lastStartedTimeMs = 0L
        previousPlayedSongId = null
    }

    // ─────────────────────────────────────────────────────────────
    // 1. TELEMETRY & HABIT LEARNING
    // ─────────────────────────────────────────────────────────────

    fun onSongStarted(song: Song) {
        try {
            val now = System.currentTimeMillis()
            val timeOfDay = TimeOfDay.current()
            val isWeekend = DayType.current() == DayType.WEEKEND

            // Record Markov transition from previous track if applicable
            previousPlayedSongId?.let { prevId ->
                if (prevId != song.id && (now - lastStartedTimeMs > 40_000L)) {
                    storage.recordInteraction(prevId) { prevInteraction ->
                        prevInteraction.recordTransitionTo(song.id)
                    }
                }
            }

            // Check for immediate repeat loop
            val isReplay = lastStartedSongId == song.id && (now - lastStartedTimeMs < 35_000L)
            previousPlayedSongId = lastStartedSongId
            lastStartedSongId = song.id
            lastStartedTimeMs = now

            storage.recordInteraction(song.id) { interaction ->
                interaction.playCount++
                interaction.lastPlayedTimestamp = now
                if (isReplay) {
                    interaction.repeatCount++
                }
                if (isWeekend) {
                    interaction.weekendPlays++
                } else {
                    interaction.weekdayPlays++
                }
                when (timeOfDay) {
                    TimeOfDay.MORNING -> interaction.morningPlays++
                    TimeOfDay.AFTERNOON -> interaction.afternoonPlays++
                    TimeOfDay.EVENING -> interaction.eveningPlays++
                    TimeOfDay.NIGHT -> interaction.nightPlays++
                }
                // Reset consecutive skips on clean start
                if (interaction.consecutiveSkips > 0) {
                    interaction.consecutiveSkips = 0
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("LuneAiEngine", "Error onSongStarted: ${e.message}", e)
        }
    }

    fun onSongCompleted(song: Song) {
        try {
            storage.recordInteraction(song.id) { interaction ->
                interaction.fullCompletions++
                interaction.consecutiveSkips = 0
            }
        } catch (e: Exception) {
            android.util.Log.e("LuneAiEngine", "Error onSongCompleted: ${e.message}", e)
        }
    }

    fun onSongSkipped(song: Song, playedSeconds: Long, totalDurationSeconds: Long) {
        try {
            val isFastSkip = playedSeconds < 20 || (totalDurationSeconds > 0 && (playedSeconds.toFloat() / totalDurationSeconds.toFloat()) < 0.15f)
            if (isFastSkip) {
                storage.recordInteraction(song.id) { interaction ->
                    interaction.fastSkips++
                    interaction.consecutiveSkips++
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("LuneAiEngine", "Error onSongSkipped: ${e.message}", e)
        }
    }

    fun onSongFavoriteToggled(song: Song, isFavorite: Boolean) {
        try {
            storage.recordInteraction(song.id) { interaction ->
                interaction.isFavorite = isFavorite
            }
        } catch (e: Exception) {
            android.util.Log.e("LuneAiEngine", "Error onSongFavoriteToggled: ${e.message}", e)
        }
    }

    fun onSongAddedToPlaylist(songId: Long) {
        try {
            storage.recordInteraction(songId) { interaction ->
                interaction.playlistAddCount++
            }
        } catch (e: Exception) {
            android.util.Log.e("LuneAiEngine", "Error onSongAddedToPlaylist: ${e.message}", e)
        }
    }

    fun getSongAffinity(songId: Long): Float {
        return try {
            val interaction = storage.peekInteraction(songId) ?: return DEFAULT_AFFINITY
            val now = System.currentTimeMillis()
            val currentTime = TimeOfDay.current()
            val isWeekend = DayType.current() == DayType.WEEKEND
            interaction.calculateDynamicScore(now, currentTime, isWeekend)
        } catch (e: Exception) {
            android.util.Log.e("LuneAiEngine", "Error calculating song affinity: ${e.message}", e)
            1.0f
        }
    }

    // ─────────────────────────────────────────────────────────────
    // 2. MUSICAL HEURISTICS & ACOUSTIC PROFILING
    // ─────────────────────────────────────────────────────────────

    data class AudioProfile(
        val energyScore: Float,       // 0.0 (calm/chill) to 1.0 (energetic/fast)
        val acousticScore: Float,     // 0.0 (electronic/produced) to 1.0 (raw acoustic)
        val isLiveOrAcoustic: Boolean,
        val isFocusFriendly: Boolean
    )

    fun profileSong(song: Song): AudioProfile {
        val titleLower = song.title.lowercase(Locale.getDefault())
        val genreLower = (song.genre ?: "").lowercase(Locale.getDefault())

        var energy = 0.50f
        var acoustic = 0.30f
        var isLiveOrAcoustic = false

        // Acoustic / Live heuristics
        if (titleLower.contains("acoustic") || titleLower.contains("acústic") || 
            titleLower.contains("unplugged") || titleLower.contains("piano version") ||
            genreLower.contains("acoustic") || genreLower.contains("folk")) {
            acoustic += 0.50f
            energy -= 0.25f
            isLiveOrAcoustic = true
        }

        if (titleLower.contains("live") || titleLower.contains("en vivo") || 
            titleLower.contains("en directo") || titleLower.contains("session")) {
            isLiveOrAcoustic = true
        }

        // High Energy heuristics
        if (titleLower.contains("remix") || titleLower.contains("extended") || 
            titleLower.contains("club") || titleLower.contains("speed up") ||
            genreLower.contains("rock") || genreLower.contains("metal") ||
            genreLower.contains("dance") || genreLower.contains("edm") ||
            genreLower.contains("electronic") || genreLower.contains("trap") ||
            genreLower.contains("hardcore")) {
            energy += 0.35f
            acoustic -= 0.20f
        }

        // Low Energy / Chill heuristics
        if (titleLower.contains("lofi") || titleLower.contains("lo-fi") ||
            titleLower.contains("slowed") || titleLower.contains("ambient") ||
            titleLower.contains("instrumental") || genreLower.contains("ambient") ||
            genreLower.contains("classical") || genreLower.contains("jazz") ||
            genreLower.contains("chill")) {
            energy -= 0.30f
            acoustic += 0.25f
        }

        // Duration dynamics
        if (song.duration > 300_000L) { // > 5 min usually more progressive/chill
            energy -= 0.08f
        } else if (song.duration in 120_000L..210_000L) { // 2-3.5 min usually high tempo radio hits
            energy += 0.08f
        }

        energy = energy.coerceIn(0.05f, 0.98f)
        acoustic = acoustic.coerceIn(0.05f, 0.98f)

        val isFocus = acoustic > 0.40f || energy in 0.20f..0.55f || titleLower.contains("instrumental") || titleLower.contains("lo-fi")

        return AudioProfile(
            energyScore = energy,
            acousticScore = acoustic,
            isLiveOrAcoustic = isLiveOrAcoustic,
            isFocusFriendly = isFocus
        )
    }

    private fun computeSongSimilarity(a: Song, b: Song): Float {
        if (a.id == b.id) return 1.0f

        var similarity = 0.0f

        // Same artist bonus
        if (a.artist.equals(b.artist, ignoreCase = true)) {
            similarity += 0.42f
        }

        // Same or compatible genre bonus
        val genreA = a.genre?.trim()?.lowercase(Locale.getDefault())
        val genreB = b.genre?.trim()?.lowercase(Locale.getDefault())
        if (!genreA.isNullOrEmpty() && !genreB.isNullOrEmpty()) {
            if (genreA == genreB) {
                similarity += 0.35f
            } else if (isCompatibleGenre(genreA, genreB)) {
                similarity += 0.22f
            }
        }

        // Audio profile harmonic distance
        val profileA = profileSong(a)
        val profileB = profileSong(b)
        val energyDelta = abs(profileA.energyScore - profileB.energyScore)
        val acousticDelta = abs(profileA.acousticScore - profileB.acousticScore)
        val profileHarmony = 1.0f - ((energyDelta * 0.6f) + (acousticDelta * 0.4f))
        similarity += (profileHarmony * 0.23f).coerceIn(0f, 0.23f)

        // Markov transition learned bonus
        val transitionWeight = storage.getInteraction(a.id).getTransitionProbabilityTo(b.id)
        if (transitionWeight > 0f) {
            similarity += (transitionWeight * 0.20f).coerceIn(0f, 0.20f)
        }

        return similarity.coerceIn(0f, 1f)
    }

    private fun isCompatibleGenre(g1: String, g2: String): Boolean {
        val rockFamily = setOf("rock", "alternative", "indie", "metal", "punk", "grunge", "hard rock")
        val popFamily = setOf("pop", "dance", "electropop", "synthpop", "indie pop", "disco")
        val electronicFamily = setOf("electronic", "edm", "house", "techno", "synthwave", "ambient", "trance")
        val urbanFamily = setOf("hip hop", "rap", "trap", "r&b", "soul", "reggaeton", "urban")
        val chillFamily = setOf("acoustic", "folk", "classical", "instrumental", "ambient", "lo-fi", "chill", "jazz")

        return (g1 in rockFamily && g2 in rockFamily) ||
               (g1 in popFamily && g2 in popFamily) ||
               (g1 in electronicFamily && g2 in electronicFamily) ||
               (g1 in urbanFamily && g2 in urbanFamily) ||
               (g1 in chillFamily && g2 in chillFamily)
    }

    // ─────────────────────────────────────────────────────────────
    // 3. SMART SHUFFLE (HARMONIC FLOW REORDERING)
    // ─────────────────────────────────────────────────────────────

    fun generateSmartShuffle(
        songs: List<Song>,
        startingSong: Song? = null,
        randomizeSeed: Boolean = false,
        excludeSeedId: Long? = null
    ): List<Song> {
        val uniqueSongs = songs.distinctBy { it.id }
        val count = uniqueSongs.size
        if (count <= 1) return uniqueSongs
        if (count == 2) {
            return if (excludeSeedId != null && uniqueSongs[0].id == excludeSeedId) {
                listOf(uniqueSongs[1], uniqueSongs[0])
            } else if (startingSong != null && uniqueSongs[1].id == startingSong.id) {
                listOf(uniqueSongs[1], uniqueSongs[0])
            } else {
                uniqueSongs
            }
        }

        val features = buildFeatures(uniqueSongs)
        val remaining = IntArray(count) { it }
        var remainingCount = count
        val random = Random.Default

        val seedPos = startingSong?.let { s ->
            var found = -1
            for (i in 0 until remainingCount) {
                if (features[i].song.id == s.id) {
                    found = i
                    break
                }
            }
            found
        }?.takeIf { it >= 0 } ?: if (randomizeSeed) {
            val excludedPos = excludeSeedId?.let { exId ->
                var found = -1
                for (i in 0 until remainingCount) {
                    if (features[i].song.id == exId) {
                        found = i
                        break
                    }
                }
                found
            } ?: -1
            if (excludedPos >= 0 && remainingCount > 1) {
                val pick = random.nextInt(remainingCount - 1)
                if (pick >= excludedPos) pick + 1 else pick
            } else {
                random.nextInt(remainingCount)
            }
        } else {
            var bestPos = 0
            var bestAffinity = features[0].affinity
            for (i in 1 until remainingCount) {
                val aff = features[i].affinity
                if (aff > bestAffinity) {
                    bestAffinity = aff
                    bestPos = i
                }
            }
            bestPos
        }

        val result = ArrayList<Song>(count)
        var current = features[remaining[seedPos]]
        result.add(current.song)
        remainingCount--
        remaining[seedPos] = remaining[remainingCount]

        val noiseRange = if (randomizeSeed) 0.15f else 0.08f

        while (remainingCount > 0) {
            // Keep only the top 3 scored candidates in a single pass instead of sorting.
            // For very large libraries, evaluate a bounded random slice per step.
            var bestPos0 = -1; var bestScore0 = Float.NEGATIVE_INFINITY
            var bestPos1 = -1; var bestScore1 = Float.NEGATIVE_INFINITY
            var bestPos2 = -1; var bestScore2 = Float.NEGATIVE_INFINITY

            val evaluateAll = remainingCount <= SMART_SHUFFLE_SAMPLE_LIMIT
            val iterations = if (evaluateAll) remainingCount else SMART_SHUFFLE_SAMPLE_LIMIT
            val step = if (evaluateAll) 1 else (remainingCount / SMART_SHUFFLE_SAMPLE_LIMIT).coerceAtLeast(1)
            val startOffset = if (evaluateAll) 0 else random.nextInt(remainingCount)

            for (iter in 0 until iterations) {
                val pos = if (evaluateAll) iter else (startOffset + iter * step) % remainingCount
                val candidate = features[remaining[pos]]
                val similarity = computeSimilarity(current, candidate)
                val sameArtistPenalty = if (candidate.artistLower == current.artistLower) -0.35f else 0f
                val score = (similarity * 0.48f) + candidate.clampedAffinity + sameArtistPenalty + (random.nextFloat() * noiseRange)

                if (score > bestScore0) {
                    bestScore2 = bestScore1; bestPos2 = bestPos1
                    bestScore1 = bestScore0; bestPos1 = bestPos0
                    bestScore0 = score; bestPos0 = pos
                } else if (score > bestScore1) {
                    bestScore2 = bestScore1; bestPos2 = bestPos1
                    bestScore1 = score; bestPos1 = pos
                } else if (score > bestScore2) {
                    bestScore2 = score; bestPos2 = pos
                }
            }

            val topCount = when {
                bestPos2 >= 0 -> 3
                bestPos1 >= 0 -> 2
                else -> 1
            }
            val selectedPos = when (random.nextInt(topCount)) {
                0 -> bestPos0
                1 -> bestPos1
                else -> bestPos2
            }

            current = features[remaining[selectedPos]]
            result.add(current.song)
            remainingCount--
            remaining[selectedPos] = remaining[remainingCount]
        }

        return result
    }

    // ─────────────────────────────────────────────────────────────
    // 4. DISCOVERY MODE GENERATION (EXPLORING UNHEARD GEMS)
    // ─────────────────────────────────────────────────────────────

    fun generateDiscoveryQueue(allSongs: List<Song>, seedSong: Song? = null): List<Song> {
        if (allSongs.isEmpty()) return emptyList()

        val uniqueSongs = allSongs.distinctBy { it.id }
        val features = buildFeatures(uniqueSongs)

        // Partition songs into favorites/familiar vs unexplored
        val familiar = ArrayList<SongFeature>()
        val familiarIds = HashSet<Long>()
        val unexplored = ArrayList<SongFeature>()
        for (feature in features) {
            if (feature.affinity >= 12f) {
                familiar.add(feature)
                familiarIds.add(feature.song.id)
            }
            val interaction = storage.peekInteraction(feature.song.id)
            if (interaction == null || (interaction.playCount <= 1 && !interaction.isFavorite)) {
                unexplored.add(feature)
            }
        }

        if (unexplored.isEmpty()) {
            return generateSmartShuffle(uniqueSongs, seedSong)
        }

        val seed = seedSong?.let { s -> features.find { it.song.id == s.id } }
            ?: familiar.maxByOrNull { it.affinity }
            ?: features.first()

        val addedIds = HashSet<Long>(features.size)
        addedIds.add(seed.song.id)
        val result = ArrayList<Song>(features.size)
        result.add(seed.song)

        // Compare unexplored tracks against the strongest familiar tracks to avoid O(N^2) blowups
        val familiarReference = if (familiar.size > DISCOVERY_FAMILIAR_SAMPLE_LIMIT) {
            familiar.sortedByDescending { it.affinity }.take(DISCOVERY_FAMILIAR_SAMPLE_LIMIT)
        } else {
            familiar
        }

        val unexploredPool = unexplored
            .filter { it.song.id !in addedIds && it.song.id !in familiarIds }
            .map { candidate ->
                var maxSim = if (familiarReference.isEmpty()) 0.3f else Float.NEGATIVE_INFINITY
                for (fav in familiarReference) {
                    val sim = computeSimilarity(fav, candidate)
                    if (sim > maxSim) maxSim = sim
                }
                candidate to maxSim
            }
            .sortedByDescending { it.second }
            .map { it.first }

        val familiarPool = familiar.filterTo(ArrayList(familiar.size)) { it.song.id !in addedIds }
        var unexploredCursor = 0
        var lastFeature = seed

        // Interleave: 2 familiar tracks -> 1 high-confidence discovery track
        var flip = 0
        while (familiarPool.isNotEmpty() || unexploredCursor < unexploredPool.size) {
            if (flip % 3 == 2 && unexploredCursor < unexploredPool.size) {
                val nextDisc = unexploredPool[unexploredCursor++]
                if (addedIds.add(nextDisc.song.id)) {
                    result.add(nextDisc.song)
                    lastFeature = nextDisc
                }
            } else if (familiarPool.isNotEmpty()) {
                var bestIdx = 0
                var bestSim = computeSimilarity(lastFeature, familiarPool[0])
                for (i in 1 until familiarPool.size) {
                    val sim = computeSimilarity(lastFeature, familiarPool[i])
                    if (sim > bestSim) {
                        bestSim = sim
                        bestIdx = i
                    }
                }
                val nextFam = familiarPool[bestIdx]
                val lastIdx = familiarPool.lastIndex
                familiarPool[bestIdx] = familiarPool[lastIdx]
                familiarPool.removeAt(lastIdx)
                if (addedIds.add(nextFam.song.id)) {
                    result.add(nextFam.song)
                    lastFeature = nextFam
                }
            } else if (unexploredCursor < unexploredPool.size) {
                val nextDisc = unexploredPool[unexploredCursor++]
                if (addedIds.add(nextDisc.song.id)) {
                    result.add(nextDisc.song)
                    lastFeature = nextDisc
                }
            }
            flip++
        }

        return result
    }

    // ─────────────────────────────────────────────────────────────
    // 5. SMART NEXT PREDICTION (FOR AUTO-PLAY & INFINITE RADIO)
    // ─────────────────────────────────────────────────────────────

    fun predictNextSong(currentSong: Song, history: List<Song>, pool: List<Song>): Song? {
        val eligible = pool.filter { candidate ->
            candidate.id != currentSong.id && history.none { it.id == candidate.id }
        }
        if (eligible.isEmpty()) return pool.filter { it.id != currentSong.id }.randomOrNull()

        val recentArtists = history.takeLast(3).map { it.artist.lowercase(Locale.getDefault()) }

        return eligible.maxByOrNull { candidate ->
            val similarity = computeSongSimilarity(currentSong, candidate)
            val affinity = getSongAffinity(candidate.id)
            val isRecentArtist = candidate.artist.lowercase(Locale.getDefault()) in recentArtists
            val artistPenalty = if (isRecentArtist) -0.45f else 0f
            val markovBonus = storage.getInteraction(currentSong.id).getTransitionProbabilityTo(candidate.id) * 0.30f

            (similarity * 0.45f) + ((affinity / 40f).coerceIn(0f, 0.40f)) + artistPenalty + markovBonus
        }
    }

    // ─────────────────────────────────────────────────────────────
    // 6. DEEP AI MIX GENERATION (EXPANDED DIVERSITY)
    // ─────────────────────────────────────────────────────────────

    fun refreshMixes(allSongs: List<Song>) {
        if (allSongs.isEmpty()) return

        engineScope.launch {
            try {
                val generated = mutableListOf<AiMix>()
                val currentTime = TimeOfDay.current()
                val dayType = DayType.current()
                val isWeekend = dayType == DayType.WEEKEND

                // 1. Daily AI Flow (Mix del Día)
                val dailySongs = allSongs
                .sortedByDescending { getSongAffinity(it.id) }
                .take(32)
            if (dailySongs.size >= 4) {
                generated.add(
                    AiMix(
                        id = "ai_daily_flow",
                        title = context.getString(R.string.ai_mix_daily_title),
                        subtitle = context.getString(R.string.ai_mix_daily_sub),
                        category = MixCategory.DAILY_FLOW,
                        songs = generateSmartShuffle(dailySongs),
                        gradientColors = listOf(Color(0xFF6366F1), Color(0xFF8B5CF6), Color(0xFFEC4899)),
                        iconName = "auto_awesome",
                        description = "Generado combinando afinidad en tiempo real, hábitos horarios y transiciones armónicas."
                    )
                )
            }

            // 2. Modo Descubrimiento (Deep Discovery Mix)
            val discoverySongs = generateDiscoveryQueue(allSongs).take(28)
            if (discoverySongs.size >= 4) {
                generated.add(
                    AiMix(
                        id = "ai_discovery_flow",
                        title = context.getString(R.string.ai_mix_discovery_title),
                        subtitle = context.getString(R.string.ai_mix_discovery_sub),
                        category = MixCategory.DISCOVERY,
                        songs = discoverySongs,
                        gradientColors = listOf(Color(0xFF0D9488), Color(0xFF059669), Color(0xFF10B981)),
                        iconName = "explore",
                        description = "Explora canciones de tu biblioteca con alta compatibilidad matemática con tus gustos."
                    )
                )
            }

            // 3. Energy Boost (Ritmo y Cardio)
            val filteredEnergy = allSongs.filter { song ->
                val profile = profileSong(song)
                profile.energyScore > 0.62f || (song.duration < 230_000L && getSongAffinity(song.id) > 8f)
            }.sortedByDescending { getSongAffinity(it.id) }.take(25)

            val energySongs = if (filteredEnergy.size < 15 && allSongs.size >= 4) {
                val existingIds = filteredEnergy.map { it.id }.toSet()
                val additional = allSongs.filter { it.id !in existingIds }
                    .sortedByDescending { profileSong(it).energyScore }
                    .take(25 - filteredEnergy.size)
                filteredEnergy + additional
            } else {
                filteredEnergy
            }

            if (energySongs.size >= 4) {
                generated.add(
                    AiMix(
                        id = "ai_energy_boost",
                        title = context.getString(R.string.ai_mix_energy_title),
                        subtitle = context.getString(R.string.ai_mix_energy_sub),
                        category = MixCategory.ENERGY,
                        songs = generateSmartShuffle(energySongs),
                        gradientColors = listOf(Color(0xFFF97316), Color(0xFFEF4444), Color(0xFFEC4899)),
                        iconName = "bolt",
                        description = "Selección de canciones con pulsos vivos y tempos energéticos según tu biblioteca."
                    )
                )
            }

            // 4. Chill & Focus / Relajación
            val filteredChill = allSongs.filter { song ->
                val profile = profileSong(song)
                profile.energyScore < 0.45f || profile.isFocusFriendly
            }.sortedByDescending { getSongAffinity(it.id) }.take(25)

            val chillSongs = if (filteredChill.size < 15 && allSongs.size >= 4) {
                val existingIds = filteredChill.map { it.id }.toSet()
                val additional = allSongs.filter { it.id !in existingIds }
                    .sortedBy { profileSong(it).energyScore }
                    .take(25 - filteredChill.size)
                filteredChill + additional
            } else {
                filteredChill
            }

            if (chillSongs.size >= 4) {
                generated.add(
                    AiMix(
                        id = "ai_chill_flow",
                        title = context.getString(R.string.ai_mix_chill_title),
                        subtitle = context.getString(R.string.ai_mix_chill_sub),
                        category = MixCategory.CHILL,
                        songs = generateSmartShuffle(chillSongs),
                        gradientColors = listOf(Color(0xFF06B6D4), Color(0xFF3B82F6), Color(0xFF6366F1)),
                        iconName = "spa",
                        description = "Sonidos acústicos y texturas pausadas para momentos de tranquilidad."
                    )
                )
            }

            // 5. Contexto Temporal & Fin de Semana
            val timeName = when {
                isWeekend -> context.getString(R.string.ai_mix_weekend_title)
                currentTime == TimeOfDay.MORNING -> context.getString(R.string.ai_mix_morning_title)
                currentTime == TimeOfDay.AFTERNOON -> context.getString(R.string.ai_mix_afternoon_title)
                currentTime == TimeOfDay.EVENING -> context.getString(R.string.ai_mix_evening_title)
                else -> context.getString(R.string.ai_mix_night_title)
            }
            val timeSub = when {
                isWeekend -> context.getString(R.string.ai_mix_weekend_sub)
                currentTime == TimeOfDay.MORNING -> context.getString(R.string.ai_mix_morning_sub)
                currentTime == TimeOfDay.AFTERNOON -> context.getString(R.string.ai_mix_afternoon_sub)
                currentTime == TimeOfDay.EVENING -> context.getString(R.string.ai_mix_evening_sub)
                else -> context.getString(R.string.ai_mix_night_sub)
            }
            val timeGradients = when (currentTime) {
                TimeOfDay.MORNING -> listOf(Color(0xFFF59E0B), Color(0xFF10B981), Color(0xFF06B6D4))
                TimeOfDay.AFTERNOON -> listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6), Color(0xFF06B6D4))
                TimeOfDay.EVENING -> listOf(Color(0xFFF97316), Color(0xFF8B5CF6), Color(0xFF4F46E5))
                TimeOfDay.NIGHT -> listOf(Color(0xFF1E1B4B), Color(0xFF312E81), Color(0xFF4C1D95))
            }

            val timeSongs = allSongs.sortedByDescending { song ->
                val interaction = storage.getInteraction(song.id)
                interaction.calculateDynamicScore(System.currentTimeMillis(), currentTime, isWeekend)
            }.take(25)

            if (timeSongs.size >= 4) {
                generated.add(
                    AiMix(
                        id = "ai_time_mix",
                        title = timeName,
                        subtitle = timeSub,
                        category = MixCategory.TIME_OF_DAY,
                        songs = generateSmartShuffle(timeSongs),
                        gradientColors = timeGradients,
                        iconName = if (currentTime == TimeOfDay.NIGHT) "bedtime" else "wb_sunny",
                        description = "Adaptado al contexto horario actual con base en tus hábitos pasados."
                    )
                )
            }

            // 6. Joyas Olvidadas (Forgotten Gems)
            val now = System.currentTimeMillis()
            val twoWeeksAgo = now - (14L * 24L * 60L * 60L * 1000L)
            val forgottenSongs = allSongs.filter { song ->
                val interaction = storage.getInteraction(song.id)
                (interaction.isFavorite || interaction.playCount >= 3) &&
                (interaction.lastPlayedTimestamp in 1..twoWeeksAgo || interaction.lastPlayedTimestamp == 0L)
            }.shuffled().take(22)

            if (forgottenSongs.size >= 4) {
                generated.add(
                    AiMix(
                        id = "ai_forgotten_gems",
                        title = context.getString(R.string.ai_mix_forgotten_title),
                        subtitle = context.getString(R.string.ai_mix_forgotten_sub),
                        category = MixCategory.FORGOTTEN_GEMS,
                        songs = forgottenSongs,
                        gradientColors = listOf(Color(0xFF10B981), Color(0xFF059669), Color(0xFF047857)),
                        iconName = "history",
                        description = "Redescubre temas con alta puntuación en tu historial que han quedado atrás."
                    )
                )
            }

            // 7. Sesiones Acústicas / En Directo (si existen en la biblioteca)
            val acousticLiveSongs = allSongs.filter { profileSong(it).isLiveOrAcoustic }
            if (acousticLiveSongs.size >= 4) {
                generated.add(
                    AiMix(
                        id = "ai_acoustic_live",
                        title = context.getString(R.string.ai_mix_acoustic_title),
                        subtitle = context.getString(R.string.ai_mix_acoustic_sub),
                        category = MixCategory.ACOUSTIC_LIVE,
                        songs = generateSmartShuffle(acousticLiveSongs),
                        gradientColors = listOf(Color(0xFFD97706), Color(0xFFB45309), Color(0xFF78350F)),
                        iconName = "mic_external_on",
                        description = "Detección inteligente de pistas acústicas y grabaciones en vivo."
                    )
                )
            }

            // 8. Radio de Artista Destacado (Top Artist Spotlight)
            val topArtist = allSongs
                .groupBy { it.artist }
                .filter { it.key.isNotBlank() && it.value.size >= 2 }
                .maxByOrNull { entry ->
                    entry.value.sumOf { getSongAffinity(it.id).toDouble() }
                }

            if (topArtist != null) {
                val artistSongs = topArtist.value
                val kindredSongs = allSongs.filter { it.artist != topArtist.key && computeSongSimilarity(artistSongs.first(), it) > 0.40f }
                val spotlightPool = (artistSongs + kindredSongs.take(15)).distinctBy { it.id }

                if (spotlightPool.size >= 4) {
                    generated.add(
                        AiMix(
                            id = "ai_artist_${topArtist.key.hashCode()}",
                            title = context.getString(R.string.ai_mix_artist_radio_title, topArtist.key),
                            subtitle = context.getString(R.string.ai_mix_artist_radio_sub, topArtist.key),
                            category = MixCategory.ARTIST_SPOTLIGHT,
                            songs = generateSmartShuffle(spotlightPool),
                            gradientColors = listOf(Color(0xFFE11D48), Color(0xFFBE123C), Color(0xFF881337)),
                            iconName = "person",
                            description = "Sesión continua generada en torno a uno de tus artistas con mayor afinidad."
                        )
                    )
                }
            }

            _aiMixes.value = generated
            } catch (e: Exception) {
                Log.e("LuneAiEngine", "Error refreshing AI mixes: ${e.message}", e)
            }
        }
    }
}
