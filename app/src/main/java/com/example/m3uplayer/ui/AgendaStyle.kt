package com.example.m3uplayer.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import com.example.m3uplayer.R
import com.example.m3uplayer.data.Channel
import java.text.SimpleDateFormat
import java.util.*

internal val AgendaNavy=Color(0xff050a1c)
private val navy=Color(0xff151f39)
private val purple=Color(0xff7d27ed)
private val red=Color(0xffe90923)
internal val AgendaGold=Color(0xffffce3c)
internal val AgendaDim=Color(0xffc3cde4)

@Composable internal fun AgendaLabel(
    s:String, mod:Modifier=Modifier, size:Int=14, tint:Color=Color.White,
    lines:Int=1, strong:Boolean=false, align:TextAlign=TextAlign.Center
) {
    Text(s,mod,color=tint,fontWeight=if(strong) FontWeight.ExtraBold else FontWeight.SemiBold,
        fontSize=size.sp,lineHeight=(size+2).sp,textAlign=align,maxLines=lines,overflow=TextOverflow.Ellipsis)
}

@Composable internal fun AgendaTile(
    mod:Modifier, chosen:Boolean=false, bg:Color=navy, active:Color=purple,
    action:()->Unit, content:@Composable RowScope.()->Unit
) {
    var focus by remember { mutableStateOf(false) }
    val shape=RoundedCornerShape(13.dp)
    val base=if(chosen) active else bg
    val fill=remember(base) {
        Brush.verticalGradient(listOf(lerp(base,Color.White,0.045f),lerp(base,Color.Black,0.11f)))
    }
    val remote=if(isTelevision()) Modifier.focusProperties {canFocus=true} else Modifier
    Row(mod.then(remote).clip(shape).background(fill)
        .border(if(focus) 2.5.dp else 0.7.dp,if(focus) AgendaGold else Color.White.copy(alpha=0.06f),shape)
        .semantics { selected=chosen }.onFocusChanged {focus=it.isFocused}
        .clickable(role=Role.Button, onClick=action),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center,content=content)
}

@Composable internal fun AgendaMark(url:String?,width:Int=30) {
    if(!url.isNullOrBlank()) AsyncImage(model=url,contentDescription=null,modifier=Modifier.size(width.dp))
}

@Composable internal fun NoMatchingSignal(
    mod:Modifier, fixture:Fixture, partial:Boolean, font:Int,
    requester:FocusRequester, search:()->Unit
) {
    val networks=fixture.networks.joinToString(" / ")
    BoxWithConstraints(mod,contentAlignment=Alignment.Center) {
        val compact=maxHeight<135.dp
        val gap=if(compact) 4.dp else 10.dp
        Column(Modifier.fillMaxWidth(0.94f).verticalScroll(rememberScrollState()),
            horizontalAlignment=Alignment.CenterHorizontally) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                AgendaLabel("⚠",Modifier.padding(end=8.dp),font+5,AgendaGold)
                AgendaLabel(if(partial) "Búsqueda incompleta" else "Sin señal coincidente",
                    Modifier.testTag("missing-signal"),font+3,strong=true)
            }
            Spacer(Modifier.height(gap))
            val detail=when {
                partial -> "No se pudieron revisar todas las listas. Podés volver a actualizar."
                networks.isBlank() -> "La agenda no indica qué canal transmite este evento."
                else -> "Señal anunciada · $networks"
            }
            AgendaLabel(detail,size=font,tint=AgendaDim,lines=2)
            Spacer(Modifier.height(gap))
            AgendaTile(Modifier.height(if(compact) 42.dp else 48.dp).widthIn(min=246.dp)
                .focusRequester(requester).testTag("manual-search"),bg=purple,action=search) {
                AgendaLabel("🔍",Modifier.padding(start=16.dp,end=7.dp),font+1)
                AgendaLabel("Buscar en todos los canales",Modifier.padding(end=16.dp),font,strong=true)
            }
        }
    }
}

@Composable private fun LiveDot(pulse:Boolean) {
    val alpha=if(pulse) {
        val transition=rememberInfiniteTransition(label="Directo")
        transition.animateFloat(0.45f,1f,infiniteRepeatable(tween(920),RepeatMode.Reverse),label="Pulso")
    } else null
    Canvas(Modifier.size(if(pulse) 12.dp else 8.dp)) {
        drawCircle(Color.White.copy(alpha=0.25f))
        drawCircle(Color(0xffffe8ac),radius=size.width*0.39f,alpha=alpha?.value ?: 1f)
    }
}

