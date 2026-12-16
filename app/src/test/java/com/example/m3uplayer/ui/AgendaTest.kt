package com.example.m3uplayer.ui

import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject
import com.example.m3uplayer.data.M3uParser

class AgendaTest {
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
