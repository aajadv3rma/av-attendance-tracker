package com.mochyy.mochymusic.flow

import kotlin.random.Random

internal data class Pick(val id: String, val artist: String, val liked: Boolean)

/** Scores stay bounded so that a few skips don't permanently bury an artist. */
internal fun adjustedScore(old: Int, delta: Int) = (old + delta).coerceIn(-8, 8)

internal fun rankPage(
    pool: List<Pick>,
    scores: Map<String, Int>,
    previousArtist: String?,
    limit: Int = 8,
    random: Random = Random.Default,
): List<Pick> {
    val remaining = pool.distinctBy { it.id }.map { pick ->
        val score = (scores["song:${pick.id}"] ?: 0) +
            (scores["artist:${pick.artist}"] ?: 0) * 0.6 +
            (if (pick.liked) 2 else 0) + random.nextDouble(3.0)
        pick to score
    }.toMutableList()
    val result = mutableListOf<Pick>()
    while (remaining.isNotEmpty() && result.size < limit) {
        val last = result.lastOrNull()?.artist ?: previousArtist
        val varied = remaining.filter { it.first.artist != last }.ifEmpty { remaining }
        // Reserve every fourth slot for exploration, avoiding frequently skipped songs.
        val fresh = if (result.size % 4 == 3) varied.filter {
            !it.first.liked && scores["song:${it.first.id}"] == null
        } else emptyList()
        val next = fresh.randomOrNull(random) ?: varied.maxBy { it.second }
        result.add(next.first)
        remaining.remove(next)
    }
    return result
}
