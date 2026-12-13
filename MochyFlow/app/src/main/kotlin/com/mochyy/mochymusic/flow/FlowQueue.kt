package com.mochyy.mochymusic.flow

import android.content.Context
import androidx.media3.common.MediaItem
import com.mochyy.mochymusic.constants.HideExplicitKey
import com.mochyy.mochymusic.constants.PauseListenHistoryKey
import com.mochyy.mochymusic.constants.HideVideoSongsKey
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.playback.queues.Queue
import com.mochyy.mochymusic.utils.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class Taste(private val context: Context) {
    private val prefs = context.getSharedPreferences("flow_taste_v1", Context.MODE_PRIVATE)

    fun signal(id: String, artist: String, delta: Int) {
        if (context.dataStore.get(PauseListenHistoryKey, false)) return
        val edit = prefs.edit()
        val keys = listOfNotNull("song:$id", artist.takeIf { it.isNotBlank() }?.let { "artist:$it" })
        for (key in keys) edit.putInt(key, adjustedScore(prefs.getInt(key, 0), delta))
        edit.apply()
    }

    fun clear() = prefs.edit().clear().apply()
    fun scores() = prefs.all.mapValues { it.value as? Int ?: 0 }
}

/** Media3 owns the queue. Re-rank only the unseen pool, never a page under the listener's finger. */
internal class FlowQueue(
    context: Context,
    songs: List<MediaMetadata>,
) : Queue {
    private val app = context.applicationContext
    private val taste = Taste(app)
    private val pool = songs.associateBy { it.id }.toMutableMap()
    private val lock = Mutex()
    private var previousArtist: String? = null
    private var initial: Queue.Status? = null
    @Volatile private var more = pool.isNotEmpty()

    override val preloadItem: MediaMetadata? = null
    override fun hasNextPage() = more
    override suspend fun getInitialStatus() = lock.withLock {
        initial ?: Queue.Status("For You", takePage(), 0).also { initial = it }
    }
    override suspend fun nextPage(): List<MediaItem> = lock.withLock { takePage() }

    private fun takePage(): List<MediaItem> {
        val hideExplicit = app.dataStore.get(HideExplicitKey, false)
        val hideVideo = app.dataStore.get(HideVideoSongsKey, false)
        val hideAi = AiMusicFilter.isOn
        val hidden = NotRecommended.songs
        pool.values.removeAll {
            it.id in hidden || (hideExplicit && it.explicit) || (hideVideo && it.isVideoSong) ||
                (hideAi && AiMusicFilter.looksAi(it))
        }
        val picks = pool.values.map { song ->
            Pick(song.id, song.artists.joinToString { it.name }, song.liked)
        }
        // Mochy pauses the online page loader in offline mode; enqueue the complete local batch.
        val page = rankPage(picks, taste.scores(), previousArtist, limit = if (OfflineMode.isOn) picks.size else 8)
        previousArtist = page.lastOrNull()?.artist
        val items = page.map { pool.remove(it.id)!!.toMediaItem() }
        more = pool.isNotEmpty()
        return items
    }
}
