package com.example.m3uplayer.ui

import com.example.m3uplayer.data.Channel
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

internal enum class Sport(val title:String, val icon:String) {
    ALL("Todos","⠿"), SOCCER("Fútbol","⚽"), NBA("NBA","🏀"), NFL("NFL","🏈"),
    GOLF("Golf","⛳"), UFC("UFC","🥊"), MLB("MLB","⚾")
}
internal val sportTabs = listOf(Sport.ALL, Sport.SOCCER, Sport.NBA, Sport.NFL, Sport.GOLF, Sport.UFC)
internal enum class AgendaMode { DAY, LIVE, NEXT }

internal data class Fixture(
    val id:String, val time:Long, val league:String, val emblem:String,
    val home:String, val away:String, val left:String, val right:String,
    val live:Boolean, val done:Boolean, val score:String, val networks:List<String>,
    val sport:Sport=Sport.SOCCER, val clock:String="", val endDay:String="",
    val stale:Boolean=false, val timeValid:Boolean=true
)
internal data class Schedule(val games:List<Fixture>, val failures:Int, val total:Int=Fixtures.leagues.size) {
    val unavailable get() = failures == total && total > 0
}
internal fun agendaDate(t:Long, pattern:String) =
    SimpleDateFormat(pattern,Locale("es","MX")).format(Date(t))

internal fun List<Fixture>.bySport(sport:Sport) = if (sport == Sport.ALL) this else filter { it.sport == sport }
internal fun List<Fixture>.byMode(mode:AgendaMode) = when(mode) {
    AgendaMode.DAY -> this
    AgendaMode.LIVE -> filter { it.live && !it.done && !it.stale }
    AgendaMode.NEXT -> filter { !it.live && !it.done && !it.stale }
}

private fun JSONObject.str(key:String) = if (isNull(key)) "" else optString(key).trim()
private fun JSONArray?.objects() = (0 until (this?.length() ?: 0)).mapNotNull { this?.optJSONObject(it) }

