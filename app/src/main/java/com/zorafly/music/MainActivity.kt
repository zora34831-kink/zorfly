package com.zorafly.music

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.border
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

internal data class Track(val title: String, val artist: String, val uri: Uri, val albumArt: Uri?)

class MainActivity : ComponentActivity() {
    private var controller by mutableStateOf<MediaController?>(null)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) loadLocalTracks()
    }
    private var tracks by mutableStateOf<List<Track>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        connectPlayback()
        if (hasAudioPermission()) loadLocalTracks()
        setContent {
            ZorflyApp(
                tracks = tracks,
                controller = controller,
                onScan = {
                    if (hasAudioPermission()) loadLocalTracks()
                    else permission.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
                },
                onPlay = { track -> playTrack(track) },
                onPlayUrl = { url, title, artwork ->
                    val metadata = MediaMetadata.Builder()
                        .setTitle(title.ifBlank { "Online audio" })
                        .setArtist("ZORFLY STREAM")
                        .apply { if (artwork.isNotBlank()) setArtworkUri(Uri.parse(artwork)) }
                        .build()
                    val item = MediaItem.Builder().setUri(url).setMediaMetadata(metadata).build()
                    controller?.setMediaItem(item)
                    controller?.prepare()
                    controller?.play()
                }
            )
        }
    }

    private fun connectPlayback() {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        controllerFuture?.addListener({ controller = runCatching { controllerFuture?.get() }.getOrNull() }, ContextCompat.getMainExecutor(this))
    }

    private fun hasAudioPermission(): Boolean {
        val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        return ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    }

    private fun loadLocalTracks() {
        val result = mutableListOf<Track>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM_ID)
        contentResolver.query(collection, projection, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC")?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val uri = Uri.withAppendedPath(collection, id.toString())
                val albumId = cursor.getLong(albumCol)
                val art = Uri.parse("content://media/external/audio/albumart/$albumId")
                result += Track(cursor.getString(titleCol) ?: "Unknown title", cursor.getString(artistCol) ?: "Unknown artist", uri, art)
            }
        }
        tracks = result
    }

    private fun playTrack(track: Track) {
        val item = MediaItem.Builder().setUri(track.uri).setMediaMetadata(
            MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist)
                .apply { track.albumArt?.let { setArtworkUri(it) } }.build()
        ).build()
        controller?.setMediaItem(item)
        controller?.prepare()
        controller?.play()
    }

    override fun onDestroy() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onDestroy()
    }
}