@Composable internal fun AgendaMasthead(
    small:Boolean, onNavigate:(CineSection)->Unit, search:()->Unit
) {
    val font=if(small) 12 else 15
    Row(Modifier.fillMaxWidth().height(if(small)32.dp else 47.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_launcher),null,Modifier.size(if(small)27.dp else 40.dp))
        Spacer(Modifier.width(7.dp))
        Text("ZORRILLO",color=Color.White,fontWeight=FontWeight.Black,fontStyle=FontStyle.Italic,
            fontSize=(if(small) 19 else 26).sp)
        Spacer(Modifier.width(5.dp))
        AgendaLabel("TV",Modifier.background(AgendaGold,RoundedCornerShape(5.dp))
            .padding(horizontal=6.dp,vertical=1.dp),font+4,Color.Black,strong=true)
        Spacer(Modifier.weight(1f))
        PremiumStatus()
    }
    Row(Modifier.fillMaxWidth().height(if(small)39.dp else 40.dp),
        horizontalArrangement=Arrangement.spacedBy(if(small) 5.dp else 10.dp)) {
        CineSection.entries.forEach { section ->
            val title=when(section) {
                CineSection.MOVIES -> "🎬 Películas"
                CineSection.SERIES -> "🍿 Series"
                CineSection.LIVE_TV -> "📡 TV en vivo"
                CineSection.IPTV -> "📺 Listas IPTV"
                CineSection.CONTINUE_WATCHING -> "🕒 Continuar viendo"
            }
            val width=when(section) {
                CineSection.CONTINUE_WATCHING -> 1.5f
                CineSection.SERIES -> 0.82f
                CineSection.IPTV -> 1.13f
                else -> 1.05f
            }
            val current=section==CineSection.LIVE_TV
            AgendaTile(Modifier.weight(width).fillMaxHeight(),current,active=AgendaGold,action={onNavigate(section)}) {
                AgendaLabel(title,size=font,tint=if(current)Color(0xff171124) else Color.White,strong=true)
            }
        }
        AgendaTile(Modifier.weight(0.9f).fillMaxHeight(),bg=Color(0xff6440b7),action=search) {
            AgendaLabel("🔍 Buscar",size=font)
        }
    }
}

@Composable internal fun AgendaBanner(height:Dp, font:Int, picker:Boolean, goBack:()->Unit) {
    Row(Modifier.fillMaxWidth().height(height),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.width(5.dp).height((font+8).dp).background(purple,CircleShape))
                AgendaLabel("ZORRILLO TV",Modifier.padding(start=6.dp),font+3,strong=true)
            }
            AgendaLabel("POWERED BY: skunk sv.",Modifier.padding(start=11.dp),font-3,AgendaGold)
        }
        Image(painterResource(R.drawable.agenda_banner),"Agenda deportiva",
            Modifier.weight(2.32f).fillMaxHeight().drawWithContent {
                drawContent()
                // Feather the artwork into the surrounding navy on different aspect ratios.
                val w=minOf(size.width,size.height*895f/185f)
                val x=(size.width-w)/2
                drawRect(Brush.horizontalGradient(0f to AgendaNavy,0.09f to Color.Transparent,
                    0.91f to Color.Transparent,1f to AgendaNavy,startX=x,endX=x+w))
            },contentScale=ContentScale.Fit)
        Box(Modifier.weight(1f),contentAlignment=Alignment.CenterEnd) {
            AgendaTile(Modifier.fillMaxWidth(0.85f).height(44.dp).testTag("agenda-back"),action=goBack) {
                AgendaLabel(if(picker) "‹  Agenda" else "‹  TV en vivo",size=font,strong=true)
            }
        }
    }
}

@Composable internal fun SportBar(font:Int, height:Dp, sport:Sport, select:(Sport)->Unit) {
    Row(Modifier.fillMaxWidth().height(height),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
        for(item in sportTabs) {
            AgendaTile(Modifier.weight(1f).fillMaxHeight().testTag("sport-"+item.name),
                item==sport,action={select(item)}) {
                if(item==Sport.ALL) {
                    Canvas(Modifier.size((font+1).dp)) {
                        for(x in 0..2) for(y in 0..2) {
                            drawCircle(Color.White,size.width*0.109f,
                                androidx.compose.ui.geometry.Offset((x+0.5f)*size.width/3,(y+0.5f)*size.height/3))
                        }
                    }
                } else AgendaLabel(item.icon,size=font+4)
                Spacer(Modifier.width(6.dp))
                AgendaLabel(item.title,size=font,strong=true)
            }
        }
    }
}

@Composable internal fun ModeBar(
    font:Int,height:Dp,mode:AgendaMode,count:Int?,notice:String,loading:Boolean,signalText:String,
    select:(AgendaMode)->Unit, signals:()->Unit, refresh:()->Unit
) {
    val small=font<14
    Row(Modifier.fillMaxWidth().height(height),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(if(small) 5.dp else 9.dp)) {
        AgendaTile(Modifier.fillMaxHeight().weight(1.15f).testTag("live"),
            mode==AgendaMode.LIVE,active=red,action={select(AgendaMode.LIVE)}) {
            LiveDot(mode==AgendaMode.LIVE && (count ?: 0)>0)
            Spacer(Modifier.width(5.dp))
            AgendaLabel("EN VIVO",size=font,tint=if(mode==AgendaMode.LIVE)Color.White else Color(0xffff7684),strong=true)
            if(count!=null) {
                Spacer(Modifier.width(6.dp))
                AgendaLabel(count.toString(),Modifier.background(Color.White,CircleShape)
                    .padding(horizontal=6.dp,vertical=1.dp).testTag("live-count"),font-1,Color.Black,strong=true)
            }
        }
        AgendaTile(Modifier.fillMaxHeight().weight(1.4f).testTag("next"),
            mode==AgendaMode.NEXT,action={select(AgendaMode.NEXT)}) {
            AgendaLabel("Próximos eventos",size=font-1)
        }
        AgendaLabel(notice,Modifier.weight(if(small) 1.35f else 2.12f),font-2,AgendaGold,2)
        AgendaTile(Modifier.fillMaxHeight().weight(1.02f).testTag("signals"),action=signals) {
            AgendaLabel(signalText,size=font-2,tint=AgendaDim)
        }
        AgendaTile(Modifier.fillMaxHeight().weight(1.04f).testTag("update"),action=refresh) {
            AgendaLabel(if(loading) "↻ Cargando…" else "↻ Actualizar",size=font-1)
        }
    }
}