internal object Fixtures {
    val leagues=linkedMapOf(
        "soccer/mex.1" to "Liga MX", "soccer/esp.1" to "LaLiga",
        "soccer/uefa.champions" to "Champions", "soccer/eng.1" to "Premier League",
        "basketball/nba" to "NBA", "football/nfl" to "NFL", "baseball/mlb" to "MLB",
        "soccer/usa.1" to "MLS", "soccer/ita.1" to "Serie A", "soccer/ger.1" to "Bundesliga",
        "soccer/uefa.europa" to "Europa League", "soccer/fifa.world" to "Mundial",
        "golf/pga" to "PGA Tour", "mma/ufc" to "UFC"
    )
    private val http=OkHttpClient.Builder().callTimeout(8,TimeUnit.SECONDS).build()
    private val gate=Semaphore(4)
    private data class CacheEntry(val at:Long, val rows:List<Fixture>)
    private val cache=object:LinkedHashMap<String,CacheEntry>(120,0.75f,true) {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,CacheEntry>?) = size>112
    }

    // Stop the call as soon as the user changes day or starts the player.
    private suspend fun download(path:String, range:String):String = suspendCancellableCoroutine { cont ->
        val url="https://site.api.espn.com/apis/site/v2/sports/$path/scoreboard?dates=$range&limit=100"
        val call=http.newCall(Request.Builder().url(url).build())
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object:Callback {
            override fun onFailure(call:Call,e:IOException) { cont.resumeWithException(e) }
            override fun onResponse(call:Call,response:Response) {
                val body=runCatching {
                    response.use { check(it.isSuccessful){"HTTP ${it.code}"}; requireNotNull(it.body).string() }
                }
                cont.resumeWith(body)
            }
        })
    }

    // Include adjacent provider days. Only the local day is displayed, including live overtime.
    internal fun range(day:String):String {
        val fmt=SimpleDateFormat("yyyyMMdd",Locale.US)
        val cal=Calendar.getInstance().apply { time=requireNotNull(fmt.parse(day)); add(Calendar.DATE,-1) }
        val from=fmt.format(cal.time)
        cal.add(Calendar.DATE,2)
        return from+"-"+fmt.format(cal.time)
    }
    internal fun forDay(rows:List<Fixture>, day:String, now:Long):List<Fixture> {
        val today=agendaDate(now,"yyyyMMdd")
        val local=SimpleDateFormat("yyyyMMdd",Locale.US)
        val utc=SimpleDateFormat("yyyyMMdd",Locale.US).apply { timeZone=TimeZone.getTimeZone("UTC") }
        return rows.mapNotNull { g ->
            if (g.sport == Sport.GOLF) {
                // Tournament dates are calendar dates. Do not shift midnight to the previous night.
                val start=utc.format(Date(g.time))
                if (day < start || day > g.endDay.ifEmpty { start }) null
                else if (day > today && g.done) null
                else if (day > today) g.copy(live=false, clock="", score="", timeValid=false) else g
            } else {
                val localDay=local.format(Date(g.time))
                if (localDay==day || (day==today && g.live && localDay<day && now-g.time<86400000L)) g else null
            }
        }
    }

    // Team feeds accept single dates. Include the edge of the local day in Eastern
    // time and check for games carrying past midnight early in the morning.
    internal fun teamDates(day:String, now:Long):List<String> {
        val local=SimpleDateFormat("yyyyMMdd",Locale.US)
        val source=SimpleDateFormat("yyyyMMdd",Locale.US).apply {
            timeZone=TimeZone.getTimeZone("America/New_York")
        }
        val start=Calendar.getInstance().apply {time=requireNotNull(local.parse(day))}
        val dates=linkedSetOf(day, source.format(start.time))
        val end=(start.clone() as Calendar).apply {add(Calendar.DATE,1); add(Calendar.SECOND,-1)}
        dates.add(source.format(end.time))
        val current=Calendar.getInstance().apply {timeInMillis=now}
        if(local.format(current.time)==day && current.get(Calendar.HOUR_OF_DAY)<7) {
            start.add(Calendar.DATE,-1)
            dates.add(local.format(start.time))
        }
        return dates.toList()
    }

    internal suspend fun fetch(path:String,window:String):List<Fixture> {
        val json=JSONObject(download(path,window))
        currentCoroutineContext().ensureActive()
        return parse(json,leagues.getValue(path),path)
    }

    suspend fun get(day:String,force:Boolean):Schedule = withContext(Dispatchers.Default) {
        val now=System.currentTimeMillis()
        val today=agendaDate(now,"yyyyMMdd")
        val teamDates=teamDates(day,now)
        val window=range(day)
        val requests=leagues.keys.flatMap { path ->
            if(path=="golf/pga" || path=="mma/ufc") listOf(path to window)
            else teamDates.map { date -> path to date }
        }.sortedBy { (_,date) -> if(date==day || '-' in date) 0 else 1 }
        val results=requests.map { (path,dates) ->
            async {
                gate.withPermit {
                    val key=path+":"+dates
                    val old=synchronized(cache){cache[key]}
                    val ttl=when {
                        old?.rows?.any { it.live || (!it.done && it.time <= now+120000L) } == true -> 25000L
                        day!=today && dates>today -> 1200000L
                        else -> 180000L
                    }
                    if(!force && old!=null && now-old.at in 0L..ttl) old.rows to false
                    else try {
                        val rows=fetch(path,dates)
                        synchronized(cache) { cache[key]=CacheEntry(now,rows) }
                        rows to false
                    } catch(e:CancellationException) { throw e }
                    catch(_:Exception) {
                        // Keep the calendar useful offline without counting stale games as live.
                        old?.rows.orEmpty().map { if(it.done) it else it.copy(live=false,stale=true,clock="") } to true
                    }
                }
            }
        }.awaitAll()
        val rows=results.sortedBy { it.second }.flatMap { it.first }.distinctBy { it.id }
        Schedule(forDay(rows,day,now)
            .sortedWith(compareByDescending<Fixture>{it.live}.thenBy{it.done}.thenBy{it.time}),
            results.count { it.second },results.size)
    }

    private fun clock(sport:Sport, status:JSONObject?, type:JSONObject?):String {
        val state=type?.str("name")
        if(state=="STATUS_HALFTIME") return if(sport==Sport.SOCCER) "Descanso" else "MT"
        if(state=="STATUS_END_PERIOD") return "Pausa"
        if(state=="STATUS_SHOOTOUT") return "Penales"
        if(state=="STATUS_DELAYED") return "Demora"
        val p=status?.optInt("period",0) ?: 0
        val display=status?.str("displayClock").orEmpty().takeUnless { it=="-" }.orEmpty()
        return when(sport) {
            Sport.SOCCER -> display.replace("'","′").let { if(it.isNotEmpty() && it.all(Char::isDigit)) "$it′" else it }
            Sport.NFL, Sport.NBA -> listOf(when { p>4 -> "TE"; p>0 -> "C$p"; else -> "" },display)
                .filter { it.isNotEmpty() }.joinToString(" ")
            Sport.GOLF -> if(p>0) "Ronda $p" else ""
            Sport.UFC -> if(p>0) "R$p $display".trim() else display
            Sport.MLB -> if(p>0) "$p.ª" else ""
            else -> display
        }
    }
    private fun networks(c:JSONObject):List<String> {
        val nets=linkedSetOf<String>()
        for(b in c.optJSONArray("broadcasts").objects()) {
            val names=b.optJSONArray("names") ?: continue
            for(i in 0 until names.length()) nets.add(names.optString(i))
        }
        if(nets.isEmpty() && c.str("broadcast").isNotBlank()) nets.add(c.str("broadcast"))
        val geo=linkedSetOf<String>()
        for(report in c.optJSONArray("geoBroadcasts").objects()) {
            val brand=report.optJSONObject("media")?.str("shortName").orEmpty()
            if(brand.isBlank()) continue
            val country=report.str("region").uppercase(Locale.ROOT)
            geo.add(if(country in regionNames && region(brand)==null) "$brand $country" else brand)
        }
        val detailed=geo.filter{region(it)!=null}.map{station(it)}.toSet()
        return (nets+geo).filter { it.isNotBlank() && it!="null" && (region(it)!=null || station(it) !in detailed) }
    }
    internal fun parse(data:JSONObject,title:String,path:String):List<Fixture> {
        val events=data.getJSONArray("events")
        val emblem=data.optJSONArray("leagues")?.optJSONObject(0)?.optJSONArray("logos")
            ?.optJSONObject(0)?.str("href").orEmpty()
        val utc=SimpleDateFormat("yyyy-MM-dd'T'HH:mm",Locale.US).apply {
            timeZone=TimeZone.getTimeZone("UTC"); isLenient=false
        }
        val sport=when(path.substringBefore('/')) {
            "basketball" -> Sport.NBA
            "football" -> Sport.NFL
            "baseball" -> Sport.MLB
            "mma" -> Sport.UFC
            "golf" -> Sport.GOLF
            else -> Sport.SOCCER
        }
        val out=mutableListOf<Fixture>()
        for((i,ev) in events.objects().withIndex()) {
            val competitions=ev.optJSONArray("competitions").objects()
            for ((j,c) in competitions.withIndex()) {
                if (j>0 && sport!=Sport.UFC) break
                val date=c.str("date").ifBlank { ev.str("date") }
                val time=runCatching { utc.parse(date)!!.time }.getOrNull() ?: continue
                val status=c.optJSONObject("status") ?: ev.optJSONObject("status")
                val type=status?.optJSONObject("type")
                val state=type?.str("state")
                val name=type?.str("name")
                if(name in listOf("STATUS_CANCELED","STATUS_CANCELLED","STATUS_POSTPONED","STATUS_SUSPENDED")) continue
                val done=state=="post" || type?.optBoolean("completed")==true
                val live=state=="in" && !done && name!="STATUS_DELAYED"
                val clock=if(live) clock(sport,status,type) else ""
                val id=path+":"+ev.str("id").ifEmpty{i.toString()}+":"+c.str("id").ifEmpty{j.toString()}
                val nets=networks(c).ifEmpty { networks(ev) }
                if(sport==Sport.GOLF) {
                    val event=ev.str("name").ifBlank { ev.str("shortName") }
                    if(event.isBlank()) continue
                    val end=c.str("endDate").ifBlank{ev.str("endDate")}.take(10).replace("-","")
                    out+=Fixture(id,time,title,emblem,event,"","","",live,done,"",nets,sport,clock,end,timeValid=false)
                    continue
                }
                val teams=c.optJSONArray("competitors") ?: continue
                val a=teams.optJSONObject(0) ?: continue
                val b=teams.optJSONObject(1) ?: continue
                val (h,v)=if(a.str("homeAway")=="away") b to a else a to b
                val who=if(sport==Sport.UFC) "athlete" else "team"
                val ht=h.optJSONObject(who) ?: continue
                val vt=v.optJSONObject(who) ?: continue
                fun label(t:JSONObject)=t.str("shortDisplayName").ifBlank { t.str("displayName") }
                    .ifBlank { t.str("fullName") }.ifBlank { t.str("shortName") }
                fun mark(t:JSONObject)=t.str("logo").ifBlank { t.optJSONObject("flag")?.str("href").orEmpty() }
                fun points(t:JSONObject)=t.optJSONObject("score")?.str("displayValue") ?: t.str("score")
                if(label(ht).isBlank() || label(vt).isBlank()) continue
                val score=if((live || done) && sport!=Sport.UFC && points(h).isNotEmpty() && points(v).isNotEmpty())
                    points(h)+" – "+points(v) else "VS"
                out+=Fixture(id,time,title,emblem,label(ht),label(vt),mark(ht),mark(vt),live,done,score,
                    nets,sport,clock,timeValid=c.optBoolean("timeValid",true))
            }
        }
        return out
    }
}