@Composable
private fun ZorflyApp(
    tracks: List<Track>,
    controller: MediaController?,
    onScan: () -> Unit,
    onPlay: (Track) -> Unit,
    onPlayUrl: (String, String, String) -> Unit
) {
    // Nocturnal Hi-Fi Atelier palette
    val bg = Color(0xFF0B0E0C)
    val panel = Color(0xFF151A16)
    val accent = Color(0xFFD8F36A)
    var tab by remember { mutableStateOf("HOME") }
    var kamuPage by remember { mutableStateOf("MENU") }
    var playbackPosition by remember { mutableLongStateOf(0L) }
    var playbackDuration by remember { mutableLongStateOf(0L) }
    var currentTitle by remember { mutableStateOf("Choose your sound") }
    var currentArtist by remember { mutableStateOf("Your music, your mood") }
    var isPlaying by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var lyricsText by remember { mutableStateOf(context.getSharedPreferences("zorfly_settings", 0).getString("lyrics_lrc", "") ?: "") }
    var iconChoice by remember { mutableStateOf((context.getSharedPreferences("zorfly_settings", 0).getString("launcher_icon", "Violet Pulse") ?: "Violet Pulse").let { if (it == "Default") "Violet Pulse" else if (it == "Aurora") "Ocean Wave" else it }) }

    LaunchedEffect(controller) {
        while (true) {
            controller?.let {
                currentTitle = it.mediaMetadata.title?.toString() ?: currentTitle
                currentArtist = it.mediaMetadata.artist?.toString() ?: currentArtist
                isPlaying = it.isPlaying
                playbackPosition = it.currentPosition.coerceAtLeast(0L)
                playbackDuration = it.duration.takeIf { duration -> duration > 0L } ?: 0L
            }
            kotlinx.coroutines.delay(400)
        }
    }

    LaunchedEffect(controller, lyricsText) {
        while (true) {
            val player = controller
            if (player != null && player.isPlaying && lyricsText.isNotBlank()) {
                val timedLine = lyricsText.lineSequence().mapNotNull { line ->
                    val match = Regex("""\[(\d{2}):(\d{2})(?:\.(\d{1,3}))?]""").find(line)
                    match?.let {
                        val fraction = it.groupValues[3].padEnd(3, '0').ifBlank { "000" }.toLong()
                        val time = it.groupValues[1].toLong() * 60_000 + it.groupValues[2].toLong() * 1_000 + fraction
                        time to line.substring(it.range.last + 1).trim()
                    }
                }.filter { it.first <= player.currentPosition }.lastOrNull()?.second
                val item = player.currentMediaItem
                val index = player.currentMediaItemIndex
                if (!timedLine.isNullOrBlank() && item != null && item.mediaMetadata.subtitle?.toString() != timedLine) {
                    val metadata = item.mediaMetadata.buildUpon().setSubtitle(timedLine).setAlbumTitle(timedLine).build()
                    player.replaceMediaItem(index, item.buildUpon().setMediaMetadata(metadata).build())
                }
            }
            kotlinx.coroutines.delay(500)
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = bg, surface = panel, primary = accent, onBackground = Color(0xFFF2F4EA),
        onSurface = Color(0xFFF2F4EA), secondary = Color(0xFFB5C7A0)
    )) {
        Scaffold(containerColor = bg, bottomBar = {
            ZorflyLiquidNavigation(selected = tab, onSelect = { tab = it }, accent = accent)
        }) { padding ->
            Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1B2116), bg, bg))).padding(padding).padding(horizontal = 20.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    val logoRes = when (iconChoice) {
                        "Ocean Wave" -> R.drawable.ic_zorfly_ocean
                        "Sunset Beat" -> R.drawable.ic_zorfly_sunset
                        "Forest Groove" -> R.drawable.ic_zorfly_forest
                        "Mono • Putih" -> R.drawable.ic_zorfly_mono_white
                        "Mono • Biru" -> R.drawable.ic_zorfly_mono_blue
                        "Mono • Ungu" -> R.drawable.ic_zorfly_mono_purple
                        "Mono • Merah" -> R.drawable.ic_zorfly_mono_red
                        else -> R.drawable.ic_zorfly_violet
                    }
                    Image(painter = painterResource(logoRes), contentDescription = "Logo ZORFLY", modifier = Modifier.size(43.dp).clip(RoundedCornerShape(13.dp)))
                    Column(Modifier.weight(1f).padding(start = 11.dp)) {
                        Text("ZORFLY", fontSize = 23.sp, fontWeight = FontWeight.Black, letterSpacing = 3.5.sp)
                        Text("SOUND, IN ITS OWN SPACE", fontSize = 8.sp, color = Color(0xFF9BA58E), letterSpacing = 1.8.sp)
                    }
                    IconButton(onClick = onScan) {
                        Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF20291A)).border(1.dp, Color(0x44D8F36A), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Refresh, "Scan music", tint = accent, modifier = Modifier.size(19.dp))
                        }
                    }
                }
                ZorflyDynamicIsland(
                    title = currentTitle, artist = currentArtist, isPlaying = isPlaying,
                    onOpen = { tab = "Player" },
                    onToggle = { if (isPlaying) controller?.pause() else controller?.play() },
                    onNext = { controller?.seekToNextMediaItem() }
                )
                Spacer(Modifier.height(16.dp))
                when (tab) {
                    "HOME" -> {
                        Text("YOUR DAILY SOUND", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = accent, letterSpacing = 2.6.sp)
                        Text("A little more\nfeeling in every beat.", fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Black, letterSpacing = (-1.1).sp, modifier = Modifier.padding(top = 8.dp, bottom = 18.dp))
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFF354526), Color(0xFF182217), Color(0xFF111711))))
                            .border(1.dp, Color(0x55D8F36A), RoundedCornerShape(28.dp))
                            .clickable { tab = "PLAYER" }.padding(20.dp)) {
                            Column {
                                Text("NOW IN YOUR SPACE", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                                Spacer(Modifier.height(18.dp))
                                Icon(Icons.Default.GraphicEq, null, tint = accent, modifier = Modifier.size(38.dp))
                                Spacer(Modifier.height(12.dp))
                                Text(currentTitle, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(currentArtist, color = Color(0xFFB7C0AE), fontSize = 12.sp, maxLines = 1)
                                Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (isPlaying) "NOW PLAYING" else "READY WHEN YOU ARE", color = Color(0xFFB7C0AE), fontSize = 9.sp, letterSpacing = 1.4.sp)
                                    Spacer(Modifier.weight(1f))
                                    Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = accent, modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                        Text("FIND YOUR NEXT FAVORITE", color = Color(0xFF9BA58E), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp, modifier = Modifier.padding(top = 24.dp, bottom = 10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            listOf("Lagu Indonesia" to Icons.Default.MusicNote, "Jelajahi musik" to Icons.Default.Explore).forEach { (label, icon) ->
                                Row(Modifier.weight(1f).clip(RoundedCornerShape(17.dp)).background(Color(0xFF1B2417))
                                    .border(1.dp, Color(0x332BFFFFFF), RoundedCornerShape(17.dp))
                                    .clickable { tab = "CARI" }.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
                                    Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("YOUR LIBRARY", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                                Text("${tracks.size} lagu tersimpan di perangkat", color = Color(0xFFB6BDAE), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                            }
                            Text("BUKA  →", color = Color(0xFFE4EBD9), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { tab = "PUSTAKA" }.padding(10.dp))
                        }
                    }
                    "CARI" -> {
                        OnlineMusicScreen(onPlay = { track ->
                            onPlayUrl(track.streamUrl, track.title, track.artwork)
                            tab = "PLAYER"
                        })
                    }
                    "PUSTAKA" -> {
                        Text("THE COLLECTION", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = accent, letterSpacing = 2.8.sp)
                        Text("Your sound.\nYour rules.", fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Black, letterSpacing = (-1.4).sp, modifier = Modifier.padding(top = 7.dp))
                        Row(Modifier.fillMaxWidth().padding(top = 13.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${tracks.size} TRACKS", color = Color(0xFFB6BDAE), fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(12.dp))
                            Box(Modifier.weight(1f).height(1.dp).background(Color(0xFF394334)))
                            Text(" ON DEVICE", color = Color(0xFF788270), fontSize = 9.sp, letterSpacing = 1.2.sp)
                        }
                        if (tracks.isEmpty()) {
                            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.MusicNote, null, tint = accent, modifier = Modifier.size(52.dp))
                                    Text("Belum ada musik", fontWeight = FontWeight.SemiBold)
                                    Text("Pindai perangkat untuk menemukan lagu.", color = Color.LightGray, fontSize = 12.sp)
                                    Button(onClick = onScan, modifier = Modifier.padding(top = 12.dp)) { Text("Pindai musik") }
                                }
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                                itemsIndexed(tracks) { index, track ->
                                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                                        .background(if (index == 0) Color(0xFF1B2417) else Color(0x99151A16))
                                        .border(1.dp, if (index == 0) Color(0x55D8F36A) else Color(0x1AFFFFFF), RoundedCornerShape(15.dp))
                                        .clickable { onPlay(track); tab = "PLAYER" }.padding(horizontal = 13.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text((index + 1).toString().padStart(2, '0'), color = if (index == 0) accent else Color(0xFF65705D), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                            Text(track.title, maxLines = 1, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                            Text(track.artist, color = Color(0xFF9AA394), fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
                                        }
                                        Icon(Icons.Default.PlayArrow, null, tint = accent, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                    "KAMU" -> {
                        when (kamuPage) {
                            "LYRICS" -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { kamuPage = "MENU" }) { Icon(Icons.Default.ArrowBack, "Kembali") }
                                    Text("LYRICS STUDIO", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                }
                                LyricsScreen(lyrics = lyricsText, onLyricsChange = { lyricsText = it; context.getSharedPreferences("zorfly_settings", 0).edit().putString("lyrics_lrc", it).apply() }, positionMs = playbackPosition)
                            }
                            "POSTER" -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { kamuPage = "MENU" }) { Icon(Icons.Default.ArrowBack, "Kembali") }
                                    Text("POSTER LAB", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                }
                                PosterMakerScreen(tracks = tracks, onBack = { kamuPage = "MENU" })
                            }
                            "STYLE" -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { kamuPage = "MENU" }) { Icon(Icons.Default.ArrowBack, "Kembali") }
                                    Text("APP APPEARANCE", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                }
                                IconStyleScreen(selected = iconChoice, onSelect = { choice ->
                                    iconChoice = choice
                                    context.getSharedPreferences("zorfly_settings", 0).edit().putString("launcher_icon", choice).apply()
                                    listOf(
                                        "Violet Pulse" to ".MainActivityVioletPulse", "Ocean Wave" to ".MainActivityOceanWave",
                                        "Sunset Beat" to ".MainActivitySunsetBeat", "Forest Groove" to ".MainActivityForestGroove",
                                        "Mono • Putih" to ".MainActivityMonoWhite", "Mono • Biru" to ".MainActivityMonoBlue",
                                        "Mono • Ungu" to ".MainActivityMonoPurple", "Mono • Merah" to ".MainActivityMonoRed",
                                        "Default" to ".MainActivityVioletPulse", "Aurora" to ".MainActivityOceanWave"
                                    ).forEach { (name, alias) ->
                                        val state = if (name == choice) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                                        runCatching { context.packageManager.setComponentEnabledSetting(ComponentName(context.packageName, context.packageName + alias), state, PackageManager.DONT_KILL_APP) }
                                    }
                                })
                            }
                            else -> {
                                Text("YOUR SPACE", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.5.sp)
                                Text("Make it yours.", fontSize = 32.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 6.dp, bottom = 18.dp))
                                listOf(
                                    Triple("Lirik sinkron", "Atur lirik LRC mengikuti waktu lagu", Icons.Default.Lyrics),
                                    Triple("Poster musik", "Buat artwork dari koleksi lagu", Icons.Default.Image),
                                    Triple("Tampilan aplikasi", "Ganti ikon ZORFLY", Icons.Default.Palette)
                                ).forEachIndexed { index, item ->
                                    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(18.dp))
                                        .background(Color(0xFF171F16)).border(1.dp, Color(0x223FFFFFFF), RoundedCornerShape(18.dp))
                                        .clickable { kamuPage = listOf("LYRICS", "POSTER", "STYLE")[index] }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(item.third, null, tint = accent, modifier = Modifier.size(24.dp))
                                        Column(Modifier.weight(1f).padding(start = 13.dp)) {
                                            Text(item.first, fontWeight = FontWeight.SemiBold)
                                            Text(item.second, color = Color(0xFF9BA58E), fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp))
                                        }
                                        Icon(Icons.Default.ChevronRight, null, tint = Color(0xFF9BA58E))
                                    }
                                }
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF20291A)).clickable { onScan() }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Refresh, null, tint = accent)
                                    Text("Pindai ulang musik", modifier = Modifier.padding(start = 12.dp), fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { tab = "HOME" }) { Icon(Icons.Default.ArrowBack, "Kembali") }
                            Text("NOW PLAYING", fontSize = 12.sp, color = accent, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        }
                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Box(Modifier.fillMaxWidth().aspectRatio(1f).padding(10.dp).clip(RoundedCornerShape(34.dp))
                                .background(Brush.linearGradient(listOf(Color(0xFF354526), Color(0xFF182217), Color(0xFF111711)))),
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.GraphicEq, null, tint = accent, modifier = Modifier.size(112.dp))
                            }
                        }
                        Text(currentTitle, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(currentArtist, color = Color.LightGray, modifier = Modifier.padding(top = 4.dp))
                        Spacer(Modifier.height(18.dp))
                        Slider(value = if (playbackDuration > 0) (playbackPosition.toFloat() / playbackDuration).coerceIn(0f, 1f) else 0f,
                            onValueChange = { v -> val target = (playbackDuration * v).toLong(); playbackPosition = target; controller?.seekTo(target) })
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { controller?.seekToPreviousMediaItem() }) { Icon(Icons.Default.SkipPrevious, null, modifier = Modifier.size(34.dp)) }
                            FilledIconButton(onClick = { if (isPlaying) controller?.pause() else controller?.play() }, modifier = Modifier.size(64.dp)) { Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, modifier = Modifier.size(34.dp)) }
                            IconButton(onClick = { controller?.seekToNextMediaItem() }) { Icon(Icons.Default.SkipNext, null, modifier = Modifier.size(34.dp)) }
                        }
                        Spacer(Modifier.height(28.dp))
                    }
                }
            }
        }
    }
}


