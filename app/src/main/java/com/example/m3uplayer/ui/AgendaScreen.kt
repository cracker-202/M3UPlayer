package com.example.m3uplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.*
import com.example.m3uplayer.data.Channel
import java.util.Calendar
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable internal fun AgendaScreen(
    state:UiState, playing:Boolean, close:()->Unit, onNavigate:(CineSection)->Unit,
    search:()->Unit, refresh:()->Unit, loadList:suspend (String,Boolean)->List<Channel>,
    scores:suspend (String,Boolean)->Schedule=Fixtures::get,
    play:(List<Channel>,Int)->Unit
) {
    val tv=isTelevision()
    val focus=LocalFocusManager.current
    val inputs=LocalInputModeManager.current
    val remote=if(!tv || playing) Modifier else Modifier.onPreviewKeyEvent { e ->
        if(e.type!=KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val direction=when(e.key) {
            Key.DirectionLeft -> FocusDirection.Left
            Key.DirectionRight -> FocusDirection.Right
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionDown -> FocusDirection.Down
            else -> return@onPreviewKeyEvent false
        }
        focus.moveFocus(direction)
    }
    var day by remember { mutableIntStateOf(0) }
    var sport by remember { mutableStateOf(Sport.ALL) }
    var choice by remember { mutableStateOf<AgendaMode?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var feedApplied by remember { mutableIntStateOf(0) }
    var listsApplied by remember { mutableIntStateOf(0) }
    var today by remember { mutableStateOf(agendaDate(System.currentTimeMillis(),"yyyyMMdd")) }
    val dates=remember(today) { List(7){ n-> Calendar.getInstance().apply {add(Calendar.DATE,n)}.timeInMillis } }
    val key=agendaDate(dates[day],"yyyyMMdd")
    var result by remember(key){mutableStateOf<Schedule?>(null)}
    var fetching by remember(key){mutableStateOf(true)}
    var selected by remember { mutableStateOf<Fixture?>(null) }
    var browseSports by remember { mutableStateOf(false) }
    var directory by remember(state.playlists,state.livePlaylistUrl,state.playlistUrl){mutableStateOf(AgendaChannels())}
    var indexing by remember {mutableStateOf(true)}
    var searchOpen by remember {mutableStateOf(false)}
    var query by remember(selected?.id,browseSports){mutableStateOf("")}
    var lost by remember {mutableIntStateOf(0)}
    val tabs=remember {List(7){FocusRequester()}}
    val first=remember {FocusRequester()}
    val manualSearch=remember {FocusRequester()}
    val lastGame=remember {FocusRequester()}
    var lastId by remember {mutableStateOf<String?>(null)}
    val showPicker=selected!=null || browseSports
    fun dismissPicker() { selected=null; browseSports=false; searchOpen=false }
    fun changeDay(newDay:Int) {
        dismissPicker()
        day=newDay
        choice=if(newDay==0) AgendaMode.DAY else AgendaMode.NEXT
        lastId=null
    }
    fun reload() { tick++; refresh() }
    BackHandler(!playing && !searchOpen) {
        if(query.isNotBlank()) query=""
        else if(showPicker) dismissPicker() else close()
    }
    LaunchedEffect(key,tick,playing) {
        if(playing) return@LaunchedEffect
        while(isActive) {
            val localDate=agendaDate(System.currentTimeMillis(),"yyyyMMdd")
            if(localDate!=today) {
                today=localDate
                return@LaunchedEffect
            }
            fetching=true
            result=scores(key,tick!=feedApplied)
            feedApplied=tick
            fetching=false
            delay(if(day==0) 30000L else 60000L)
        }
    }
    LaunchedEffect(state.playlists,state.livePlaylistUrl,state.playlistUrl,state.liveChannels,state.channels,tick) {
        val forceLists=tick!=listsApplied
        indexing=true
        lost=0
        val sources=state.playlists.filter{it.enabled}.map {it.url}.distinct()
        val names=state.playlists.filter{it.enabled}.associate {it.url to it.name}
        val builder=AgendaChannels.Builder()
        directory=withContext(Dispatchers.Default) {
            builder.add(state.liveChannels,"TV en vivo")
            if(state.playlistUrl in sources) builder.add(state.channels,names[state.playlistUrl]?:"IPTV")
            builder.snapshot()
        }
        val gate=Semaphore(2)
        val remaining=sources.filter { it!=state.livePlaylistUrl &&
            (it!=state.playlistUrl || state.channels.isEmpty() || forceLists) }
        val jobs=remaining.map { url ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    try {loadList(url,forceLists)}
                    catch(e:CancellationException){throw e}
                    catch(_:Exception){null}
                }
            }
        }
        for((pos,job) in jobs.withIndex()) {
            val batch=job.await()
            if(batch==null) lost++ else {
                directory=withContext(Dispatchers.Default) {
                    builder.add(batch,names[remaining[pos]]?:"IPTV")
                    builder.snapshot()
                }
            }
        }
        listsApplied=tick
        indexing=false
    }
    val index=directory.sporting
    val fixture=selected?.let { current -> result?.games?.firstOrNull { it.id==current.id } ?: current }
    val matches=remember(directory,result,fixture){
        (listOfNotNull(fixture)+result?.games.orEmpty()).associate { game ->
            game.id to fixtureMatches(game,directory.stations)
        }
    }
    val suggested=matches[fixture?.id].orEmpty()
    var manualResults by remember(directory,query){mutableStateOf<List<Channel>?>(null)}
    LaunchedEffect(directory,query) {
        if(query.isNotBlank()) manualResults=withContext(Dispatchers.Default){directory.search(query)}
    }
    val options=when {
        query.isNotBlank() -> manualResults.orEmpty()
        fixture!=null -> suggested
        browseSports -> index
        else -> emptyList()
    }
    val reading=indexing || state.liveLoading || (state.loading && state.playlistUrl!=null)
    val missing=fixture!=null && query.isBlank() && suggested.isEmpty()
    val canSearch=missing && !reading
    val partial=lost>0 || state.liveError!=null || (state.playlistUrl!=null && state.error!=null)
    val sportGames=remember(result,sport) {result?.games.orEmpty().bySport(sport)}
    val live=remember(sportGames) {sportGames.byMode(AgendaMode.LIVE)}
    val upcoming=remember(sportGames) {sportGames.byMode(AgendaMode.NEXT)}
    val mode=choice ?: when {
        live.isNotEmpty() -> AgendaMode.LIVE
        upcoming.isNotEmpty() -> AgendaMode.NEXT
        else -> AgendaMode.DAY
    }
    val games=when(mode) {
        AgendaMode.LIVE -> live
        AgendaMode.NEXT -> upcoming
        AgendaMode.DAY -> sportGames
    }
    val pickerList=rememberLazyListState()
    val list=rememberLazyListState()
    LaunchedEffect(key,sport,choice){list.scrollToItem(0)}
    LaunchedEffect(showPicker,query,browseSports,selected?.id){pickerList.scrollToItem(0)}
    LaunchedEffect(tv,showPicker,playing,options.isEmpty(),query,canSearch,searchOpen) {
        if(tv && !playing && !searchOpen) {
            inputs.requestInputMode(InputMode.Keyboard)
            withFrameNanos { }
            if(canSearch) {
                runCatching {manualSearch.requestFocus()}.onFailure {tabs[day].requestFocus()}
            } else if(showPicker && options.isNotEmpty()) {
                pickerList.scrollToItem(0)
                withFrameNanos { }
                runCatching {first.requestFocus()}.onFailure {tabs[day].requestFocus()}
            } else if(!showPicker && lastId!=null && games.any{it.id==lastId}) {
                val pos=games.indexOfFirst{it.id==lastId}
                if(pos>=0 && list.layoutInfo.visibleItemsInfo.none{it.index==pos}) list.scrollToItem(pos)
                withFrameNanos { }
                runCatching {lastGame.requestFocus()}.onFailure {tabs[day].requestFocus()}
            } else tabs[day].requestFocus()
        }
    }
    if(searchOpen) SearchDialog(initial=query,suggestionChannels=directory.channels,
        onDismiss={searchOpen=false},onSearch={query=it.trim();searchOpen=false})
    val swipe=if(tv || playing || showPicker) Modifier else Modifier.agendaDaySwipe(day) {
        if(it!=day) changeDay(it)
    }
    val signalCount=(if(index.size==1) "1 señal" else "${index.size} señales")+(if(indexing) "…" else if(lost>0) " · parcial" else "")
    BoxWithConstraints(Modifier.fillMaxSize().background(AgendaNavy).then(swipe).then(remote)) {
        val small=maxHeight<445.dp || maxWidth<850.dp
        val tiny=maxHeight<325.dp
        val font=if(maxWidth<680.dp) 11 else if(small) 12 else 15
        val gap=if(small) 4.dp else 7.dp
        val bar=if(tv) 37.dp else if(tiny) 36.dp else 42.dp
        val banner=if(tiny) 44.dp else if(small) 56.dp else (maxHeight*0.18f).coerceIn(68.dp,104.dp)
        val rowHeight=if(small) 50.dp else (maxHeight*0.107f).coerceIn(55.dp,70.dp)
        Column(Modifier.fillMaxSize().padding(horizontal=if(small) 10.dp else 18.dp)) {
            AgendaMasthead(small,onNavigate,search)
            AgendaBanner(banner,font,showPicker) {if(showPicker) dismissPicker() else close()}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(gap)) {
                dates.forEachIndexed { n,t ->
                    val date=remember(t){agendaDate(t,"EEE d MMM").replace(".","").replaceFirstChar{it.uppercase()}}
                    AgendaTile(Modifier.weight(1f).height(if(small)bar else 45.dp)
                        .focusRequester(tabs[n]).testTag("day-$n"),day==n,action={changeDay(n)}) {
                        AgendaLabel(when(n){0->"Hoy\n"+date;1->"Mañana\n"+date;else->date},size=font-1,lines=2)
                    }
                }
            }
            Spacer(Modifier.height(gap))
            if(showPicker) {
                val teams=fixture?.let { listOf(it.home,it.away).filter{n->n.isNotBlank()}.joinToString(" vs ") }.orEmpty()
                val info=when {
                    query.isNotBlank() -> "Búsqueda manual · $query · ${options.size} resultados"
                    fixture==null -> "Canales deportivos"
                    missing -> "$teams · ${fixture.league}"
                    else -> teams+" · "+fixture.networks.joinToString(" / ").ifBlank{"Sin señal anunciada"}
                }
                Row(Modifier.fillMaxWidth().height(bar),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(gap)) {
                    AgendaLabel(info,Modifier.weight(1f),font-1,AgendaDim,2)
                    if(!missing) {
                        AgendaTile(Modifier.fillMaxHeight().testTag("search-channels"),action={searchOpen=true}) {
                            AgendaLabel("  Buscar  ",size=font-1)
                        }
                    }
                    if(query.isNotBlank()) {
                        AgendaTile(Modifier.fillMaxHeight().testTag("clear-query"),action={query=""}) {
                            AgendaLabel("  Limpiar  ",size=font-1)
                        }
                    }
                    AgendaTile(Modifier.fillMaxHeight(),action={reload()}) { AgendaLabel("  ↻ Actualizar  ",size=font-1) }
                }
                Spacer(Modifier.height(gap))
                if(canSearch && fixture!=null) {
                    NoMatchingSignal(Modifier.weight(1f).fillMaxWidth(),fixture,partial,font,manualSearch) {
                        searchOpen=true
                    }
                } else if(options.isEmpty()) {
                    val text=when {
                        query.isNotBlank() && manualResults==null -> "Buscando canales…"
                        reading -> "Leyendo listas…"
                        query.isNotBlank() -> "Sin resultados para esta búsqueda."
                        else -> "Sin canales deportivos en las listas habilitadas."
                    }
                    Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center) {
                        AgendaLabel(text,size=font,tint=AgendaDim)
                    }
                } else LazyColumn(Modifier.weight(1f),state=pickerList,verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    itemsIndexed(options,key={_,ch->ch.url}) { i,ch ->
                        AgendaTile(Modifier.fillMaxWidth().height(48.dp).testTag("channel-$i")
                            .then(if(i==0)Modifier.focusRequester(first) else Modifier),action={play(options,i)}) {
                            AgendaMark(ch.logo)
                            AgendaLabel(ch.name,Modifier.weight(1f),font)
                            AgendaLabel(channelRegion(ch)?:"Sin región",Modifier.weight(0.44f),font-2,if(ch in suggested) AgendaGold else AgendaDim)
                            AgendaLabel(directory.sources[ch.url]?:"IPTV",Modifier.weight(0.52f),font-2,AgendaDim)
                            AgendaLabel("▶",Modifier.padding(horizontal=15.dp),font,AgendaGold)
                        }
                    }
                }
            } else {
                SportBar(font,bar,sport) {
                    if(sport!=it) { sport=it;lastId=null }
                }
                Spacer(Modifier.height(gap))
                val notice=when {
                    result?.unavailable==true -> "Sin conexión con la agenda"
                    (result?.failures?:0)>0 -> "Cobertura parcial"
                    else -> ""
                }
                ModeBar(font,bar,mode,if(day==0 && result!=null && result?.unavailable!=true)live.size else null,
                    notice,fetching && (result==null || tick!=feedApplied),signalCount,
                    select={ pressed ->
                        if(pressed==AgendaMode.LIVE) day=0
                        choice=pressed
                        lastId=null
                    },signals={browseSports=true;lastId=null},refresh={reload()})
                Spacer(Modifier.height(gap))
                if(games.isEmpty()) {
                    val message=when {
                        result==null -> "Cargando agenda…"
                        result?.unavailable==true -> "No se pudo actualizar. Reintentá o abrí las señales."
                        (result?.failures?:0)>0 -> "Sin resultados confirmados. Probá actualizar la agenda."
                        mode==AgendaMode.LIVE -> "Sin eventos en vivo. Consultá los próximos eventos."
                        mode==AgendaMode.NEXT -> "No hay más eventos programados para este día."
                        else -> "No hay eventos programados para esta fecha."
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().testTag("empty"),contentAlignment=Alignment.Center) {
                        AgendaLabel(message,Modifier.padding(horizontal=10.dp),font,AgendaDim,lines=2)
                    }
                } else LazyColumn(Modifier.weight(1f).testTag("games"),state=list,
                    verticalArrangement=Arrangement.spacedBy(gap),contentPadding=PaddingValues(bottom=9.dp)) {
                    items(games,key={it.id}) { game ->
                        val signals=matches[game.id].orEmpty()
                        val direct=signals.size==1 && !game.done && game.networks.any {
                            station(it)==station(signals.first().name) && (region(it)==null || region(it)==channelRegion(signals.first()))
                        }
                        FixtureRow(game,signals,font,Modifier.fillMaxWidth().height(rowHeight)
                            .then(if(lastId==game.id) Modifier.focusRequester(lastGame) else Modifier)) {
                            lastId=game.id
                            if(direct) play(signals,0)
                            else { browseSports=false; selected=game }
                        }
                    }
                }
            }
        }
    }
}

internal fun swipeDay(day:Int, delta:Float, threshold:Float):Int = when {
    delta <= -threshold -> (day+1).coerceAtMost(6)
    delta >= threshold -> (day-1).coerceAtLeast(0)
    else -> day
}

internal fun Modifier.agendaDaySwipe(day:Int, onDay:(Int)->Unit) = pointerInput(day) {
    val threshold=56.dp.toPx()
    var distance=0f
    detectHorizontalDragGestures(
        onDragStart={distance=0f},
        onDragCancel={distance=0f},
        onDragEnd={onDay(swipeDay(day,distance,threshold))},
        onHorizontalDrag={change,dx -> change.consume(); distance+=dx}
    )
}