private val regionNames = mapOf(
    "US" to "USA", "USA" to "USA", "EEUU" to "USA", "UNITED STATES" to "USA",
    "MX" to "México", "MEX" to "México", "MEXICO" to "México",
    "ARG" to "Argentina", "AR" to "Argentina", "ARGENTINA" to "Argentina",
    "SV" to "El Salvador","SLV" to "El Salvador","EL SALVADOR" to "El Salvador",
    "ES" to "España","ESPANA" to "España", "SPAIN" to "España",
    "CO" to "Colombia","COL" to "Colombia","COLOMBIA" to "Colombia",
    "PE" to "Perú","PERU" to "Perú","CL" to "Chile","CHILE" to "Chile",
    "EC" to "Ecuador","ECUADOR" to "Ecuador","GT" to "Guatemala","GUATEMALA" to "Guatemala",
    "BR" to "Brasil","BRASIL" to "Brasil","BRAZIL" to "Brasil",
    "UK" to "Reino Unido","GB" to "Reino Unido","LATAM" to "Latinoamérica",
    "LAT" to "Latinoamérica","LATINO" to "Latinoamérica"
)
private val regionCode=Regex("""\b(?:${regionNames.keys.sortedByDescending{it.length}.joinToString("|")})\b""")
private val marks=Regex("\\p{M}+")
private val separators=Regex("[^A-Z0-9]+")
private fun cleaned(s:String)=Normalizer.normalize(s.uppercase(Locale.ROOT),Normalizer.Form.NFD)
    .replace(marks,"").replace("+"," PLUS ").replace(separators," ").trim()