@Composable
private fun OnlineMusicScreen(onPlay: (OnlineTrack) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<OnlineTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun loadTrending() {
        loading = true
        error = ""
        scope.launch {
            try { results = MusicApi.trending() }
            catch (e: Exception) { error = e.message ?: "Gagal memuat trending." }
            finally { loading = false }
        }
    }
    LaunchedEffect(Unit) { loadTrending() }
    Column(Modifier.fillMaxSize()) {
        Text("Discover", fontSize = 27.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
        Text("Musik Indonesia dan dunia • katalog langsung dari penyedia.", color = Color.LightGray, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        OutlinedButton(onClick = {
            query = "lagu Indonesia"
            loading = true
            error = ""
            scope.launch {
                try { results = MusicApi.search("lagu Indonesia") }
                catch (e: Exception) { error = e.message ?: "Pencarian gagal." }
                finally { loading = false }
            }
        }, enabled = !loading, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)) {
            Icon(Icons.Default.Language, null, modifier = Modifier.size(16.dp))
            Text("  MUSIK INDONESIA", fontSize = 10.sp, letterSpacing = 0.7.sp)
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Brush.linearGradient(listOf(Color(0x3328C7FA), Color(0x332B2450))))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp)).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.CloudDone, null, tint = Color(0xFF8DDCFF), modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text("ZORFLY MUSIC", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text("Audius + Apple Charts • koneksi langsung", fontSize = 10.sp, color = Color.LightGray)
            }
            Text("LIVE", color = Color(0xFF79E6B0), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            label = { Text("Cari judul lagu atau artis") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Row(Modifier.fillMaxWidth().padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (query.trim().length < 2) { error = "Masukkan minimal 2 karakter." }
                    else {
                        loading = true; error = ""
                        scope.launch {
                            try { results = MusicApi.search(query.trim()) }
                            catch (e: Exception) { error = e.message ?: "Pencarian gagal." }
                            finally { loading = false }
                        }
                    }
                },
                modifier = Modifier.weight(1f), enabled = !loading && query.trim().length >= 2
            ) { Icon(Icons.Default.Search, null); Text(" Cari") }
            OutlinedButton(onClick = { loadTrending() }, modifier = Modifier.weight(1f), enabled = !loading) {
                Icon(Icons.Default.TrendingUp, null); Text(" Trending")
            }
        }
        if (loading) {
            LinearProgressIndicator(
                Modifier.fillMaxWidth().padding(top = 10.dp).clip(CircleShape),
                color = Color(0xFFD8F36A), trackColor = Color(0x33FFFFFF)
            )
        }
        if (error.isNotBlank()) Text(error, color = Color(0xFFFF9A9A), fontSize = 12.sp, modifier = Modifier.padding(top = 9.dp))
        LazyColumn(
            modifier = Modifier.weight(1f).padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 18.dp)
        ) {
            itemsIndexed(results) { index, track ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(Brush.linearGradient(listOf(Color(0xCC20283A), Color(0xAA171D2B))))
                    .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp)).padding(11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF393452)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Album, null, tint = Color(0xFFD8F36A))
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(track.title, maxLines = 1, fontWeight = FontWeight.SemiBold)
                        Text(track.artist, maxLines = 1, color = Color.LightGray, fontSize = 12.sp)
                        Text("${track.source} • ${if (track.streamType == "preview") "Preview" else "Full stream"}", color = Color(0xFFD8F36A), fontSize = 10.sp)
                    }
                    IconButton(onClick = {
                        scope.launch {
                            loading = true
                            error = ""
                            try {
                                val playable = MusicApi.resolvePlayable(track)
                                if (playable != null) onPlay(playable)
                                else error = "Preview lagu ini tidak tersedia dari katalog."
                            } catch (e: Exception) {
                                error = e.message ?: "Lagu gagal dimuat."
                            } finally { loading = false }
                        }
                    }, enabled = !loading) {
                        Icon(Icons.Default.PlayArrow, null, tint = if (loading) Color.Gray else Color(0xFFD8F36A))
                    }
                }
            }
            if (!loading && results.isEmpty() && error.isBlank()) {
                item { Text("Cari lagu atau tekan Trending untuk melihat chart.", color = Color.LightGray, fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun GlassTile(title: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xAA24263A)).padding(16.dp)) {
        Text(title, color = Color.LightGray, fontSize = 12.sp)
        Text(value, fontSize = 21.sp, fontWeight = FontWeight.Bold)
    }
}


