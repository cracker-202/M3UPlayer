package com.example.m3uplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import com.example.m3uplayer.R
import com.example.m3uplayer.data.Channel
import java.util.Calendar
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private val purple=Color(0xff7538df)
private val ink=Color(0xff0a0b11)
private val yellow=Color(0xffffcf55)
private val dim=Color(0xffc1c1d0)

@Composable private fun Label(s:String,mod:Modifier=Modifier,size:Int=14,tint:Color=Color.White,lines:Int=1) {
    Text(s,mod,color=tint,fontWeight=FontWeight.SemiBold,fontSize=size.sp,lineHeight=(size+2).sp,
        textAlign=TextAlign.Center,maxLines=lines,overflow=TextOverflow.Ellipsis)
}
@Composable private fun Tile(mod:Modifier, selected:Boolean=false, bg:Color=Color(0xff191b25),
                            action:()->Unit,content:@Composable RowScope.()->Unit) {
    var active by remember { mutableStateOf(false) }
    val shape=RoundedCornerShape(14.dp)
    Row(mod.clip(shape).background(if(selected) purple else bg)
        .border(2.dp,if(active) yellow else Color.Transparent,shape)
        .onFocusChanged {active=it.isFocused}.clickable(role=Role.Button, onClick=action),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center,content=content)
}
@Composable private fun Mark(url:String?,width:Int=32) {
    if(!url.isNullOrBlank()) AsyncImage(model=url,contentDescription=null,modifier=Modifier.size(width.dp))
}
@Composable internal fun AgendaScreen(state:UiState,vm:MainViewModel,playing:Boolean,
                                      close:()->Unit,play:(List<Channel>,Int)->Unit) {
    val tv = isTelevision()
    var day by remember {mutableIntStateOf(0)}
    var tick by remember {mutableIntStateOf(0)}
    var today by remember { mutableStateOf(agendaDate(System.currentTimeMillis(),"yyyyMMdd")) }
    val dates=remember(today) { List(7){ n-> Calendar.getInstance().apply {add(Calendar.DAY_OF_YEAR,n)}.timeInMillis } }
    val key=agendaDate(dates[day],"yyyyMMdd")
    var result by remember(key){mutableStateOf<Schedule?>(null)}
    var fetching by remember(key){mutableStateOf(true)}
    var selected by remember { mutableStateOf<Fixture?>(null) }
    var all by remember {mutableStateOf(false)}
    var index by remember(state.playlists,state.livePlaylistUrl){mutableStateOf<List<Channel>>(emptyList())}
    var indexing by remember {mutableStateOf(true)}
    var sourcesByUrl by remember(state.playlists,state.livePlaylistUrl) { mutableStateOf<Map<String,String>>(emptyMap()) }
    var searchOpen by remember {mutableStateOf(false)}
    var query by remember(selected,all){mutableStateOf("")}
    var lost by remember {mutableIntStateOf(0)}
    val tabs=remember {List(7){FocusRequester()}}
    val first=remember {FocusRequester()}
    val showPicker=selected!=null || all
    BackHandler(!playing && !searchOpen) {
        if(query.isNotBlank()) query=""
        else if(showPicker){selected=null;all=false} else close()
    }
    LaunchedEffect(key,tick,playing) {
        if(playing) return@LaunchedEffect
        var forced=tick>0
        while(isActive) {
            fetching=true
            result=Fixtures.get(key,forced)
            fetching=false
            forced=false
            delay(120000L)
            today=agendaDate(System.currentTimeMillis(),"yyyyMMdd")
        }
    }
    LaunchedEffect(state.playlists,state.livePlaylistUrl,state.liveChannels,state.channels,tick) {
        indexing=true
        lost=0
        val sources=state.playlists.filter{it.enabled}.map {it.url}.distinct()
        val base=withContext(Dispatchers.Default) { sportsOnly(state.liveChannels)+
            if(state.playlistUrl in sources) sportsOnly(state.channels) else emptyList() }
        val labels=mutableMapOf<String,String>()
        val names=state.playlists.associate {it.url to it.name}
        val liveIds=state.liveChannels.mapTo(hashSetOf()){it.url}
        for(ch in base) labels[ch.url]=if(ch.url in liveIds) "TV en vivo" else names[state.playlistUrl]?:"IPTV"
        sourcesByUrl=labels.toMap()
        index=rankSports(base)
        val gate=Semaphore(2)
        val remaining=sources.filter { it!=state.livePlaylistUrl &&
            (it!=state.playlistUrl || state.channels.isEmpty() || tick>0) }
        val jobs=remaining.map { url ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    try {sportsOnly(vm.agendaChannels(url,tick>0))}
                    catch(e:CancellationException){throw e}
                    catch(_:Exception){null}
                }
            }
        }
        for((pos,job) in jobs.withIndex()) {
            val batch=job.await()
            if(batch==null) lost++ else {
                for(ch in batch) if(ch.url !in labels) labels[ch.url]=names[remaining[pos]]?:"IPTV"
                sourcesByUrl=labels.toMap()
                index=withContext(Dispatchers.Default){rankSports(index+batch)}
            }
        }
        indexing=false
    }
    val indexed=remember(index){index.groupBy{station(it.name)}}
    val matches=remember(indexed,result,selected){
        (result?.games.orEmpty()+listOfNotNull(selected)).associate { game ->
            game.id to fixtureMatches(game,indexed)
        }
    }
    val suggested = matches[selected?.id].orEmpty()
    val options=remember(index,selected,suggested,query,sourcesByUrl,all) {
        val rows=if(!all && suggested.isNotEmpty() && query.isBlank()) suggested else index
        val lookup=station(query)
        if(query.isBlank()) rows else rows.filter { ch ->
            val tag=listOf(ch.name, ch.group, channelRegion(ch).orEmpty(), sourcesByUrl[ch.url].orEmpty()).joinToString(" ")
            tag.contains(query,true) || (lookup.isNotBlank() && station(ch.name).contains(lookup))
        }
    }
    val pickerList=rememberLazyListState()
    LaunchedEffect(showPicker,query,all,selected?.id){pickerList.scrollToItem(0)}
    LaunchedEffect(tv,showPicker,playing,options.isEmpty(),query,all) {
        if(tv && !playing) {
            withFrameNanos { }
            if(showPicker && options.isNotEmpty()) {
                pickerList.scrollToItem(0)
                withFrameNanos { }
                runCatching { first.requestFocus() }.onFailure { tabs[day].requestFocus() }
            } else tabs[day].requestFocus()
        }
    }
    if(searchOpen) SearchDialog(initial=query,suggestionChannels=index,
        onDismiss={searchOpen=false},onSearch={query=it.trim();searchOpen=false})
    val list=rememberLazyListState()
    LaunchedEffect(key){list.scrollToItem(0)}
    val swipe = if (tv || playing || showPicker) Modifier else Modifier.agendaDaySwipe(day) { day=it }
    BoxWithConstraints(Modifier.fillMaxSize().background(ink).then(swipe)) {
        val small=maxHeight<350.dp || maxWidth<760.dp
        val font=if(small) 12 else 15
        Column(Modifier.fillMaxSize().padding(horizontal=if(small) 14.dp else 36.dp)) {
            Row(Modifier.fillMaxWidth().height(if(!tv && small) 48.dp else if(small) 57.dp else 87.dp),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.width(5.dp).height(24.dp).background(purple,CircleShape))
                        Label("ZORRILLO TV",Modifier.padding(start=7.dp),font+4)
                    }
                    Label("POWERED BY: skunk sv.",Modifier.padding(start=12.dp),font-2,yellow)
                }
                Image(painterResource(R.drawable.agenda_banner),"Agenda deportiva",Modifier.weight(2.1f).fillMaxHeight())
                Tile(Modifier.weight(1f).height(if(tv) 40.dp else 48.dp),action={
                    if(showPicker){all=false;selected=null}else close()
                }) { Label(if(showPicker) "‹  Agenda" else "‹  TV en vivo",size=font) }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                dates.forEachIndexed { n,t ->
                    val date=agendaDate(t,"EEE d MMM").replace(".","").replaceFirstChar{it.uppercase()}
                    Tile(Modifier.weight(1f).height(if(!tv) 48.dp else if(small) 39.dp else 49.dp).focusRequester(tabs[n]),day==n,
                        action={day=n;selected=null;all=false}) {
                        Label(when(n){0->"Hoy\n"+date;1->"Mañana\n"+date;else->date},size=font-1,lines=2)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(if(tv) 39.dp else 48.dp),verticalAlignment=Alignment.CenterVertically) {
                val info=if(query.isNotBlank()) "$query · ${options.size} resultados" else selected?.let { it.home+" vs "+it.away+"  ·  "+it.networks.joinToString(" / ").ifBlank{"Sin señal anunciada"} }
                    ?: if(all) "Canales deportivos" else when {
                        fetching -> "Actualizando partidos…"
                        result?.failures==12 -> "Sin conexión con la agenda"
                        (result?.failures?:0)>0 -> "Cobertura parcial  ·  Hora local"
                        else -> "Hora local  ·  ESPN"
                    }
                Label(info,Modifier.weight(1f),font-2,dim)
                if(showPicker) {
                    Tile(Modifier.height(if(tv) 36.dp else 48.dp),action={if(query.isBlank())searchOpen=true else query=""}) {
                        Label(if(query.isBlank())"  Buscar  " else "  Limpiar  ",size=font-1)
                    }
                }
                Tile(Modifier.height(if(tv) 32.dp else 48.dp).padding(horizontal=5.dp),action={
                    query=""
                    if(selected!=null && suggested.isNotEmpty()) all=!all
                    else {selected=null;all=true}
                }) {
                    val caption=when {
                        selected!=null && suggested.isNotEmpty() && all -> "${suggested.size} sugeridas"
                        selected!=null && suggested.isNotEmpty() -> "Todas (${index.size})"
                        else -> "${index.size} señales"+(if(indexing) "…" else if(lost>0) " · parcial" else "")
                    }
                    Label("  $caption  ",size=font-1)
                }
                Tile(Modifier.height(if(tv) 32.dp else 48.dp),action={tick++;vm.refresh()}) { Label("  ↻ Actualizar  ",size=font-1) }
            }
            if(showPicker) {
                if(options.isEmpty()) Label(if(query.isNotBlank())"No hay coincidencias" else if(indexing)"Leyendo listas…" else "Sin canales deportivos en las listas habilitadas.",Modifier.fillMaxWidth())
                LazyColumn(Modifier.weight(1f),state=pickerList,verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    itemsIndexed(options,key={_,ch->ch.url}) { i,ch ->
                        Tile(Modifier.fillMaxWidth().height(48.dp).then(if(i==0)Modifier.focusRequester(first) else Modifier),
                            action={play(options,i)}) {
                            Mark(ch.logo)
                            Label(ch.name,Modifier.weight(1f),font)
                            Label(channelRegion(ch)?:"Sin región",Modifier.weight(0.44f),font-2,if(ch in suggested) yellow else dim)
                            Label(sourcesByUrl[ch.url]?:"IPTV",Modifier.weight(0.52f),font-2,dim)
                            Label("▶",Modifier.padding(horizontal=15.dp),font,purple)
                        }
                    }
                }
            } else {
                val games=result?.games.orEmpty()
                if(games.isEmpty()) Label(when {
                    fetching->"Cargando agenda…"
                    (result?.failures?:0)>0->"Sin resultados disponibles. Intenta actualizar o abre las señales."
                    else->"Sin partidos programados en las ligas consultadas."
                },Modifier.fillMaxWidth().padding(top=12.dp),font,dim)
                LazyColumn(Modifier.weight(1f),state=list,verticalArrangement=Arrangement.spacedBy(6.dp),
                    contentPadding=PaddingValues(bottom=12.dp)) {
                    items(games,key={it.id}) { game ->
                        val signals=matches[game.id].orEmpty()
                        val direct=signals.size==1 && !game.done && game.networks.any {
                            station(it)==station(signals.first().name) && (region(it)==null || region(it)==channelRegion(signals.first()))
                        }
                        Tile(Modifier.fillMaxWidth().height(if(small) 50.dp else 63.dp),bg=Color(0xff13141e),action={
                            if(direct) play(signals,0)
                            else {all=false; selected=game}
                        }) {
                            Box(Modifier.width(6.dp).fillMaxHeight().background(purple))
                            Column(Modifier.weight(1.12f),horizontalAlignment=Alignment.CenterHorizontally) {
                                Label(agendaDate(game.time,"hh:mm a").uppercase().replace(".","").replace(" ",""),size=font)
                                if(game.live) Label("  ● EN VIVO  ",Modifier.background(Color(0xffdc1629),CircleShape),font-3)
                                else if(game.done) Label("FINAL",size=font-3,tint=dim)
                            }
                            Row(Modifier.weight(1.36f),verticalAlignment=Alignment.CenterVertically) {
                                Mark(game.emblem,if(small)22 else 30)
                                Label(game.league,Modifier.weight(1f),font-2,lines=2)
                            }
                            Box(Modifier.width(1.dp).height(25.dp).background(Color.Gray))
                            Spacer(Modifier.width(6.dp))
                            Mark(game.left,if(small)24 else 34)
                            Label(game.home,Modifier.weight(1.18f),font,lines=2)
                            Label(game.score,Modifier.weight(0.65f),font-2,dim,2)
                            Label(game.away,Modifier.weight(1.18f),font,lines=2)
                            Mark(game.right,if(small)24 else 34)
                            Spacer(Modifier.width(6.dp))
                            Box(Modifier.width(1.dp).height(25.dp).background(Color.Gray))
                            Row(Modifier.weight(1.55f),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                                val ch=signals.firstOrNull()
                                Mark(ch?.logo,26)
                                Label(if(game.done) "Finalizado" else if(signals.size>1) "${signals.size} señales" else ch?.name?:game.networks.firstOrNull()?:"Elegir canal",Modifier.weight(1f),font-2,lines=2)
                            }
                            Box(Modifier.padding(end=9.dp).size(32.dp).background(purple,CircleShape),contentAlignment=Alignment.Center) {
                                Label(if(direct)"▶" else "≡",size=15)
                            }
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
