package com.mochyy.mochymusic.flow

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.saveable.rememberSaveable
import android.net.ConnectivityManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import com.mochyy.mochymusic.constants.CanvasThumbnailAnimationKey
import com.mochyy.mochymusic.constants.CanvasWifiOnlyKey
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.ui.player.CanvasArtworkPlayer
import com.mochyy.mochymusic.ui.player.findCanvasCached
import com.mochyy.mochymusic.ui.player.models.QueueItemData
import com.mochyy.mochymusic.utils.OfflineMode
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.delay

@Composable
internal fun Vibe(item: QueueItemData, playing: Boolean, personalClip: String?) {
    if (personalClip != null) {
        CanvasArtworkPlayer(personalClip, null, playing, Modifier.fillMaxSize())
        return
    }
    val context = LocalContext.current
    val enabled by rememberPreference(CanvasThumbnailAnimationKey, true)
    val wifiOnly by rememberPreference(CanvasWifiOnlyKey, true)
    if (!enabled || OfflineMode.isOn) return
    val url by produceState<String?>(null, item.mediaId, wifiOnly) {
        value = null
        if (wifiOnly && context.getSystemService<ConnectivityManager>()?.isActiveNetworkMetered == true) return@produceState
        delay(600)
        value = findCanvasCached(context, item.mediaId, item.title, item.artist,
            item.duration.takeIf { it > 0 }?.let { (it / 1000).toInt() })?.preferredAnimationUrl
    }
    CanvasArtworkPlayer(url, null, playing, Modifier.fillMaxSize())
}

/** A private, seekable notebook, not a simulated public comment service. */
@Composable
internal fun Moments(item: QueueItemData, connection: PlayerConnection, dismiss: () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("flow_moments", Context.MODE_PRIVATE)
    val key = item.mediaId
    var notes by remember(key) { mutableStateOf(prefs.getStringSet(key, null).orEmpty().toSet()) }
    var draft by remember(key) { mutableStateOf("") }
    fun save(next: Set<String>) {
        notes = next
        prefs.edit().putStringSet(key, next).apply()
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text("My moments") }, text = {
        Column {
            Text("Private notes on this device. Tap a time to play from there.")
            LazyColumn(Modifier.heightIn(max = 220.dp)) {
                items(notes.sortedBy { it.substringBefore(':').toLong() }) { note ->
                    val time = note.substringBefore(':').toLong()
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                        Text("%d:%02d".format(time / 60000, time / 1000 % 60),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { connection.seekTo(time); dismiss() })
                        Text(note.substringAfter(':'), Modifier.weight(1f).padding(horizontal = 10.dp))
                        Text("Delete", Modifier.clickable { save(notes - note) })
                    }
                }
            }
            OutlinedTextField(value = draft, onValueChange = { draft = it.take(240) }, maxLines = 3,
                label = { Text("Add a thought at this moment") })
        }
    }, confirmButton = {
        TextButton(enabled = draft.isNotBlank(), onClick = {
            save(notes + "${connection.effectivePositionMs.coerceAtLeast(0)}:${draft.trim()}")
            draft = ""
        }) { Text("Save") }
    }, dismissButton = { TextButton(onClick = dismiss) { Text("Done") } })
}

@Composable
internal fun QueueDialog(
    queue: com.mochyy.mochymusic.ui.player.models.QueueState,
    connection: PlayerConnection,
    dismiss: () -> Unit,
) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(queue.title.ifBlank { "Play queue" }) }, text = {
        LazyColumn(state = androidx.compose.foundation.lazy.rememberLazyListState(queue.currentIndex),
            modifier = Modifier.heightIn(max = 420.dp)) {
            items(queue.items) { track ->
                Column(Modifier.fillMaxWidth().clickable {
                    connection.playQueueItem(track.uid)
                    dismiss()
                }.padding(vertical = 10.dp)) {
                    val active = track.uid == queue.items[queue.currentIndex].uid
                    Text(track.title, color = if (active) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                    Text(track.artist, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text("Done") } })
}


/** Keep the picker registered outside the pager so an automatic track change cannot misassign a clip. */
@Composable
internal fun rememberClipPicker(onChange: () -> Unit): (String) -> Unit {
    val context = LocalContext.current
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val song = target
        target = null
        if (uri != null && song != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.getSharedPreferences("flow_clips", Context.MODE_PRIVATE).edit()
                    .putString(song, uri.toString()).apply()
                onChange()
            } catch (_: SecurityException) {
                Toast.makeText(context, "Choose a video saved on this device", Toast.LENGTH_LONG).show()
            }
        }
    }
    return { id -> target = id; picker.launch(arrayOf("video/mp4", "video/webm")) }
}