internal fun region(s:String):String? = regionCode.find(cleaned(s))?.value?.let { regionNames[it] }
internal fun channelRegion(ch:Channel)=region(ch.name)?:region(ch.group)
private val noise=Regex("""\b(?:FULL HD|HD|SD|UHD|FHD|4K|HEVC|H264|H265|1080P?|720P?|60FPS|ESPANOL)\b""")
internal fun station(s:String):String {
    val token=regionCode.replace(noise.replace(cleaned(s)," ")," ").replace(" ","")
    return when(token) {
        "TDNUNIVISION" -> "TUDN"
        else -> token
    }
}
internal fun fixtureMatches(game:Fixture, channels:Map<String,List<Channel>>):List<Channel> {
    val priorities=linkedMapOf<Channel,Int>()
    for(net in game.networks) {
        val id=station(net)
        if(id.isEmpty()) continue
        val target=region(net)
        for(ch in channels[id].orEmpty()) {
            val country=channelRegion(ch)
            val rank=when {
                target==null -> 1
                country==target -> 0
                country==null -> 2
                else -> continue
            }
            priorities[ch]=minOf(rank,priorities[ch]?:Int.MAX_VALUE)
        }
    }
    return priorities.keys.sortedBy { priorities[it] }.distinctBy{it.url}
}
private val sports=Regex("GOLF|PGA TOUR|UFC|MMA|FIGHT|COMBATE|FS1|FS2|DEPORT|SPORT|FUTBOL|FÚTBOL|ESPN|TUDN|DAZN|LALIGA|LA LIGA|DSports|NFL|NBA|MLB|TNT SPORTS|GOL TV|F1 TV|BEIN|TYC|UNIVISION|TELEMUNDO|UNIMAS|AZTECA 7|CANAL 5|FOX|^ABC$|^CBS$|^NBC$|^TNT$",RegexOption.IGNORE_CASE)
private fun isSportsChannel(ch:Channel) = sports.containsMatchIn(ch.name) || sports.containsMatchIn(ch.group)
internal fun sportsOnly(rows:List<Channel>)=rows.filter { !isAdultChannel(it) && isSportsChannel(it) }