@Composable
private fun ZorflyDynamicIsland(
    title: String,
    artist: String,
    isPlaying: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "zorfly_island")
    val pulse by transition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "music_pulse"
    )
    Row(
        Modifier.fillMaxWidth()
            .animateContentSize()
            .clip(RoundedCornerShape(28.dp))
             .border(1.dp, Color(0x44D8F36A), RoundedCornerShape(28.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF26301D), Color(0xFF111711), Color(0xFF1D2518))))
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(13.dp))
                .background(Color(0xFF4A4166)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.GraphicEq, null, tint = Color(0xFFD8CCFF),
                modifier = Modifier.size((21f * if (isPlaying) pulse else 1f).dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
            Text(
                if (title == "Choose your sound") "ZORFLY • NOW PLAYING" else title,
                color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                maxLines = 1
            )
            Text(
                if (title == "Choose your sound") "Putar musik untuk memulai" else artist,
                color = Color(0xFFB8B6C4), fontSize = 11.sp, maxLines = 1
            )
        }
        IconButton(onClick = onToggle, modifier = Modifier.size(38.dp)) {
            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                tint = Color.White)
        }
        IconButton(onClick = onNext, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White)
        }
    }
}


private data class LyricLine(val timeMs: Long, val text: String)

@Composable
private fun LyricsScreen(lyrics: String, onLyricsChange: (String) -> Unit, positionMs: Long) {
    val lines = remember(lyrics) {
        lyrics.lines().mapNotNull { line ->
            val match = Regex("""\[(\d{2}):(\d{2})(?:\.(\d{1,3}))?]""").find(line)
            match?.let {
                val min = it.groupValues[1].toLong()
                val sec = it.groupValues[2].toLong()
                val fraction = it.groupValues[3].padEnd(3, '0').ifBlank { "000" }.toLong()
                LyricLine(min * 60_000 + sec * 1_000 + fraction, line.substring(it.range.last + 1).trim())
            }
        }.sortedBy { it.timeMs }
    }
    val active = lines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(active, lines.size) { if (lines.isNotEmpty()) listState.animateScrollToItem(active) }
    Column(Modifier.fillMaxSize().padding(bottom = 12.dp)) {
        Text("Lock Screen Lyrics", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Tempel lirik format .LRC agar baris aktif mengikuti posisi lagu.", color = Color.LightGray, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        OutlinedTextField(value = lyrics, onValueChange = onLyricsChange, modifier = Modifier.fillMaxWidth().height(120.dp),
            label = { Text("Lirik bertanda waktu [mm:ss.xx]") }, placeholder = { Text("[00:05.00] Baris lirik pertama") })
        Spacer(Modifier.height(12.dp))
        if (lines.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text("Masukkan lirik LRC untuk melihat sinkronisasi.", color = Color.LightGray)
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 90.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                itemsIndexed(lines) { index, line ->
                    Text(line.text, fontSize = if (index == active) 25.sp else 19.sp,
                        fontWeight = if (index == active) FontWeight.Bold else FontWeight.Medium,
                        color = if (index == active) Color.White else Color(0xFF777483),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun IconStyleScreen(selected: String, onSelect: (String) -> Unit) {
    val variants = listOf(
        Triple("Violet Pulse", R.drawable.ic_zorfly_violet, Color(0xFFD56AE8)),
        Triple("Ocean Wave", R.drawable.ic_zorfly_ocean, Color(0xFF22BDEB)),
        Triple("Sunset Beat", R.drawable.ic_zorfly_sunset, Color(0xFFFFA12B)),
        Triple("Forest Groove", R.drawable.ic_zorfly_forest, Color(0xFF4BD36F))
    )
    val monoColors = listOf(
        "Mono • Putih" to Color(0xFFF4F4F5),
        "Mono • Biru" to Color(0xFF4DA3FF),
        "Mono • Ungu" to Color(0xFFB58CFF),
        "Mono • Merah" to Color(0xFFFF5C70)
    )
    Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("App Icon", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Pilih salah satu dari empat logo warna ZORFLY.", color = Color.LightGray, fontSize = 12.sp)
        variants.forEach { (name, res, tint) ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(if (selected == name) Color(0xFF302B43) else Color(0xFF1C2332))
                    .clickable { onSelect(name) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(painter = painterResource(res), contentDescription = name,
                    modifier = Modifier.size(58.dp).clip(RoundedCornerShape(15.dp)))
                Column(Modifier.weight(1f).padding(start = 13.dp)) {
                    Text(name, fontWeight = FontWeight.SemiBold)
                    Text("Logo warna resmi", color = Color.LightGray, fontSize = 11.sp)
                }
                RadioButton(selected == name, onClick = { onSelect(name) }, colors = RadioButtonDefaults.colors(selectedColor = tint))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("MONO • PILIH WARNA", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFFBFC5D4))
        Text("Versi satu warna tetap tersedia.", color = Color.LightGray, fontSize = 11.sp)
        monoColors.forEach { (name, swatch) ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF1C2332))
                .clickable { onSelect(name) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF101116)),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.GraphicEq, null, tint = swatch, modifier = Modifier.size(27.dp))
                }
                Text(name.removePrefix("Mono • "), Modifier.weight(1f).padding(start = 14.dp), fontWeight = FontWeight.SemiBold)
                RadioButton(selected == name, onClick = { onSelect(name) })
            }
        }
        Text("Launcher HP mungkin butuh beberapa detik untuk memperbarui ikon.", color = Color.LightGray, fontSize = 11.sp)
    }
}