@Composable private fun VerticalRule() {
    Box(Modifier.width(1.dp).fillMaxHeight(0.66f).background(Color(0xff8692ab)))
}

@Composable private fun MatchTime(game:Fixture,font:Int) {
    val small=font<14
    if(game.live && !game.stale) {
        val stack=small || game.clock.length>4
        val chip:@Composable ()->Unit = {
            Row(Modifier.background(red,CircleShape).padding(horizontal=5.dp,vertical=3.dp),
                verticalAlignment=Alignment.CenterVertically) {
                LiveDot(false)
                AgendaLabel(" EN VIVO",size=font-2,strong=true)
            }
        }
        if(stack) Column(horizontalAlignment=Alignment.CenterHorizontally) {
            chip()
            if(game.clock.isNotBlank()) AgendaLabel(game.clock,size=font-1,strong=true)
        } else Row(verticalAlignment=Alignment.CenterVertically) {
            chip()
            if(game.clock.isNotBlank()) AgendaLabel(game.clock,Modifier.padding(start=6.dp),font+1,strong=true)
        }
    } else {
        val time=remember(game.time) { SimpleDateFormat("hh:mm a",Locale.US).format(Date(game.time)) }
        AgendaLabel(when {
            game.stale -> "Sin actualizar"
            game.done -> "FINAL"
            game.sport==Sport.GOLF -> "Torneo"
            !game.timeValid -> "Por definir"
            else -> time
        },size=font-1,tint=if(game.stale||game.done) AgendaDim else Color.White,lines=2,strong=true)
    }
}

@Composable internal fun FixtureRow(
    game:Fixture, channels:List<Channel>, font:Int, mod:Modifier, action:()->Unit
) {
    val small=font<14
    val mark=if(small) 24 else 34
    AgendaTile(mod.testTag("event-"+game.id),bg=Color(0xff101932),action=action) {
        Spacer(Modifier.width(5.dp))
        Box(Modifier.weight(1.21f),contentAlignment=Alignment.Center) { MatchTime(game,font) }
        VerticalRule()
        Row(Modifier.weight(1.20f).padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically) {
            AgendaMark(game.emblem,mark-3)
            AgendaLabel(game.league,Modifier.weight(1f),font-2,lines=2,strong=true)
        }
        VerticalRule()
        Row(Modifier.weight(3.32f).padding(horizontal=5.dp),verticalAlignment=Alignment.CenterVertically) {
            if(game.sport==Sport.GOLF) {
                AgendaLabel(game.home,Modifier.fillMaxWidth(),font,lines=2,strong=true)
            } else {
                AgendaMark(game.left,mark)
                AgendaLabel(game.home,Modifier.weight(1f),font,lines=2,strong=true)
                val wide=game.score.length>6
                AgendaLabel(game.score,Modifier.weight(if(wide) 0.91f else 0.68f),
                    if(wide)font-1 else if(game.score=="VS")font else font+3,
                    if(game.score=="VS"||game.stale) AgendaDim else Color.White,strong=true)
                AgendaLabel(game.away,Modifier.weight(1f),font,lines=2,strong=true)
                AgendaMark(game.right,mark)
            }
        }
        VerticalRule()
        val ch=channels.firstOrNull()
        val label=when {
            game.done -> "Finalizado"
            channels.size>1 -> "${channels.size} señales"
            else -> ch?.name ?: game.networks.firstOrNull() ?: "Elegir canal"
        }
        Row(Modifier.weight(1.12f).padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically) {
            if(!game.done && channels.size==1) AgendaMark(ch?.logo,if(small)18 else 26)
            AgendaLabel(label,Modifier.weight(1f),font-1,lines=2,strong=true)
        }
        Box(Modifier.padding(end=8.dp).size(if(small) 26.dp else 35.dp)
            .background(if(game.done || channels.isEmpty()) navy else purple,CircleShape),contentAlignment=Alignment.Center) {
            AgendaLabel(when { game.done -> "≡"; channels.isEmpty() -> "🔍"; else -> "▶" },size=font)
        }
    }
}