// Manual search has its own scope. An empty broadcaster match must stay empty.
internal class AgendaChannels(
    val channels:List<Channel> = emptyList(),
    val sources:Map<String,String> = emptyMap()
) {
    val sporting=rankSports(channels.filter(::isSportsChannel))
    val stations=sporting.groupBy { station(it.name) }

    fun search(query:String):List<Channel> {
        val text=query.trim()
        if(text.isEmpty()) return emptyList()
        val lookup=station(text)
        return channels.filter { ch ->
            ch.name.contains(text,true) || ch.group.contains(text,true) ||
                sources[ch.url].orEmpty().contains(text,true) ||
                channelRegion(ch).orEmpty().contains(text,true) ||
                (lookup.isNotBlank() && station(ch.name).contains(lookup))
        }
    }

    class Builder {
        private val rows=mutableListOf<Channel>()
        private val labels=mutableMapOf<String,String>()
        fun add(list:List<Channel>,label:String) {
            for(ch in list) {
                if(ch.url in labels || isAdultChannel(ch)) continue
                labels[ch.url]=label
                rows.add(ch)
            }
        }
        fun snapshot()=AgendaChannels(rows.toList(),labels.toMap())
    }
}
private val preferred=Regex("LAT|ESP[AÑ]|MEX|\\bMX\\b|DEPORTES")
internal fun rankSports(rows:List<Channel>)=rows.distinctBy{it.url}.sortedByDescending {
    val s=it.name.uppercase(Locale.ROOT)
    (if(preferred.containsMatchIn(s)) 10 else 0)+
        when { "4K" in s || "UHD" in s -> 4; "FHD" in s || "1080" in s -> 3; "HD" in s -> 2; else -> 1 }
}
