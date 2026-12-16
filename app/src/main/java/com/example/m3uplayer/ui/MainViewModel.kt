package com.example.m3uplayer.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.m3uplayer.data.Channel
import com.example.m3uplayer.data.CatalogCache
import com.example.m3uplayer.data.CatalogClassifier
import com.example.m3uplayer.data.ChannelRepository
import com.example.m3uplayer.data.PlaylistException
import com.example.m3uplayer.data.Prefs
import com.example.m3uplayer.data.RemoteConfig
import com.example.m3uplayer.data.RemotePlaylist
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

data class UiState(
    val ready: Boolean = false,
    val activated: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val playlistUrl: String? = null,
    val selectedPlaylist: String = "",
    val playlists: List<RemotePlaylist> = emptyList(),
    val playbackRevision: Int = 0,
    val channels: List<Channel> = emptyList(),
    val liveChannels: List<Channel> = emptyList(),
    val liveLoading: Boolean = false,
    val liveError: String? = null,
    val livePlaylistUrl: String? = null,

    val movies: List<Channel> = emptyList(),
    val series: List<Channel> = emptyList(),
    val catalogLoading: Boolean = false,
    val catalogUpdating: Boolean = false,
    val catalogProgress: Int = 0,
    val catalogUpdateMessage: String? = null,

    val catalogError: String? = null,
    val favorites: Set<String> = emptySet(),
    val lastChannelId: String? = null,
    val query: String = "",
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = Prefs(app)
    private val catalogClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()
    private val catalogCache = CatalogCache(
        app.applicationContext,
        catalogClient
    )
    private val repository = ChannelRepository(
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build(),
        app.applicationContext
    )

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var loadJob: Job? = null
    private var liveJob: Job? = null
    private var liveTvSource = ""
    private var loadedLiveSource = ""
    private val panelRefresh = kotlinx.coroutines.channels.Channel<Unit>(
        kotlinx.coroutines.channels.Channel.CONFLATED
    )

    suspend fun waitForPanelRefresh() {
        kotlinx.coroutines.withTimeoutOrNull(30_000L) { panelRefresh.receive() }
    }

    fun retryPanel() {
        if (!_ui.value.activated) return
        _ui.update { state ->
            state.copy(
                loading = state.playlistUrl == null || state.loading,
                liveLoading = state.livePlaylistUrl == null || state.liveLoading,
                error = if (state.playlistUrl == null) null else state.error,
                liveError = if (state.livePlaylistUrl == null) null else state.liveError
            )
        }
        panelRefresh.trySend(Unit)
    }

    private fun fetchLiveTv(url: String, force: Boolean = false) {
        if (!force && liveJob?.isActive == true &&
            _ui.value.livePlaylistUrl == url) return

        liveJob?.cancel()

        if (url.isBlank()) {
            liveJob = viewModelScope.launch {
                prefs.setLastValidLiveUrl(null)
            }
            loadedLiveSource = ""
            _ui.update {
                it.copy(
                    liveChannels = emptyList(),
                    liveLoading = false,
                    liveError = "El panel no tiene una lista de TV en vivo habilitada.",
                    livePlaylistUrl = null
                )
            }
            return
        }

        if (!_ui.value.activated) return

        _ui.update {
            it.copy(
                liveLoading = true,
                liveError = null,
                livePlaylistUrl = url
            )
        }

        liveJob = viewModelScope.launch {
            try {
                if (_ui.value.liveChannels.isEmpty()) {
                    val previous = prefs.lastValidLiveUrl.first()

                    if (!previous.isNullOrBlank()) {
                        val backup = repository.readCached(previous)

                        if (!backup.isNullOrEmpty() &&
                            url == liveTvSource) {
                            _ui.update {
                                it.copy(liveChannels = backup)
                            }
                        }
                    }
                }

                val channels = repository.load(
                    url, forceRefresh = force
                )

                if (channels.isEmpty()) {
                    throw IOException("Lista vacia")
                }

                if (url == liveTvSource) {
                    if (!repository.readCached(url).isNullOrEmpty()) {
                        prefs.setLastValidLiveUrl(url)
                    }

                    loadedLiveSource = url
                    _ui.update {
                        it.copy(
                            liveChannels = channels,
                            liveLoading = false,
                            liveError = null
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (url == liveTvSource) {
                    _ui.update {
                        it.copy(
                            liveLoading = false,
                            liveError = "No se pudo actualizar TV en vivo"
                        )
                    }
                }
            }
        }
    }

    init {
        iniciarActualizacionAutomatica()
        viewModelScope.launch {
            prefs.favorites.collect { favs -> _ui.update { it.copy(favorites = favs) } }
        }
        viewModelScope.launch {
            prefs.lastChannel.collect { id -> _ui.update { it.copy(lastChannelId = id) } }
        }
        viewModelScope.launch {
            val activated = prefs.activated.first()
            val selected = prefs.selectedPlaylist.first()
            _ui.update {
                it.copy(
                    ready = true,
                    activated = activated,
                    selectedPlaylist = selected
                )
            }
        }
    }

    fun applyRemoteConfig(config: RemoteConfig?) {
        val old = _ui.value

        if (!old.ready) return

        if (config == null) {
            loadJob?.cancel()
            liveJob?.cancel()
            liveTvSource = ""
            loadedLiveSource = ""

            _ui.update {
                it.copy(
                    livePlaylistUrl = null,
                    liveLoading = false,
                    liveChannels = emptyList(),
                    liveError = "No se pudo obtener la configuración del panel.",
                    playlists = emptyList(),
                    playlistUrl = null,
                    channels = emptyList(),
                    loading = false,
                    playbackRevision = it.playbackRevision +
                        if (old.playlistUrl != null) 1 else 0,
                    error = "No se pudo obtener la configuración del panel."
                )
            }
            return
        }

        val liveChanged = liveTvSource != config.liveTvUrl
        liveTvSource = config.liveTvUrl

        if (liveChanged || loadedLiveSource != liveTvSource ||
            _ui.value.liveChannels.isEmpty()) {
            fetchLiveTv(liveTvSource)
        }

        val selected = config.playlists.firstOrNull {
            it.id == old.selectedPlaylist
        } ?: config.playlists.first {
            it.id == config.defaultPlaylistId
        }

        val changed = old.playlistUrl != selected.url ||
            old.selectedPlaylist != selected.id

        if (changed) loadJob?.cancel()

        _ui.update {
            it.copy(
                playlists = config.playlists,
                selectedPlaylist = selected.id,
                playlistUrl = selected.url,
                channels = if (changed) emptyList() else it.channels,
                loading = if (changed) old.activated else it.loading,
                playbackRevision = it.playbackRevision +
                    if (changed) 1 else 0,
                error = if (changed) null else it.error
            )
        }

        if (old.selectedPlaylist != selected.id) {
            viewModelScope.launch {
                prefs.setSelectedPlaylist(selected.id)
            }
        }

        if (changed && old.activated) fetch(selected.url)
    }

    fun activate() {
        if (_ui.value.activated) return

        viewModelScope.launch {
            prefs.setActivated(true)
            _ui.update { it.copy(activated = true) }
            _ui.value.playlistUrl?.let { fetch(it) }
            fetchLiveTv(liveTvSource)
        }
    }

    fun selectIntegratedPlaylist(id: String) {
        val selected = _ui.value.playlists.firstOrNull {
            it.id == id
        } ?: return

        if (_ui.value.selectedPlaylist == id &&
            _ui.value.playlistUrl == selected.url) return

        loadJob?.cancel()

        viewModelScope.launch {
            prefs.setSelectedPlaylist(id)
        }

        _ui.update {
            it.copy(
                selectedPlaylist = id,
                playlistUrl = selected.url,
                query = "",
                loading = true,
                error = null,
                channels = emptyList(),
                playbackRevision = it.playbackRevision + 1
            )
        }

        if (_ui.value.activated) fetch(selected.url)
    }

    fun loadPlaylist(url: String) {
        val selected = _ui.value.playlists.firstOrNull {
            it.url == url.trim()
        } ?: return

        selectIntegratedPlaylist(selected.id)
    }

    internal suspend fun agendaChannels(url: String, force: Boolean): List<Channel> {
        val state = _ui.value
        if (!state.activated || state.playlists.none { it.enabled && it.url == url }) return emptyList()
        return repository.load(url, forceRefresh = force)
    }

    fun refresh() {
        if (!_ui.value.activated) return
        fetchLiveTv(liveTvSource, force = true)
        _ui.value.playlistUrl?.let {
            fetch(it, forceRefresh = true)
        }
    }

    private var catalogJob: Job? = null

    private val catalogUpdater =
        com.example.m3uplayer.data.CatalogUpdater(
            getApplication<Application>()
        )

    private val catalogVersion =
        com.example.m3uplayer.data.CatalogVersion(
            getApplication<Application>()
        )

    private fun iniciarActualizacionAutomatica() {
        viewModelScope.launch {
            _ui.first { it.ready && it.activated }

            delay(5000)

            while (true) {
                if (_ui.value.activated) {
                    updateCatalog(automatic = true)
                }

                delay(30 * 60 * 1000L)
            }
        }
    }

    fun updateCatalog() {
        updateCatalog(automatic = false)
    }

    private fun updateCatalog(automatic: Boolean) {
        if (!_ui.value.activated ||
            _ui.value.catalogUpdating) return

        _ui.update {
            it.copy(
                catalogUpdating = true,
                catalogProgress = 0,
                catalogUpdateMessage = if (automatic) null else "Buscando actualizaciones..."
            )
        }

        viewModelScope.launch {
            var temp: java.io.File? = null
            var catalogChanged = false

            try {
                catalogJob?.join()

                val manifest = catalogUpdater.check()

                val installed = kotlinx.coroutines.withContext(
                    kotlinx.coroutines.Dispatchers.IO
                ) {
                    catalogVersion.isInstalled(manifest)
                }

                if (installed) {
                    catalogVersion.save(manifest)

                    _ui.update {
                        it.copy(
                            catalogUpdateMessage =
                                if (automatic) null else "Ya tienes el catalogo actualizado"
                        )
                    }
                } else {
                    _ui.update {
                        it.copy(
                            catalogUpdateMessage =
                                "Descargando catalogo..."
                        )
                    }

                    val downloaded = catalogUpdater.download(
                        manifest
                    ) { progress ->
                        _ui.update {
                            it.copy(catalogProgress = progress)
                        }
                    }

                    temp = downloaded

                    catalogCache.installUpdate(downloaded)
                    catalogChanged = true
                    catalogVersion.save(manifest)

                    _ui.update {
                        it.copy(
                            catalogUpdateMessage =
                                "Catalogo descargado correctamente"
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        catalogUpdateMessage =
                            "Error al actualizar: " +
                            (e.message ?: "Error desconocido")
                    )
                }
            } finally {
                temp?.delete()

                _ui.update {
                    it.copy(catalogUpdating = false)
                }
            }

            if (catalogChanged || !automatic) {
                loadCatalog(
                    com.example.m3uplayer.data.CatalogSource.URL
                )
            }
        }
    }


    fun clearCatalog() {
        catalogJob?.cancel()
        catalogJob = null
        _ui.update {
            it.copy(
                movies = emptyList(),
                series = emptyList(),
                catalogLoading = false,
                catalogError = null
            )
        }
    }

    fun loadCatalog(source: String) {
        if (_ui.value.catalogUpdating) return

        if (!_ui.value.activated) return

        catalogJob?.cancel()
        catalogJob = viewModelScope.launch {
            _ui.update {
                it.copy(catalogLoading = true, catalogError = null)
            }

            try {
                val catalog = catalogCache.load(source, preferCached = true)
                val (movies, series) =
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        CatalogClassifier.classify(catalog)
                    }

                _ui.update {
                    it.copy(

                        movies = movies,
                        series = series,
                        catalogLoading = false
                    )
                }

                if (catalogCache.needsRefresh()) {
                    try {
                        val updated = catalogCache.load(source)

                        val (newMovies, newSeries) =
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                CatalogClassifier.classify(updated)
                            }

                        _ui.update {
                            it.copy(

                                movies = newMovies,
                                series = newSeries
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Conservamos el catalogo anterior.
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        catalogLoading = false,
                        catalogError = e.message ?: "Error al cargar catálogo"
                    )
                }
            }
        }
    }

    fun setQuery(query: String) {
        _ui.update { it.copy(query = query) }
    }

    fun toggleFavorite(channel: Channel) {
        viewModelScope.launch { prefs.toggleFavorite(channel.id) }
    }

    fun onWatched(channel: Channel) {
        viewModelScope.launch { prefs.setLastChannel(channel.id) }
    }

    private fun fetch(
        url: String,
        forceRefresh: Boolean = false
    ) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            try {
                val cached = repository.readCached(url)

                if (cached != null) {
                    _ui.update {
                        it.copy(loading = false, channels = cached)
                    }

                    if (!forceRefresh && !repository.needsRefresh(url)) {
                        return@launch
                    }
                }

                val list = repository.load(url, forceRefresh)

                _ui.update {
                    it.copy(loading = false, channels = list)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(loading = false, channels = emptyList(), error = describe(e)) }
            }
        }
    }

    private fun describe(e: Exception): String = when (e) {
        is PlaylistException -> e.message ?: GENERIC_ERROR
        is UnknownHostException -> "No hay conexión a internet o la dirección no existe."
        is SocketTimeoutException -> "La lista tardó demasiado en responder."
        is IllegalArgumentException -> "La dirección de la lista no es válida."
        is IOException -> "No se pudo descargar la lista. Revisa tu conexión."
        else -> GENERIC_ERROR
    }

    private companion object {
        const val GENERIC_ERROR = "Ocurrió un error inesperado al cargar la lista."
    }
}
