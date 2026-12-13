package com.mochyy.mochymusic.flow

import org.junit.Test
import kotlin.random.Random

class FlowRankerTest {
    private val pool = (0..24).map { Pick("s$it", "artist${it % 4}", false) }

    @Test fun boundedScores() {
        check(adjustedScore(7, 4) == 8)
        check(adjustedScore(-7, -2) == -8)
    }

    @Test fun emptyAndSingleArtist() {
        check(rankPage(emptyList(), emptyMap(), null).isEmpty())
        val solo = pool.take(3).map { it.copy(artist = "one") }
        check(rankPage(solo + solo, emptyMap(), "one").toSet() == solo.toSet())
    }

    @Test fun diversityAndSize() {
        repeat(100) { seed ->
            val page = rankPage(pool + pool, emptyMap(), "artist0", random = Random(seed))
            check(page.distinctBy { it.id }.size == 8)
            check(page.first().artist != "artist0")
            check(page.zipWithNext().none { (a, b) -> a.artist == b.artist })
        }
    }

    @Test fun skipsAndPositiveSignals() {
        val scores = mapOf("song:s0" to -8, "song:s1" to 8)
        repeat(100) { seed ->
            val page = rankPage(pool, scores, null, random = Random(seed))
            check(page.first().id == "s1")
            check(page.none { it.id == "s0" })
        }
    }

    @Test fun explorationSlot() {
        val mix = pool.mapIndexed { i, it -> it.copy(liked = i < 20) }
        val scores = mix.take(20).associate { "song:${it.id}" to 8 }
        val page = rankPage(mix, scores, null, random = Random(17))
        check(page[0].liked && !page[3].liked && !page[7].liked)
    }
}
