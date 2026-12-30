package app.musik

import android.Manifest
import android.content.ComponentName
import android.content.ContentUris
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

private data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val uri: Uri,
    val durationMs: Long
)

class MainActivity : ComponentActivity() {
    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val tracks = mutableStateListOf<Track>()
    private var currentTrackId = mutableStateOf<Long?>(null)
    private var isPlaying = mutableStateOf(false)
    private var status = mutableStateOf("Connecting to the playback service…")

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying.value = playing
        }
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) loadTracks()
            else status.value = "Audio permission was not granted."
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val token = SessionToken(this, ComponentName(this, MusikPlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        controllerFuture?.addListener({
            runCatching { controllerFuture?.get() }.onSuccess { connected ->
                if (connected != null) {
                    controller = connected
                    connected.addListener(playerListener)
                    status.value = if (tracks.isEmpty()) "Playback ready. Scan your music library." else status.value
                }
            }.onFailure {
                status.value = "Playback service unavailable: ${it.localizedMessage ?: "unknown error"}"
            }
        }, ContextCompat.getMainExecutor(this))

        setContent {
            MusikTheme {
                MusikHome(
                    tracks = tracks,
                    status = status.value,
                    currentTrackId = currentTrackId.value,
                    isPlaying = isPlaying.value,
                    onRequestPermission = ::requestAudioPermission,
                    onRefresh = ::loadTracks,
                    onPlay = ::playTrack,
                    onTogglePlayback = {
                        controller?.let { player ->
                            if (player.isPlaying) player.pause() else player.play()
                        } ?: run { status.value = "Playback is still connecting. Try again in a moment." }
                    }
                )
            }
        }

        if (hasAudioPermission()) loadTracks() else requestAudioPermission()
    }

    private fun requiredAudioPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, requiredAudioPermission()) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestAudioPermission() {
        if (!hasAudioPermission()) permissionLauncher.launch(requiredAudioPermission())
        else loadTracks()
    }

    private fun loadTracks() {
        if (!hasAudioPermission()) {
            status.value = "Grant audio access to show music stored on this device."
            return
        }

        val found = mutableListOf<Track>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        runCatching {
            contentResolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    found += Track(
                        id = id,
                        title = cursor.getString(titleColumn) ?: "Unknown title",
                        artist = cursor.getString(artistColumn)?.takeUnless { it == "<unknown>" }
                            ?: "Unknown artist",
                        uri = ContentUris.withAppendedId(collection, id),
                        durationMs = cursor.getLong(durationColumn)
                    )
                }
            }
        }.onSuccess {
            tracks.clear()
            tracks.addAll(found)
            status.value = if (found.isEmpty()) {
                "No local audio found. Add music files to your device and refresh."
            } else {
                "${found.size} tracks in your library"
            }
        }.onFailure {
            status.value = "Couldn't scan audio: ${it.localizedMessage ?: "unknown error"}"
        }
    }

    private fun playTrack(track: Track) {
        val player = controller
        if (player == null) {
            status.value = "Playback is still connecting. Try again in a moment."
            return
        }

        currentTrackId.value = track.id
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .build()
        val item = MediaItem.Builder()
            .setUri(track.uri)
            .setMediaMetadata(metadata)
            .build()
        player.setMediaItem(item)
        player.prepare()
        player.play()
    }

    override fun onDestroy() {
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onDestroy()
    }
}

@Composable
private fun MusikTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFFB8C8FF),
            secondary = Color(0xFFB9C7E8),
            background = Color(0xFF090A0D),
            surface = Color(0xFF151820)
        ),
        content = content
    )
}

@Composable
private fun MusikHome(
    tracks: List<Track>,
    status: String,
    currentTrackId: Long?,
    isPlaying: Boolean,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
    onPlay: (Track) -> Unit,
    onTogglePlayback: () -> Unit
) {
    val current = tracks.firstOrNull { it.id == currentTrackId }

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF090A0D)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 26.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("MUSIK", color = Color.White, fontSize = 29.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                    Text("Your sound. Your space.", color = Color(0xFF9298A6), fontSize = 13.sp)
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, "Refresh library", tint = Color(0xFFB8C8FF))
                }
            }

            Spacer(Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF151820), RoundedCornerShape(18.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.LibraryMusic, null, tint = Color(0xFFB8C8FF))
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text("Your library", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(status, color = Color(0xFF9298A6), fontSize = 12.sp)
                }
                if (tracks.isEmpty()) Icon(Icons.Rounded.Search, null, tint = Color(0xFF9298A6))
            }

            Spacer(Modifier.height(20.dp))
            Text("YOUR SONGS", color = Color(0xFF9298A6), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
            Spacer(Modifier.height(10.dp))

            if (tracks.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Rounded.Album, null, tint = Color(0xFFB8C8FF), modifier = Modifier.size(52.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Nothing playing yet", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text("Scan your device for music files.", color = Color(0xFF9298A6), fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = onRequestPermission) { Text("Allow audio access") }
                }
            } else {
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(tracks, key = { it.id }) { track ->
                        TrackRow(track, track.id == currentTrackId) { onPlay(track) }
                    }
                }
            }

            if (current != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF1B202B), RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Album, null, tint = Color(0xFFB8C8FF), modifier = Modifier.size(34.dp))
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(current.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(current.artist, color = Color(0xFF9298A6), fontSize = 12.sp, maxLines = 1)
                    }
                    IconButton(onClick = onTogglePlayback) {
                        Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play", tint = Color.White)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("MUSIK  •  0.3.0", modifier = Modifier.align(Alignment.CenterHorizontally),
                color = Color(0xFF626977), fontSize = 10.sp)
        }
    }
}

@Composable
private fun TrackRow(track: Track, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(if (selected) Color(0xFF20283A) else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(42.dp).background(Color(0xFF20283A), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Rounded.Album, null, tint = Color(0xFFB8C8FF)) }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(track.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = Color(0xFF9298A6), fontSize = 12.sp, maxLines = 1)
        }
        Text(formatDuration(track.durationMs), color = Color(0xFF777F8F), fontSize = 11.sp)
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
