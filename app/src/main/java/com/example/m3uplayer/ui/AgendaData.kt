package com.example.m3uplayer.ui

import com.example.m3uplayer.data.Channel
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

internal data class Fixture(
    val id:String, val time:Long, val league:String, val emblem:String,
    val home:String, val away:String, val left:String, val right:String,
    val live:Boolean, val done:Boolean, val score:String, val networks:List<String>
)
internal data class Schedule(val games:List<Fixture>, val failures:Int)
internal fun agendaDate(t:Long, pattern:String) =
    SimpleDateFormat(pattern,Locale("es","MX")).format(Date(t))

internal object Fixtures {
    private val leagues=linkedMapOf(
        "soccer/mex.1" to "Liga MX", "soccer/esp.1" to "LaLiga",
        "soccer/uefa.champions" to "Champions", "soccer/eng.1" to "Premier League",
        "basketball/nba" to "NBA", "football/nfl" to "NFL", "baseball/mlb" to "MLB",
        "soccer/usa.1" to "MLS", "soccer/ita.1" to "Serie A", "soccer/ger.1" to "Bundesliga",
        "soccer/uefa.europa" to "Europa League", "soccer/fifa.world" to "Mundial"
    )
    private val http=OkHttpClient.Builder().callTimeout(9,TimeUnit.SECONDS).build()
    private val gate=Semaphore(3)
    private val cache=mutableMapOf<String,Pair<Long,List<Fixture>>>()
    suspend fun get(day:String,force:Boolean):Schedule = coroutineScope {
        val results=leagues.map { (path,title) ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    val key=path+day
                    val old=synchronized(cache){cache[key]}
                    val now=System.currentTimeMillis()
                    val ttl=if(day==agendaDate(now,"yyyyMMdd")) 90000L else 1800000L
                    if(!force && old!=null && now-old.first in 0L..ttl) old.second to false
                    else try {
                        val url="https://site.api.espn.com/apis/site/v2/sports/$path/scoreboard?dates=$day&limit=100"
                        val data=http.newCall(Request.Builder().url(url).build()).execute().use {
                            check(it.isSuccessful)
                            JSONObject(it.body!!.string())
                        }
                        ensureActive()
                        val rows=parse(data,title,path)
                        synchronized(cache) {
                            if(cache.size>=120) cache.clear()
                            cache[key]=now to rows
                        }
                        rows to false
                    } catch(e:CancellationException){throw e}
                    catch(_:Exception){old?.second.orEmpty() to true}
                }
            }
        }.awaitAll()
        Schedule(results.flatMap { it.first }.distinctBy { it.id }
            .sortedWith(compareByDescending<Fixture>{it.live}.thenBy{it.done}.thenBy{it.time}),
            results.count { it.second })
    }
    internal fun parse(data:JSONObject,title:String,path:String):List<Fixture> {
        val events=data.getJSONArray("events")
        val emblem=data.optJSONArray("leagues")?.optJSONObject(0)?.optJSONArray("logos")
            ?.optJSONObject(0)?.optString("href").orEmpty()
        val utc=SimpleDateFormat("yyyy-MM-dd'T'HH:mm",Locale.US).apply {timeZone=TimeZone.getTimeZone("UTC")}
        val out=mutableListOf<Fixture>()
        for(i in 0 until events.length()) {
            val ev=events.optJSONObject(i)?:continue
            val c=ev.optJSONArray("competitions")?.optJSONObject(0)?:continue
            val teams=c.optJSONArray("competitors")?:continue
            val a=teams.optJSONObject(0)?:continue
            val b=teams.optJSONObject(1)?:continue
            val (h,v)=if(a.optString("homeAway")=="away") b to a else a to b
            val ht=h.optJSONObject("team")?:continue
            val vt=v.optJSONObject("team")?:continue
            val status=(c.optJSONObject("status")?:ev.optJSONObject("status"))?.optJSONObject("type")
            val state=status?.optString("state")
            if(status?.optString("name") in listOf("STATUS_CANCELED","STATUS_POSTPONED")) continue
            val time=runCatching { utc.parse(ev.getString("date"))!!.time }.getOrNull()?:continue
            val networks=linkedSetOf<String>()
            c.optJSONArray("broadcasts")?.let { groups ->
                for(j in 0 until groups.length()) groups.optJSONObject(j)?.optJSONArray("names")?.let { names ->
                    for(k in 0 until names.length()) networks.add(names.optString(k))
                }
            }
            c.optJSONArray("geoBroadcasts")?.let { groups ->
                for(j in 0 until groups.length()) groups.optJSONObject(j)?.optJSONObject("media")
                    ?.optString("shortName")?.let { networks.add(it) }
            }
            fun name(t:JSONObject)=t.optString("shortDisplayName").ifBlank { t.optString("displayName") }
            out+=Fixture(path+ev.optString("id",i.toString()),time,title,emblem,name(ht),name(vt),
                ht.optString("logo"),vt.optString("logo"),state=="in",state=="post",
                if(state=="pre"||!h.has("score")) "VS" else h.optString("score")+" – "+v.optString("score"),
                networks.filter{it.isNotBlank() && it!="null"})
        }
        return out
    }
}

private val noise=Regex("""\b(?:FULL HD|HD|SD|UHD|FHD|4K|HEVC|H264|H265|1080P?|720P?|60FPS|LATINO|LAT|MX|MEXICO|ES|USA|US|ESPANA|ESPANOL|ARG|COLOMBIA|PREMIUMQUALITY)\b""")
internal fun station(s:String):String {
    val clean=Normalizer.normalize(s.uppercase(Locale.ROOT),Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").replace("+"," PLUS ").replace(Regex("[^A-Z0-9]+")," ")
    return noise.replace(clean," ").replace(" ","")
        .replace("ESPNDEPORTESUS","ESPNDEPORTES").replace("TDNUNIVISION","TUDN")
}
private val sports=Regex("DEPORT|SPORT|FUTBOL|FÚTBOL|ESPN|TUDN|DAZN|LALIGA|LA LIGA|DSports|NFL|NBA|MLB|TNT SPORTS|GOL TV|F1 TV|BEIN|TYC|UNIVISION|TELEMUNDO|UNIMAS|AZTECA 7|CANAL 5|FOX|^ABC$|^CBS$|^NBC$|^TNT$",RegexOption.IGNORE_CASE)
internal fun sportsOnly(rows:List<Channel>)=rows.filter {
    !isAdultChannel(it) && (sports.containsMatchIn(it.name)||sports.containsMatchIn(it.group))
}
internal fun rankSports(rows:List<Channel>)=rows.distinctBy{it.url}.sortedByDescending {
    val s=it.name.uppercase(Locale.ROOT)
    (if(Regex("LAT|ESP[AÑ]|MEX|\\bMX\\b|DEPORTES").containsMatchIn(s)) 10 else 0)+
        when { "4K" in s || "UHD" in s -> 4; "FHD" in s || "1080" in s -> 3; "HD" in s -> 2; else -> 1 }
}
