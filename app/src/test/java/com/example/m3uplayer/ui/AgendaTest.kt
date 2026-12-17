package com.example.m3uplayer.ui

import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject
import com.example.m3uplayer.data.M3uParser
import com.example.m3uplayer.data.Channel

class AgendaTest {
    @Test fun noUnrelatedSignalsAndSafeManualSearch() {
        val ch=Channel("1","DAZN IND LATAM","https://example.invalid/lat",null,"Deportes")
        val regional=ch.copy(name="Canal Regional",group="Noticias",url="https://example.invalid/news")
        val directory=AgendaChannels.Builder().apply {
            add(listOf(ch,regional,ch.copy(group="Adultos",url="https://example.invalid/pin")),"TV en vivo")
            add(listOf(regional,ch.copy(name="DAZN 1 USA",url="https://example.invalid/one")),"Lista 2")
        }.snapshot()
        val game=Fixture("nba",0L,"NBA","","Pacers","Warriors","","",true,false,"",listOf("DAZN IND US"))
        assertTrue(fixtureMatches(game,directory.stations).isEmpty())
        assertTrue(directory.search("  ").isEmpty())
        assertEquals(2,directory.search("DAZN").size)
        assertEquals(listOf(regional),directory.search("regional"))
        assertEquals(2,directory.sporting.size)
        assertEquals("TV en vivo",directory.sources[regional.url])
    }
    @Test fun touchDays() {
        assertEquals(1,swipeDay(0,-70f,56f))
        assertEquals(0,swipeDay(1,70f,56f))
        assertEquals(3,swipeDay(3,-8f,56f))
        assertEquals(0,swipeDay(0,100f,56f))
        assertEquals(6,swipeDay(6,-100f,56f))
    }
    @Test fun variants() {
        assertEquals(station("ESPN2"), station("MX | ESPN 2 FHD"))
        assertNotEquals(station("ESPN"),station("ESPN 2 HD"))
        assertNotEquals(station("ESPN+"),station("ESPN"))
        assertEquals(station("TUDN"),station("TUDN HD"))
    }
    @Test fun channelFilter() {
        val data=M3uParser.parse("""#EXTM3U
#EXTINF:-1 group-title="Deportes",ESPN HD
https://example.invalid/1
#EXTINF:-1 group-title="Deportes",ESPN HD
https://example.invalid/1
#EXTINF:-1 group-title="Adultos",ESPN
https://example.invalid/2
#EXTINF:-1 group-title="Noticias",Noticias
https://example.invalid/3
#EXTINF:-1 group-title="Deportes",Canal 9
https://example.invalid/4""")
        assertEquals(2,rankSports(sportsOnly(data)).size)
    }
    @Test fun regionsAndFallbacks() {
        val rows=M3uParser.parse("""#EXTM3U
#EXTINF:-1 group-title="Deportes",ESPN MX FHD
https://example.invalid/mx
#EXTINF:-1 group-title="Deportes",ESPN HD
https://example.invalid/unmarked
#EXTINF:-1 group-title="Deportes USA",ESPN 1080p
https://example.invalid/us
#EXTINF:-1 group-title="Deportes USA",ESPN 2
https://example.invalid/two
#EXTINF:-1 group-title="Deportes USA",ESPN+
https://example.invalid/plus""")
        val fixture=Fixture("1",0L,"NBA","","A","B","","",true,false,"",listOf("ESPN US"))
        val index=rows.groupBy{station(it.name)}
        assertEquals(listOf("us","unmarked"),fixtureMatches(fixture,index).map{it.url.substringAfterLast("/")})
        assertEquals("México",channelRegion(rows.first()))
        assertEquals(0,fixtureMatches(fixture.copy(networks=emptyList()),index).size)
        assertEquals(3,fixtureMatches(fixture.copy(networks=listOf("ESPN")),index).size)
    }
    @Test fun fixture() {
        val json=JSONObject("""{"events":[{"id":"1","date":"2026-01-01T01:00Z","status":{"type":{"state":"in"}},"competitions":[{"competitors":[{"homeAway":"away","team":{"shortDisplayName":"Visitante"},"score":"1"},{"homeAway":"home","team":{"shortDisplayName":"Local"},"score":"2"}],"broadcasts":[{"names":["ESPN2"]}]}]}]}""")
        val g=Fixtures.parse(json,"Liga MX","mex").single()
        assertEquals("Local",g.home)
        assertEquals("Visitante",g.away)
        assertEquals("2 – 1",g.score)
        assertEquals(listOf("ESPN2"),g.networks)
        assertTrue(g.live)
        assertEquals(1767229200000L,g.time)
    }
}
