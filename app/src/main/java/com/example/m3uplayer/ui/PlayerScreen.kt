package com.example.m3uplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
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
import androidx.compose.ui.input.key.onPreviewKeyEvent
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
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.m3uplayer.data.Channel
import com.example.m3uplayer.data.SeriesOrganizer
import com.example.m3uplayer.data.CatalogClassifier

import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import com.example.m3uplayer.security.DeviceActivation

private fun mediaItem(url: String, forceHls: Boolean, id: String): MediaItem =
    MediaItem.Builder()
        .setUri(url)
        .setMediaId(id)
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
    fromIptv: Boolean = false,
    onBack: () -> Unit,
    onWatched: (Channel) -> Unit,
) {
    val television = isTelevision()
    val context = LocalContext.current
    var index by remember { mutableIntStateOf(startIndex.coerceIn(0, channels.lastIndex)) }
    val channel = channels[index]
    val isVod =
        com.example.m3uplayer.data.CatalogClassifier.isMovie(channel) ||
        com.example.m3uplayer.data.CatalogClassifier.isSeries(channel)

    val isSeries = CatalogClassifier.isSeries(channel)

    val seriesShows = remember(channels) {
        SeriesOrganizer.organize(channels)
    }

    val currentShow = seriesShows.firstOrNull { show ->
        show.episodes.any { it.channel.id == channel.id }
    }

    val currentEpisode = currentShow?.episodes?.firstOrNull {
        it.channel.id == channel.id
    }

    val seasonEpisodes = currentShow?.episodes?.filter {
        it.season == currentEpisode?.season
    }.orEmpty()

    var started by remember(channel.url) { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var vodControls by remember { mutableStateOf(false) }
    var infoTick by remember { mutableIntStateOf(0) }
    var infoVisible by remember { mutableStateOf(true) }
    var userPaused by remember { mutableStateOf(false) }

    var lastSeekTime by remember(channel.id) {
        mutableStateOf(0L)
    }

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

        ExoPlayer.Builder(
            context,
            DefaultRenderersFactory(context)
                .setExtensionRendererMode(
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                )
        )
            .setSeekBackIncrementMs(10000L)
            .setSeekForwardIncrementMs(10000L)
            .setLoadControl(loadControl)
            .build()
    }

    DisposableEffect(exo, index) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { started = true }

            override fun onPlaybackStateChanged(state: Int) {
                if (
                    state == Player.STATE_ENDED &&
                    isVod &&
                    exo.currentMediaItem?.mediaId == channel.id
                ) {
                    context.getSharedPreferences(
                        "zorrillo_playback_progress",
                        android.content.Context.MODE_PRIVATE
                    ).edit()
                        .remove(channel.id)
                        .remove("duration:" + channel.id)
                        .remove("updated:" + channel.id)
                        .apply()
                }

                if (
                    state == Player.STATE_ENDED &&
                    isSeries &&
                    exo.currentMediaItem?.mediaId == channel.id
                ) {
                    val next = currentShow?.episodes
                        ?.dropWhile { it.channel.id != channel.id }
                        ?.drop(1)
                        ?.firstOrNull()

                    val nextIndex = channels.indexOfFirst {
                        it.id == next?.channel?.id
                    }

                    currentShow?.let { show ->
                        val prefs = context.getSharedPreferences(
                            "zorrillo_playback_progress",
                            android.content.Context.MODE_PRIVATE
                        )

                        val key = "last_series:" +
                            show.group + ":" + show.name

                        val editor = prefs.edit()

                        if (nextIndex >= 0) {
                            editor.putString(
                                key, channels[nextIndex].id
                            )
                            editor.putLong(
                                "updated:" + channels[nextIndex].id,
                                System.currentTimeMillis()
                            )
                        } else {
                            editor.putString(key, "__completed__")
                        }

                        editor.apply()
                    }

                    if (nextIndex >= 0) {
                        index = nextIndex
                        return
                    }
                }

                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    if (exo.videoFormat == null) started = true
                    errorMessage = null
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                buffering = false
                errorMessage = "Error: ${error.errorCodeName} - ${error.cause?.javaClass?.simpleName.orEmpty()}"
            }
        }

        exo.trackSelectionParameters =
            exo.trackSelectionParameters
                .buildUpon()
                .setPreferredAudioLanguage("es")
                .build()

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
        if (exo.currentMediaItem?.mediaId != channel.id) return

        if (exo.playbackState == Player.STATE_ENDED) {
            progressPrefs.edit()
                .remove(channel.id)
                .remove("duration:" + channel.id)
                .remove("updated:" + channel.id)
                .apply()
            return
        }

        val position = exo.currentPosition
        val duration = exo.duration

        if (duration - position < 15000L) {
            progressPrefs.edit()
                .remove(channel.id)
                .remove("duration:" + channel.id)
                .remove("updated:" + channel.id)
                .apply()
        } else if (position > 0L) {
            progressPrefs.edit()
                .putLong(channel.id, position)
                .putLong("duration:" + channel.id, duration)
                .putLong("updated:" + channel.id, System.currentTimeMillis())
                .apply()
        }
    }


    fun playEpisode(target: Channel) {
        val targetIndex = channels.indexOfFirst {
            it.id == target.id
        }

        if (targetIndex >= 0 && targetIndex != index) {
            saveProgress()
            index = targetIndex
        }
    }

    LaunchedEffect(channel.id) {
        while (true) {
            delay(5000)
            saveProgress()
        }
    }

    LaunchedEffect(channel.id, channel.url) {
        errorMessage = null
        buffering = true

        val factory = OkHttpDataSource.Factory(client)
            .setUserAgent("VLC/3.0.18 LibVLC/3.0.18")


        exo.stop()
        exo.clearMediaItems()

        val playbackUrl = try {
            if (channel.url.startsWith("zorrillo://video/")) {
                val mid = channel.url
                    .removePrefix("zorrillo://video/")
                    .toLong()

                withContext(Dispatchers.IO) {
                    DeviceActivation.authorizeStream(mid, "video")
                }
            } else {
                channel.url
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            buffering = false
            errorMessage = "No se pudo autorizar la reproduccion"
            return@LaunchedEffect
        }

        val item = mediaItem(
            playbackUrl,
            playbackUrl.contains(".m3u8", ignoreCase = true),
            channel.id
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

        if (isSeries && currentShow != null) {
            progressPrefs.edit()
                .putString(
                    "last_series:" + currentShow.group +
                        ":" + currentShow.name,
                    channel.id
                )
                .putLong(
                    "updated:" + channel.id,
                    System.currentTimeMillis()
                )
                .apply()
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

    var ultimoAtras by remember(channel.id) {
        mutableStateOf(-3001L)
    }

    BackHandler {
        if (isVod) {
            val ahora = android.os.SystemClock.elapsedRealtime()

            if (ahora - ultimoAtras <= 3000L) {
                saveProgress()
                onBack()
            } else {
                ultimoAtras = ahora

                android.widget.Toast.makeText(
                    context,
                    "Presiona nuevamente para salir",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        } else {
            saveProgress()
            onBack()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                val view = playerViewRef

                if (
                    isSeries &&
                    event.key == Key.DirectionDown &&
                    event.type == KeyEventType.KeyDown &&
                    view?.isControllerFullyVisible != true
                ) {
                    view?.showController()
                    view?.requestFocus()
                    return@onPreviewKeyEvent true
                }

                if (
                    isVod &&
                    view?.isControllerFullyVisible != true &&
                    (event.key == Key.DirectionLeft ||
                     event.key == Key.DirectionRight)
                ) {
                    if (event.type == KeyEventType.KeyDown) {
                        val now = android.os.SystemClock.elapsedRealtime()

                        if (
                            event.nativeKeyEvent.repeatCount == 0 ||
                            now - lastSeekTime >= 500L
                        ) {
                            lastSeekTime = now

                            if (exo.isCurrentMediaItemSeekable) {
                                if (event.key == Key.DirectionRight) {
                                    exo.seekForward()
                                } else {
                                    exo.seekBack()
                                }
                            }
                        }
                    }

                    true
                } else {
                    false
                }
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false

                    if (
                        isVod &&
                        playerViewRef?.isControllerFullyVisible == true &&
                        playerViewRef?.hasFocus() == true
                    ) {
                        return@onKeyEvent false
                    }

                if (
                    isVod &&
                    (event.key == Key.DirectionLeft ||
                     event.key == Key.DirectionRight)
                ) {
                    val now = android.os.SystemClock.elapsedRealtime()

                    if (
                        event.nativeKeyEvent.repeatCount > 0 &&
                        now - lastSeekTime < 500L
                    ) {
                        return@onKeyEvent true
                    }

                    lastSeekTime = now
                }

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
                    if (!television) {
                        setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { visibility ->
                            vodControls = visibility == android.view.View.VISIBLE
                        })
                    }
                    useController = isVod
                    controllerShowTimeoutMs = 5000
                    controllerAutoShow = true

                    findViewById<androidx.media3.ui.DefaultTimeBar>(
                        androidx.media3.ui.R.id.exo_progress
                    )?.apply {
                        setKeyTimeIncrement(10000L)
                        setPlayedColor(0xFFE53935.toInt())
                        setScrubberColor(0xFFE53935.toInt())
                        setBufferedColor(0xFF777777.toInt())
                        setUnplayedColor(0xFF444444.toInt())
                    }

                    setShowSubtitleButton(true)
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

                val controller = view.findViewById<
                    androidx.media3.ui.PlayerControlView
                >(androidx.media3.ui.R.id.exo_controller)

                controller?.let { controls ->
                    val scrollId = 0x00F01234

                    var scroll = controls.findViewById<
                        android.widget.HorizontalScrollView
                    >(scrollId)

                    if (scroll == null) {
                        scroll = android.widget.HorizontalScrollView(
                            view.context
                        ).apply {
                            id = scrollId
                            isHorizontalScrollBarEnabled = false
                            setBackgroundColor(0xEE101114.toInt())
                        }

                        controls.addView(
                            scroll,
                            android.widget.FrameLayout.LayoutParams(
                                -1,
                                (64 * view.resources.displayMetrics.density).toInt(),
                                android.view.Gravity.BOTTOM
                            )
                        )
                    }

                    val episodeScroll = scroll!!

                    episodeScroll.visibility =
                        if (isSeries && seasonEpisodes.isNotEmpty())
                            android.view.View.VISIBLE
                        else android.view.View.GONE

                    controls.setAnimationEnabled(false)

                    val extra = if (
                        isSeries && seasonEpisodes.isNotEmpty()
                    ) {
                        (64 * view.resources.displayMetrics.density).toInt()
                    } else 0

                    val bar = controls.findViewById<android.view.View>(
                        androidx.media3.ui.R.id.exo_bottom_bar
                    )

                    val timeBar = controls.findViewById<android.view.View>(
                        androidx.media3.ui.R.id.exo_progress
                    )

                    bar?.let {
                        val lp = it.layoutParams as
                            android.widget.FrameLayout.LayoutParams
                        if (lp.bottomMargin != extra) {
                            lp.bottomMargin = extra
                            it.layoutParams = lp
                        }
                    }

                    timeBar?.let {
                        val lp = it.layoutParams as
                            android.widget.FrameLayout.LayoutParams

                        val margin = (
                            52 * view.resources.displayMetrics.density
                        ).toInt() + extra

                        if (lp.bottomMargin != margin) {
                            lp.bottomMargin = margin
                            it.layoutParams = lp
                        }
                    }

                    if (episodeScroll.tag != channel.id) {
                        episodeScroll.tag = channel.id
                        episodeScroll.removeAllViews()

                        val row = android.widget.LinearLayout(
                            view.context
                        ).apply {
                            orientation =
                                android.widget.LinearLayout.HORIZONTAL
                            gravity = android.view.Gravity.CENTER_VERTICAL
                        }

                        episodeScroll.addView(row)

                        fun addEpisodeButton(
                            label: String,
                            active: Boolean,
                            action: () -> Unit
                        ) {
                            val button = android.widget.Button(
                                view.context
                            ).apply {
                                text = label
                                isAllCaps = false
                                isFocusable = true
                                setTextColor(android.graphics.Color.WHITE)

                                val normal = if (active)
                                    0xFFE53935.toInt()
                                else 0xFF292A2E.toInt()

                                fun paint(focused: Boolean) {
                                    background =
                                        android.graphics.drawable.GradientDrawable().apply {
                                            cornerRadius = 12f
                                            setColor(normal)
                                            if (focused) {
                                                setStroke(
                                                    3,
                                                    android.graphics.Color.WHITE
                                                )
                                            }
                                        }
                                }

                                paint(false)

                                setOnFocusChangeListener { _, focused ->
                                    paint(focused)
                                }

                                setOnClickListener { action() }
                            }

                            val lp = android.widget.LinearLayout.LayoutParams(
                                -2, -2
                            )
                            lp.setMargins(6, 4, 6, 4)
                            row.addView(button, lp)
                        }

                        if (isSeries) {
                            addEpisodeButton(
                                "T" + (currentEpisode?.season ?: 1),
                                false
                            ) {}

                            seasonEpisodes.forEach { episode ->
                                addEpisodeButton(
                                    episode.episode.toString(),
                                    episode.channel.id == channel.id
                                ) {
                                    playEpisode(episode.channel)
                                }
                            }

                            val next = currentShow?.episodes
                                ?.dropWhile {
                                    it.channel.id != channel.id
                                }
                                ?.drop(1)
                                ?.firstOrNull()

                            if (next != null) {
                                addEpisodeButton(
                                    "Siguiente episodio",
                                    false
                                ) {
                                    playEpisode(next.channel)
                                }
                            }
                        }
                    }
                }

            },
            modifier = Modifier.fillMaxSize(),
        )

        if (!isVod && !started && buffering && errorMessage == null) {
            ChannelLoading(fromIptv, channel.name, connecting = true)
        } else if (buffering && errorMessage == null) {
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
                    if (television) "Usa arriba o abajo para cambiar de canal, o Atrás para volver." else "Toca la pantalla para ver los controles.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }

        AnimatedVisibility(
            visible = infoVisible && !isVod && started,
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
                        if (television) "Arriba / Abajo: cambiar canal" else "Toca para ocultar",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        }

        if (!television && isVod && (vodControls || errorMessage != null)) {
            AdaptiveButton(
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                onClick = { saveProgress(); onBack() }
            ) { Text("‹ Volver") }
        }
        if (!television && !isVod) {
            Box(Modifier.fillMaxSize().clickable(
                onClickLabel = if (infoVisible) "Ocultar controles" else "Mostrar controles"
            ) {
                if (infoVisible) infoVisible = false else infoTick++
            })
            if (infoVisible || errorMessage != null) {
                Row(Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .background(Color(0x99000000)).padding(horizontal = 12.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    AdaptiveButton(onClick = onBack) { Text("‹ Volver") }
                    Spacer(Modifier.weight(1f))
                    if (channels.size > 1) {
                        AdaptiveButton(onClick = { index = (index + channels.size - 1) % channels.size }) { Text("Anterior") }
                    }
                    AdaptiveButton(onClick = {
                        if (exo.playWhenReady) { exo.pause(); userPaused = true }
                        else { exo.play(); userPaused = false }
                        infoTick++
                    }) { Text(if (userPaused) "Reanudar" else "Pausar") }
                    if (channels.size > 1) {
                        AdaptiveButton(onClick = { index = (index + 1) % channels.size }) { Text("Siguiente") }
                    }
                }
            }
        }
    }
}
