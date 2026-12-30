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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private data class TimedLyricLine(val timeMs: Long, val text: String)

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
    private val onlineTracks = mutableStateListOf<OnlineTrack>()
    private var currentTrackId = mutableStateOf<Long?>(null)
    private var currentOnlineTrack = mutableStateOf<OnlineTrack?>(null)
    private var isPlaying = mutableStateOf(false)
    private var status = mutableStateOf("Connecting to the playback service…")
    private var searchQuery = mutableStateOf("")
    private var onlineStatus = mutableStateOf("Search YouTube Music for a track.")
    private var lyricsText = mutableStateOf("")
    private var timedLyrics = mutableStateOf<List<TimedLyricLine>>(emptyList())
    private var currentPositionMs = mutableStateOf(0L)
    private var lyricsStatus = mutableStateOf("")

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying.value = playing
        }

        override fun onPlayerError(error: PlaybackException) {
            isPlaying.value = false
            val message = error.localizedMessage ?: error.errorCodeName
            status.value = "Playback error: $message"
            onlineStatus.value = "Playback failed. Try another track or retry later."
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

        lifecycleScope.launch {
            while (isActive) {
                currentPositionMs.value = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
                delay(250)
            }
        }

        setContent {
            MusikTheme {
                MusikHome(
                    tracks = tracks,
                    onlineTracks = onlineTracks,
                    status = status.value,
                    onlineStatus = onlineStatus.value,
                    searchQuery = searchQuery.value,
                    currentTrackId = currentTrackId.value,
                    currentOnlineTrack = currentOnlineTrack.value,
                    isPlaying = isPlaying.value,
                    lyricsText = lyricsText.value,
                    timedLyrics = timedLyrics.value,
                    currentPositionMs = currentPositionMs.value,
                    lyricsStatus = lyricsStatus.value,
                    onQueryChange = { searchQuery.value = it },
                    onSearch = ::searchOnline,
                    onRequestPermission = ::requestAudioPermission,
                    onRefresh = ::loadTracks,
                    onPlayLocal = ::playTrack,
                    onPlayOnline = ::playOnlineTrack,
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

    private fun searchOnline() {
        val query = searchQuery.value.trim()
        if (query.isEmpty()) {
            onlineStatus.value = "Enter a song or artist name first."
            return
        }
        onlineStatus.value = "Searching YouTube Music…"
        onlineTracks.clear()
        lifecycleScope.launch {
            runCatching { OnlineMusicProvider.searchSongs(query) }
                .onSuccess { results ->
                    onlineTracks.clear()
                    onlineTracks.addAll(results)
                    onlineStatus.value = if (results.isEmpty()) "No matching songs found." else "${results.size} results"
                }
                .onFailure {
                    onlineStatus.value = "Search failed: ${it.localizedMessage ?: "check your connection"}"
                }
        }
    }

    private fun playTrack(track: Track) {
        val player = controller
        if (player == null) {
            status.value = "Playback is still connecting. Try again in a moment."
            return
        }

        currentTrackId.value = track.id
        currentOnlineTrack.value = null
        lyricsText.value = ""
        timedLyrics.value = emptyList()
        currentPositionMs.value = 0L
        lyricsStatus.value = "Finding lyrics…"
        val metadata = MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).build()
        val item = MediaItem.Builder().setUri(track.uri).setMediaMetadata(metadata).build()
        player.setMediaItem(item)
        player.prepare()
        player.play()
        loadLyrics(track.title, track.artist)
    }

    private fun playOnlineTrack(track: OnlineTrack) {
        currentOnlineTrack.value = track
        currentTrackId.value = null
        lyricsText.value = ""
        lyricsStatus.value = "Finding lyrics…"
        onlineStatus.value = "Resolving audio stream…"

        lifecycleScope.launch {
            runCatching { OnlineMusicProvider.resolveStream(track.videoId) }
                .onSuccess { stream ->
                    val player = controller
                    if (player == null) {
                        onlineStatus.value = "Playback service is not connected."
                        return@onSuccess
                    }
                    val metadata = MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .build()
                    val item = MediaItem.Builder()
                        .setUri(Uri.parse(stream.url))
                        .setMediaMetadata(metadata)
                        .build()
                    player.setMediaItem(item)
                    player.prepare()
                    player.play()
                    status.value = "Playing online: ${track.title}"
                    onlineStatus.value = "Streaming: ${track.title}"
                }
                .onFailure {
                    onlineStatus.value = "Stream unavailable: ${it.localizedMessage ?: "try another result"}"
                    lyricsStatus.value = if (lyricsText.value.isBlank()) "Lyrics are available when a match is found." else lyricsStatus.value
                }
        }
        loadLyrics(track.title, track.artist)
    }

    private fun loadLyrics(title: String, artist: String) {
        lifecycleScope.launch {
            runCatching { OnlineMusicProvider.fetchLyrics(title, artist) }
                .onSuccess { lyrics ->
                    val synced = lyrics?.synced.orEmpty()
                    timedLyrics.value = parseTimedLyrics(synced)
                    val raw = lyrics?.plain ?: synced
                    lyricsText.value = raw.replace(
                        Regex("""\[\d{2}:\d{2}(?:[.:]\d{2,3})?\]"""), ""
                    ).trim()
                    lyricsStatus.value = when {
                        timedLyrics.value.isNotEmpty() -> "Live synced lyrics"
                        lyricsText.value.isNotBlank() -> "Lyrics available · no timestamps"
                        else -> "Lyrics not found for this track."
                    }
                }
                .onFailure {
                    lyricsStatus.value = "Lyrics could not be loaded."
                }
        }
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
    onlineTracks: List<OnlineTrack>,
    status: String,
    onlineStatus: String,
    searchQuery: String,
    currentTrackId: Long?,
    currentOnlineTrack: OnlineTrack?,
    isPlaying: Boolean,
    lyricsText: String,
    timedLyrics: List<TimedLyricLine>,
    currentPositionMs: Long,
    lyricsStatus: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
    onPlayLocal: (Track) -> Unit,
    onPlayOnline: (OnlineTrack) -> Unit,
    onTogglePlayback: () -> Unit
) {
    val currentLocal = tracks.firstOrNull { it.id == currentTrackId }
    val activeTitle = currentOnlineTrack?.title ?: currentLocal?.title
    val activeArtist = currentOnlineTrack?.artist ?: currentLocal?.artist

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF090A0D)) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("MUSIK", color = Color.White, fontSize = 29.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                    Text("Your sound. Your space.", color = Color(0xFF9298A6), fontSize = 13.sp)
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, "Refresh library", tint = Color(0xFFB8C8FF))
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("STREAM ONLINE", color = Color(0xFFB8C8FF), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onQueryChange,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Search songs or artists") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() })
                )
                IconButton(onClick = onSearch, modifier = Modifier.padding(start = 4.dp)) {
                    Icon(Icons.Rounded.Search, "Search online", tint = Color(0xFFB8C8FF))
                }
            }
            Text(onlineStatus, color = Color(0xFF9298A6), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))

            LazyColumn(
                modifier = Modifier.weight(1f).padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (onlineTracks.isNotEmpty()) {
                    item {
                        Text("ONLINE RESULTS", color = Color(0xFF9298A6), fontSize = 11.sp,
                            fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp,
                            modifier = Modifier.padding(vertical = 8.dp))
                    }
                    items(onlineTracks, key = { "online_${it.videoId}" }) { track ->
                        OnlineTrackRow(track, selected = track.videoId == currentOnlineTrack?.videoId) {
                            onPlayOnline(track)
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("YOUR LIBRARY", color = Color(0xFF9298A6), fontSize = 11.sp,
                                fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                            Text(status, color = Color(0xFF777F8F), fontSize = 11.sp)
                        }
                        if (tracks.isEmpty()) {
                            Button(onClick = onRequestPermission) { Text("Allow access") }
                        }
                    }
                }
                items(tracks, key = { "local_${it.id}" }) { track ->
                    TrackRow(track, track.id == currentTrackId) { onPlayLocal(track) }
                }
                if (tracks.isEmpty() && onlineTracks.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Rounded.Album, null, tint = Color(0xFFB8C8FF), modifier = Modifier.size(44.dp))
                            Text("Search for music or scan your device.", color = Color(0xFF9298A6), fontSize = 13.sp)
                        }
                    }
                }
            }

            if (lyricsStatus.isNotBlank()) {
                Column(
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF151820), RoundedCornerShape(16.dp))
                        .padding(12.dp)
                ) {
                    Text("LYRICS  ·  $lyricsStatus", color = Color(0xFFB8C8FF), fontSize = 10.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    if (timedLyrics.isNotEmpty()) {
                        val activeIndex = timedLyrics.indexOfLast { it.timeMs <= currentPositionMs }
                            .coerceAtLeast(0)
                        timedLyrics.drop(activeIndex).take(4).forEachIndexed { index, line ->
                            Text(
                                line.text,
                                color = if (index == 0) Color.White else Color(0xFF9298A6),
                                fontSize = if (index == 0) 15.sp else 12.sp,
                                fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    } else if (lyricsText.isNotBlank()) {
                        Text(lyricsText, color = Color.White, fontSize = 12.sp, maxLines = 5,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            if (activeTitle != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF1B202B), RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Album, null, tint = Color(0xFFB8C8FF), modifier = Modifier.size(34.dp))
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(activeTitle, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(activeArtist.orEmpty(), color = Color(0xFF9298A6), fontSize = 12.sp, maxLines = 1)
                    }
                    IconButton(onClick = onTogglePlayback) {
                        Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play", tint = Color.White)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("MUSIK  •  0.4.0", modifier = Modifier.align(Alignment.CenterHorizontally),
                color = Color(0xFF626977), fontSize = 10.sp)
        }
    }
}

@Composable
private fun OnlineTrackRow(track: OnlineTrack, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(if (selected) Color(0xFF20283A) else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(42.dp).background(Color(0xFF20283A), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, null, tint = Color(0xFFB8C8FF))
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(track.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = Color(0xFF9298A6), fontSize = 12.sp, maxLines = 1)
        }
        Text("PLAY", color = Color(0xFFB8C8FF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
        Box(Modifier.size(42.dp).background(Color(0xFF20283A), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Album, null, tint = Color(0xFFB8C8FF))
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(track.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = Color(0xFF9298A6), fontSize = 12.sp, maxLines = 1)
        }
        Text(formatDuration(track.durationMs), color = Color(0xFF777F8F), fontSize = 11.sp)
    }
}

private fun parseTimedLyrics(lrc: String): List<TimedLyricLine> {
    val timestamp = Regex("""\[(\d{2}):(\d{2})(?:[.:](\d{2,3}))?\]""")
    return lrc.lineSequence().flatMap { line ->
        val matches = timestamp.findAll(line).toList()
        val text = timestamp.replace(line, "").trim()
        if (text.isBlank()) emptyList()
        else matches.map { match ->
            val minutes = match.groupValues[1].toLong()
            val seconds = match.groupValues[2].toLong()
            val fraction = match.groupValues[3]
            val millis = when (fraction.length) {
                2 -> fraction.toLong() * 10L
                3 -> fraction.toLong()
                else -> 0L
            }
            TimedLyricLine((minutes * 60L + seconds) * 1000L + millis, text)
        }
    }.sortedBy { it.timeMs }.toList()
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
