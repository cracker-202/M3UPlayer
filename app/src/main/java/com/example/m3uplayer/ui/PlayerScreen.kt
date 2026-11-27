package com.example.m3uplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.m3uplayer.data.Channel
import kotlinx.coroutines.delay

private fun mediaItem(url: String, forceHls: Boolean): MediaItem =
    MediaItem.Builder()
        .setUri(url)
        .apply { if (forceHls) setMimeType(MimeTypes.APPLICATION_M3U8) }
        .build()

/**
 * Reproductor a pantalla completa.
 *  - Arriba / Canal+  : canal siguiente
 *  - Abajo / Canal-   : canal anterior
 *  - OK               : mostrar información del canal
 *  - Play/Pausa       : pausar o reanudar
 *  - Atrás            : volver a la lista
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    channels: List<Channel>,
    startIndex: Int,
    onBack: () -> Unit,
    onWatched: (Channel) -> Unit,
) {
    val context = LocalContext.current
    var index by remember { mutableIntStateOf(startIndex.coerceIn(0, channels.lastIndex)) }
    val channel = channels[index]
    val isVod =
        com.example.m3uplayer.data.CatalogClassifier.isMovie(channel) ||
        com.example.m3uplayer.data.CatalogClassifier.isSeries(channel)

    var buffering by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoTick by remember { mutableIntStateOf(0) }
    var infoVisible by remember { mutableStateOf(true) }
    var userPaused by remember { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    var playerViewRef by remember {
        mutableStateOf<PlayerView?>(null)
    }

    val client = remember {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val exo = remember {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15000, 50000, 2500, 5000)
            .build()

        ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .build()
    }

    DisposableEffect(exo, index) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (
                    state == Player.STATE_ENDED &&
                    com.example.m3uplayer.data.CatalogClassifier.isSeries(channel) &&
                    index < channels.lastIndex
                ) {
                    index++
                    return
                }

                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    errorMessage = null
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                buffering = false
                errorMessage = "Error: ${error.errorCodeName} - ${error.cause?.javaClass?.simpleName.orEmpty()}"
            }
        }

        exo.addListener(listener)

        onDispose {
            exo.removeListener(listener)
        }
    }

    DisposableEffect(exo) {
        onDispose {
            exo.release()
        }
    }

    val progressPrefs = remember {
        context.getSharedPreferences(
            "zorrillo_playback_progress",
            android.content.Context.MODE_PRIVATE
        )
    }

    fun saveProgress() {
        if (!isVod || !exo.isCurrentMediaItemSeekable) return
        if (exo.duration <= 0) return
        if (exo.currentMediaItem?.localConfiguration?.uri?.toString() != channel.url) return

        val position = exo.currentPosition

        if (exo.duration - position < 15000L) {
            progressPrefs.edit().remove(channel.id).apply()
        } else if (position > 0L) {
            progressPrefs.edit()
                .putLong(channel.id, position)
                .apply()
        }
    }

    LaunchedEffect(channel.id) {
        while (true) {
            delay(5000)
            saveProgress()
        }
    }

    LaunchedEffect(channel.url) {
        errorMessage = null
        buffering = true

        val factory = OkHttpDataSource.Factory(client)
            .setUserAgent("VLC/3.0.18 LibVLC/3.0.18")

        val item = mediaItem(
            channel.url,
            channel.url.contains(".m3u8", ignoreCase = true)
        )

        exo.setMediaSource(
            DefaultMediaSourceFactory(context)
                .setDataSourceFactory(factory)
                .createMediaSource(item)
        )

        if (isVod) {
            val savedPosition = progressPrefs.getLong(
                channel.id, 0L
            )

            if (savedPosition > 0L) {
                exo.seekTo(savedPosition)
            }
        }

        exo.prepare()
        exo.play()

        userPaused = false
        onWatched(channel)
        infoTick++
    }

    LaunchedEffect(infoTick) {
        infoVisible = true
        delay(4_000)
        infoVisible = false
    }

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        saveProgress()
        exo.pause()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (!userPaused) {
            exo.play()
        }
    }

    BackHandler {
        saveProgress()
        onBack()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionUp, Key.ChannelUp -> {
                        if (isVod) return@onKeyEvent false
                        index = (index + 1) % channels.size
                        true
                    }
                    Key.DirectionDown, Key.ChannelDown -> {
                        if (isVod) return@onKeyEvent false
                        index = (index - 1 + channels.size) % channels.size
                        true
                    }
                    Key.DirectionLeft -> {
                        if (exo.isCurrentMediaItemSeekable) {
                            exo.seekTo(
                                (exo.currentPosition - 10000L)
                                    .coerceAtLeast(0L)
                            )
                        }
                        infoTick++
                        true
                    }

                    Key.DirectionRight -> {
                        if (exo.isCurrentMediaItemSeekable) {
                            val target = exo.currentPosition + 10000L
                            exo.seekTo(
                                if (exo.duration > 0)
                                    target.coerceAtMost(exo.duration)
                                else target
                            )
                        }
                        infoTick++
                        true
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (isVod) {
                            playerViewRef?.let { view ->
                                view.showController()
                                view.requestFocus()
                            }
                        } else {
                            infoTick++
                        }
                        true
                    }
                    Key.MediaPlayPause -> {
                        if (exo.isPlaying) {
                            exo.pause()
                            userPaused = true
                        } else {
                            exo.play()
                            userPaused = false
                        }
                        infoTick++
                        true
                    }
                    Key.MediaPlay -> {
                        exo.play()
                        userPaused = false
                        true
                    }
                    Key.MediaPause -> {
                        exo.pause()
                        userPaused = true
                        infoTick++
                        true
                    }
                    else -> false
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = exo
                    useController = isVod
                    controllerShowTimeoutMs = 5000
                    controllerAutoShow = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    keepScreenOn = true
                    isFocusable = false
                }
            },
            update = { view ->
                playerViewRef = view
                view.useController = isVod
                view.isFocusable = isVod
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (buffering && errorMessage == null) {
            CircularProgressIndicator(
                color = Accent,
                modifier = Modifier.align(Alignment.Center).size(56.dp),
            )
        }

        errorMessage?.let { message ->
            Column(
                Modifier.align(Alignment.Center).padding(48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    message,
                    style = MaterialTheme.typography.headlineSmall,
                    color = ErrorColor,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Usa arriba o abajo para cambiar de canal, o Atrás para volver.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }

        AnimatedVisibility(
            visible = infoVisible && !isVod,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000)))
                    )
                    .padding(start = 48.dp, end = 48.dp, top = 48.dp, bottom = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(width = 112.dp, height = 63.dp)
                        .background(Color(0x33FFFFFF), RoundedCornerShape(10.dp))
                ) {
                    ChannelLogo(channel, Modifier.fillMaxSize().padding(8.dp))
                }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        channel.name,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        channel.group,
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${index + 1} / ${channels.size}",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                    Text(
                        "Arriba / Abajo: cambiar canal",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        }
    }
}