@Composable
private fun ZorflyLiquidNavigation(selected: String, onSelect: (String) -> Unit, accent: Color) {
    val items = listOf(
        "HOME" to Icons.Default.Home,
        "CARI" to Icons.Default.Search,
        "PUSTAKA" to Icons.Default.LibraryMusic,
        "KAMU" to Icons.Default.Person
    )
    val selectedIndex = items.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    var widthPx by remember { mutableIntStateOf(1) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val cellWidth = (widthPx.toFloat() / items.size).coerceAtLeast(1f)
    val targetOffset = with(androidx.compose.ui.platform.LocalDensity.current) {
        (widthPx.toFloat() / items.size).toDp() * selectedIndex + 4.dp
    }
    val bubbleOffset by animateDpAsState(
        targetValue = targetOffset,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 285f),
        label = "liquid-nav-position"
    )
    val bubbleScale by animateFloatAsState(
        targetValue = if (dragging) 1.14f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 300f),
        label = "liquid-nav-stretch"
    )
    val bubbleHeight by animateDpAsState(
        targetValue = if (dragging) 54.dp else 58.dp,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 330f),
        label = "liquid-nav-height"
    )
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            .height(72.dp)
            .shadow(18.dp, RoundedCornerShape(28.dp), ambientColor = Color(0x55D8F36A), spotColor = Color(0x44D8F36A))
            .clip(RoundedCornerShape(28.dp))
             .background(Brush.linearGradient(listOf(Color(0xF0252E1C), Color(0xF0131913), Color(0xF0262D1D))))
            .border(1.dp, Brush.linearGradient(listOf(Color(0x77FFFFFF), Color(0x22FFFFFF), Color(0x55A7C9FF))), RoundedCornerShape(28.dp))
            .onSizeChanged { widthPx = it.width }
            .pointerInput(widthPx, items) {
                detectDragGestures(
                    onDragStart = { point ->
                        dragging = true
                        dragX = point.x
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        dragX = (dragX + amount.x).coerceIn(0f, size.width.toFloat())
                        val index = (dragX / (size.width.toFloat() / items.size))
                            .toInt().coerceIn(items.indices)
                        onSelect(items[index].first)
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val bubbleWidth = maxWidth / items.size - 8.dp
            Box(
                Modifier.offset(x = bubbleOffset).width(bubbleWidth).height(bubbleHeight)
                    .align(Alignment.CenterStart)
                    .graphicsLayer { scaleX = bubbleScale; scaleY = if (dragging) 1.025f else 1f }
                    .shadow(12.dp, RoundedCornerShape(23.dp), ambientColor = accent.copy(alpha = 0.34f), spotColor = accent.copy(alpha = 0.28f))
                    .clip(RoundedCornerShape(23.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0x66FFFFFF), accent.copy(alpha = 0.23f), Color(0x22FFFFFF))
                        )
                    )
                    .border(1.dp, Brush.linearGradient(listOf(Color(0xCCFFFFFF), accent.copy(alpha = 0.48f), Color(0x44FFFFFF))), RoundedCornerShape(23.dp))
            ) {
                Box(Modifier.fillMaxSize().background(Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.22f), Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(18f, 2f),
                    radius = 115f
                )))
                Box(Modifier.align(Alignment.TopStart).padding(start = 14.dp, top = 5.dp)
                    .size(25.dp, 5.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f)))
            }
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                items.forEachIndexed { index, (name, icon) ->
                    val active = selectedIndex == index
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .clickable { onSelect(name) }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            icon, contentDescription = name,
                            tint = if (active) Color.White else Color(0xFFB8BDCC),
                            modifier = Modifier.size(if (active) 23.dp else 21.dp)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            name,
                            color = if (active) Color.White else Color(0xFFB8BDCC),
                            fontSize = 9.sp,
                            letterSpacing = 0.4.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
