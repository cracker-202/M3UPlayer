package com.example.m3uplayer.ui

import com.example.m3uplayer.data.SmartSearch
import com.example.m3uplayer.data.MetadataIndex
import com.example.m3uplayer.data.MetadataCache

import com.example.m3uplayer.R

import androidx.compose.ui.unit.sp

import androidx.compose.ui.text.font.FontStyle

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.res.painterResource

import androidx.compose.ui.graphics.Color

import androidx.compose.ui.Alignment

import androidx.compose.foundation.layout.size

import androidx.compose.foundation.layout.Row

import androidx.compose.foundation.Image

import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.m3uplayer.data.Channel
import com.example.m3uplayer.data.SeriesOrganizer
import com.example.m3uplayer.data.SeriesShow

private data class PlaybackRequest(
    val channels: List<Channel>,
    val index: Int,

)

@Composable
fun App(vm: MainViewModel) {
    val state by vm.ui.collectAsStateWithLifecycle()

    var playback by remember(state.playbackRevision) { mutableStateOf<PlaybackRequest?>(null) }
    var selectedShow by remember {
        mutableStateOf<SeriesShow?>(null)
    }

    var restoreTick by remember { mutableIntStateOf(0) }
    var cineSection by remember { mutableStateOf(CineSection.MOVIES) }

    var agenda by remember { mutableStateOf(false) }
    var focusedCinema by remember(cineSection, state.query) {
        mutableStateOf<Channel?>(null)
    }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var showAdminPin by remember { mutableStateOf(false) }
    var showAdultPin by remember { mutableStateOf(false) }
    var adultsUnlocked by remember { mutableStateOf(false) }
    var pinError by remember { mutableStateOf<String?>(null) }

    val exitContext = androidx.compose.ui.platform.LocalContext.current

    val metadataCache = remember(exitContext) {
        MetadataCache(exitContext)
    }

    var metadataRevision by remember {
        mutableIntStateOf(0)
    }

    LaunchedEffect(state.activated, metadataCache) {
        if (state.activated) {

            if (metadataCache.load()) {
                metadataRevision++
            }

            while (true) {
                try {
                    if (metadataCache.refresh()) {
                        metadataRevision++
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.w(
                        "ZorrilloMetadata",
                        "Actualizacion no disponible",
                        e
                    )
                }

                kotlinx.coroutines.delay(15 * 60 * 1000L)
            }
        }
    }


    val menuPrincipal =
        playback == null &&
        selectedShow == null &&
        !showPlaylistDialog &&
        !showSearchDialog &&
        !showAdminPin &&
        !showAdultPin

    var ultimoAtrasMenu by remember(menuPrincipal) {
        mutableStateOf(-3001L)
    }

    androidx.activity.compose.BackHandler(
        enabled = menuPrincipal && !agenda
    ) {
        val ahora = android.os.SystemClock.elapsedRealtime()

        if (ahora - ultimoAtrasMenu <= 3000L) {
            (exitContext as? android.app.Activity)?.finish()
        } else {
            ultimoAtrasMenu = ahora

            android.widget.Toast.makeText(
                exitContext,
                "Presiona nuevamente para cerrar la aplicación",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }


    val seriesCache = androidx.compose.runtime.produceState<
        Pair<List<SeriesShow>, List<Channel>>?
    >(
        null, state.series, adultsUnlocked, state.activated
    ) {
        value = null

        if (state.activated) {
            val source = state.series
            val unlocked = adultsUnlocked

            value = kotlinx.coroutines.withContext(
                kotlinx.coroutines.Dispatchers.Default
            ) {
                val allowed = source.filter {
                    unlocked || !isAdultChannel(it)
                }

                val shows = SeriesOrganizer.organize(allowed)

                val organized = shows.flatMap { show ->
                    show.episodes.map { it.channel }
                }.toHashSet()

                val cards = shows.map { show ->
                    show.episodes.first().channel.copy(
                        name = show.name,
                        logo = show.logo
                    )
                } + allowed.filter {
                    it !in organized
                }

                shows to cards
            }
        }
    }

    val cachedSeries = seriesCache.value

    val seriesCards = remember(
        cachedSeries, state.query, metadataRevision
    ) {
        val query = state.query.trim()
        val cache = cachedSeries

        if (cache == null) {
            emptyList()
        } else if (query.isEmpty()) {
            cache.second
        } else {
            val matchingIds = cache.first.filter { show ->
                SmartSearch.combinedScore(
                    query,
                    show.name,
                    MetadataIndex.seriesText(show.name)
                ) > 0 ||
                show.episodes.any {
                    SmartSearch.matches(query, it.channel.name)
                }
            }.map {
                it.episodes.first().channel.id
            }.toHashSet()

            cache.second.mapNotNull { card ->
                val score = maxOf(
                    SmartSearch.combinedScore(
                        query,
                        card.name,
                        MetadataIndex.seriesText(card.name)
                    ),
                    if (card.id in matchingIds) 100 else 0
                )
                if (score > 0) card to score else null
            }.sortedByDescending {
                it.second
            }.map { it.first }
        }
    }

    LaunchedEffect(state.ready, state.activated) {
        if (state.ready && !state.activated) {
            showAdminPin = true
        }
    }

    LaunchedEffect(state.activated) {
        if (state.activated) vm.startCatalog()
    }

    Box(Modifier.fillMaxSize().background(Bg)) {
        // La pantalla principal se mantiene debajo del reproductor para conservar
        // la posición de desplazamiento y devolver el foco al volver.
        if (state.activated) SectionGate(
            state, cineSection, cachedSeries != null, agenda || playback != null
        ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            if (!agenda || cineSection != CineSection.LIVE_TV) Box(
                modifier = Modifier.fillMaxWidth()
            ) {
                if (
                    cineSection == CineSection.MOVIES ||
                    cineSection == CineSection.SERIES
                ) {
                    CinemaBackdrop(
                        channel = focusedCinema,
                        modifier = Modifier.matchParentSize()
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_launcher),
                            contentDescription = "Mascota Zorrillo TV",
                            modifier = Modifier.size(42.dp)
                        )

                        Spacer(Modifier.width(10.dp))

                        Text(
                            text = "ZORRILLO",
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Black,
                            fontStyle = FontStyle.Italic
                        )

                        Spacer(Modifier.width(6.dp))

                        Box(
                            modifier = Modifier
                                .background(
                                    Color(0xFFD4A843),
                                    RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "TV",
                                color = Color.Black,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Black
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        PremiumStatus()

                    }

                    if (
                        cineSection == CineSection.MOVIES ||
                        cineSection == CineSection.SERIES
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.Button(
                                onClick = { vm.updateCatalog() },
                                enabled = !state.catalogUpdating
                            ) {
                                Text(
                                    if (state.catalogUpdating)
                                        "Descargando ${state.catalogProgress}%"
                                    else
                                        "Actualizar catálogo"
                                )
                            }

                            Spacer(Modifier.width(12.dp))

                            state.catalogUpdateMessage?.let { message ->
                                Text(
                                    text = message,
                                    color = Color(0xFFD4A843),
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    CineTabs(
                        selected = cineSection,
                        onSelect = {
                            agenda = false
                            cineSection = it
                            vm.setQuery("")
                        },
                        onSearch = { showSearchDialog = true },
                        query = state.query,
                        onClearSearch = { vm.setQuery("") }
                    )

                    if (
                        cineSection == CineSection.MOVIES ||
                        cineSection == CineSection.SERIES
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 100.dp)
                                .padding(
                                    horizontal = 24.dp,
                                    vertical = 12.dp
                                )
                        ) {
                            Text(
                                text = focusedCinema?.name
                                    ?: "ZORRILLO TV PREMIUM",
                                color = Color.White,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )

                            Spacer(Modifier.height(6.dp))

                            val details = remember(
                                focusedCinema,
                                cineSection,
                                metadataRevision
                            ) {
                                focusedCinema?.let {
                                    com.example.m3uplayer.data.MetadataIndex.details(
                                        it,
                                        cineSection == CineSection.SERIES
                                    )
                                }
                            }

                            val year = details?.optString("estreno")
                                ?.takeIf { it.isNotBlank() }
                                ?: details?.optString("ano_catalogo")
                                    .orEmpty()

                            val genres = details?.optJSONArray("generos")

                            val genreText = if (genres != null) {
                                (0 until genres.length())
                                    .map { genres.optString(it) }
                                    .filter { it.isNotBlank() }
                                    .take(3)
                                    .joinToString(" · ")
                            } else ""

                            val information = listOf(year, genreText)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")

                            Text(
                                text = information.ifBlank {
                                    focusedCinema?.group.orEmpty()
                                },
                                color = Color(0xFFD4A843),
                                fontSize = 13.sp,
                                maxLines = 1
                            )

                            val description = details
                                ?.optString("descripcion_es")
                                .orEmpty()

                            if (description.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))

                                Text(
                                    text = description,
                                    modifier = Modifier.fillMaxWidth(0.55f),
                                    color = Color(0xFFDDDDDD),
                                    fontSize = 13.sp,
                                    maxLines = 3,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                        }
                    }


                }
            }

            Box(modifier = Modifier.weight(1f)) {
                if (agenda && cineSection == CineSection.LIVE_TV) {
                    AgendaScreen(
                        state = state,
                        playing = playback != null,
                        close = { agenda = false },
                        onNavigate = { agenda = false; cineSection = it; vm.setQuery("") },
                        search = { showSearchDialog = true },
                        refresh = vm::refresh,
                        loadList = vm::agendaChannels
                    ) { channels, pos ->
                        playback = PlaybackRequest(channels, pos)
                    }
                } else when (cineSection) {
                    CineSection.MOVIES,
                    CineSection.SERIES -> {
                        val allCatalog = if (cineSection == CineSection.MOVIES)
                            state.movies else state.series

                        val catalog = if (cineSection == CineSection.SERIES) {
                            seriesCards
                        } else remember(allCatalog, adultsUnlocked, state.query, metadataRevision) {
                            val query = state.query.trim()

                            SmartSearch.rank(
                                allCatalog.filter { channel ->
                                    adultsUnlocked || !isAdultChannel(channel)
                                },
                                query
                            )
                        }

                        if (catalog.isNotEmpty()) {
                            if (cineSection == CineSection.SERIES) {

                                val shows = cachedSeries?.first.orEmpty()
                                val cards = seriesCards

                                CineRows(
                                    channels = cards,
                                    onFocused = { focusedCinema = it },
                                    onPlay = { list, index ->
                                        val card = list[index]
                                        val show = shows.firstOrNull {
                                            it.episodes.first().channel.id == card.id
                                        }

                                        if (show != null) {
                                            selectedShow = show
                                        } else {
                                            playback = PlaybackRequest(
                                                listOf(card), 0
                                            )
                                        }
                                    }
                                )
                            } else {
                                CineRows(
                                    channels = catalog,
                                    onFocused = { focusedCinema = it },
                                    onPlay = { list, index ->
                                        playback = PlaybackRequest(list, index)
                                    }
                                )
                            }
                        } else {
                            androidx.tv.material3.Text(
                                text = when {
                                    cineSection == CineSection.SERIES && cachedSeries == null -> "Preparando series..."
                                    state.catalogLoading -> "Cargando catálogo..."
                                    state.catalogError != null -> state.catalogError
                                    state.query.isNotBlank() -> "No se encontraron resultados"
                                    else -> "Sin títulos disponibles en esta sección"
                                } ?: "",
                                color = TextPrimary,
                                modifier = Modifier.padding(48.dp)
                            )
                        }
                    }

                    CineSection.CONTINUE_WATCHING -> {
                        ContinueWatching(
                            channels = state.movies + state.series,
                            adultsUnlocked = adultsUnlocked,
                            query = state.query,
                            onPlay = { channel ->
                                val show = cachedSeries?.first
                                    ?.firstOrNull { series ->
                                        series.episodes.any {
                                            it.channel.id == channel.id
                                        }
                                    }

                                val episodes = show?.episodes
                                    ?.map { it.channel }
                                    ?.filter {
                                        adultsUnlocked || !isAdultChannel(it)
                                    }
                                    .orEmpty()

                                val index = episodes.indexOfFirst {
                                    it.id == channel.id
                                }

                                playback = if (index >= 0) {
                                    PlaybackRequest(episodes, index)
                                } else {
                                    PlaybackRequest(listOf(channel), 0)
                                }
                            }
                        )
                    }

                    CineSection.LIVE_TV,
                    CineSection.IPTV -> HomeScreen(
                        onAgenda = if (cineSection == CineSection.LIVE_TV) ({ agenda = true }) else null,
                        state = if (cineSection == CineSection.LIVE_TV) {
                            state.copy(
                                channels = state.liveChannels,
                                playlistUrl = state.livePlaylistUrl,
                                loading = state.liveLoading,
                                error = state.liveError,
                                catalogUpdating = false,
                                catalogProgress = 0,
                                catalogUpdateMessage = null
                            )
                        } else state,
                        restoreTick = restoreTick,
                        onPlay = { list, index ->
                            playback = PlaybackRequest(list, index)
                        },
                        onToggleFavorite = vm::toggleFavorite,
                        onSearch = { showSearchDialog = true },
                        onClearSearch = { vm.setQuery("") },
                        onChangePlaylist = { showPlaylistDialog = true },
                        onRefresh = {
                            val url = if (cineSection == CineSection.LIVE_TV) state.livePlaylistUrl else state.playlistUrl
                            if (url.isNullOrBlank()) vm.retryPanel() else vm.refresh()
                        },
                        allowPlaylistChange = cineSection == CineSection.IPTV,
                        adultsUnlocked = adultsUnlocked,
                        onRequestAdultPin = {
                            pinError = null
                            showAdultPin = true
                        },
                    )
                }
            }
        }

        } // SectionGate

        selectedShow?.let { show ->
            if (playback == null && state.activated) {
                SeriesEpisodes(
                    show = show,
                    onDismiss = { selectedShow = null },
                    onPlay = { list, index ->
                        playback = PlaybackRequest(list, index)
                    }
                )
            }
        }

        playback?.let { request ->
            PlayerScreen(
                channels = request.channels,
                fromIptv = cineSection == CineSection.IPTV,
                startIndex = request.index,

                onBack = {
                    playback = null
                    restoreTick++
                },
                onWatched = vm::onWatched,
            )
        }


        if (showAdminPin) {
            PinDialog(
                title = "Acceso de administrador",
                description = pinError ?: "Introduce el PIN para cambiar o administrar la lista.",
                onDismiss = { showAdminPin = false; pinError = null },
                onConfirm = { entered ->
                    if (entered == "2001") {
                        showAdminPin = false
                        pinError = null
                        if (!state.activated) {
                            vm.activate()
                        } else {
                            showPlaylistDialog = true
                        }
                    } else pinError = "PIN incorrecto. Inténtalo de nuevo."
                },
            )
        }

        if (showAdultPin) {
            PinDialog(
                title = "Contenido para adultos",
                description = pinError ?: "Introduce el PIN para desbloquear esta sección.",
                onDismiss = { showAdultPin = false; pinError = null },
                onConfirm = { entered ->
                    if (entered == "0000") {
                        adultsUnlocked = true
                        showAdultPin = false
                        pinError = null
                    } else pinError = "PIN incorrecto. Inténtalo de nuevo."
                },
            )
        }

        if (showPlaylistDialog) {
            Dialog(
                onDismissRequest = { showPlaylistDialog = false },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Column(
                    Modifier.padding(horizontal = 16.dp).widthIn(max = 600.dp).fillMaxWidth()
                        .background(SurfaceDark, RoundedCornerShape(20.dp))
                        .padding(if (isTelevision()) 32.dp else 12.dp)
                ) {
                    Text("Seleccionar lista", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Spacer(Modifier.height(16.dp))
                    Text("Elige la lista que quieres ver.", color = TextSecondary)
                    Spacer(Modifier.height(20.dp))
                    Column(
                        Modifier.weight(1f, fill = false).heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        if (state.playlists.isEmpty()) {
                            Text(
                                "No hay listas disponibles.",
                                color = TextSecondary
                            )
                        }

                        state.playlists.forEachIndexed { index, list ->
                            AdaptiveButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    showPlaylistDialog = false
                                    vm.selectIntegratedPlaylist(list.id)
                                }
                            ) {
                                Text(
                                    "Lista ${index + 1} · ${list.name}" +
                                        if (state.selectedPlaylist == list.id)
                                            " ✓"
                                        else ""
                                )
                            }

                            Spacer(Modifier.height(12.dp))
                        }
                    }

                    AdaptiveButton(onClick = { showPlaylistDialog = false }) { Text("Cancelar") }
                }
            }
        }

        if (showSearchDialog) {

            val suggestionChannels = remember(
                cineSection,
                state.movies,
                cachedSeries,
                state.liveChannels,
                state.channels,
                adultsUnlocked
            ) {
                val source = when (cineSection) {
                    CineSection.MOVIES -> state.movies
                    CineSection.SERIES -> cachedSeries?.second.orEmpty()
                    CineSection.LIVE_TV -> state.liveChannels
                    CineSection.IPTV -> state.channels
                    CineSection.CONTINUE_WATCHING -> emptyList()
                }

                source.filter {
                    adultsUnlocked || !isAdultChannel(it)
                }
            }

            SearchDialog(
                initial = state.query,
                suggestionChannels = suggestionChannels,
                onDismiss = { showSearchDialog = false },
                onSearch = { query ->
                    showSearchDialog = false
                    agenda = false
                    vm.setQuery(query)
                },
            )
        }
    }
}
