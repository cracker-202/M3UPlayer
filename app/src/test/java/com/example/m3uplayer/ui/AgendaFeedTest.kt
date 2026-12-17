package com.example.m3uplayer.ui

import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject
import java.util.TimeZone

class AgendaFeedTest {
    private fun feed(path:String, data:String) =
        Fixtures.parse(JSONObject("""{"events":[$data]}"""),"Test",path)

    @Test fun liveScoreClockAndNetwork() {
        val raw="""{"date":"2026-12-17T01:00Z","competitions":[{"status":{"displayClock":"67'","type":{"state":"in"}},"competitors":[{"team":{"shortDisplayName":"Local"},"score":"2"},{"team":{"shortDisplayName":"Visita"},"score":"1"}],"broadcasts":[{"names":["ESPN"]}],"geoBroadcasts":[{"region":"us","media":{"shortName":"ESPN"}}]}]}"""
        val one=feed("soccer/mex.1",raw).single()
        assertEquals("67′",one.clock)
        assertEquals("2 – 1",one.score)
        assertEquals(listOf("ESPN US"),one.networks)
        val nba=feed("basketball/nba",raw.replace("\"displayClock\":\"67'\"","\"period\":3,\"displayClock\":\"02:41\"")).single()
        assertEquals("C3 02:41",nba.clock)
        assertEquals(Sport.NBA,nba.sport)
        assertEquals(Sport.NFL,feed("football/nfl",raw).single().sport)
        assertEquals("Descanso",feed("soccer/esp.1",raw.replace("\"state\":","\"name\":\"STATUS_HALFTIME\",\"state\":")).single().clock)
        assertTrue(feed("soccer/esp.1",raw.replace("\"state\":","\"name\":\"STATUS_POSTPONED\",\"state\":")).isEmpty())
    }

    @Test fun sportAndModeUseSameCount() {
        val one=Fixture("1",0L,"Liga MX","","A","B","","",true,false,"",emptyList())
        val next=one.copy(id="2",live=false)
        val other=one.copy(id="3",sport=Sport.NFL)
        val games=listOf(one,next,other,one.copy(id="4",done=true,live=false),one.copy(id="5",stale=true))
        assertEquals(listOf(one,other),games.bySport(Sport.ALL).byMode(AgendaMode.LIVE))
        assertEquals(listOf(one),games.bySport(Sport.SOCCER).byMode(AgendaMode.LIVE))
        assertEquals(listOf(next),games.bySport(Sport.SOCCER).byMode(AgendaMode.NEXT))
        assertEquals(5,games.byMode(AgendaMode.DAY).size)
    }

    @Test fun ufcHasOneRowPerBout() {
        val bout="""{"date":"2026-12-16T19:00Z","competitors":[{"athlete":{"displayName":"Lopez","flag":{"href":"flag"}}},{"athlete":{"fullName":"Díaz"}}],"status":{"period":2,"displayClock":"2:48","type":{"state":"in"}}}"""
        val bouts=feed("mma/ufc","""{"id":"abc","competitions":[$bout,${bout.replace("\"in\"","\"pre\"")}]}""")
        assertEquals(2,bouts.distinctBy { it.id }.size)
        assertEquals(1,bouts.byMode(AgendaMode.LIVE).size)
        assertEquals("R2 2:48",bouts.first().clock)
        assertEquals("flag",bouts.first().left)
        assertEquals("Díaz",bouts.first().away)
        assertEquals("VS",bouts.first().score)
    }

    @Test fun golfIsATournamentWithMultipleDays() {
        val golf=feed("golf/pga","""{"id":"pga","date":"2026-12-10T05:00Z","endDate":"2026-12-13T05:00Z","name":"Abierto","competitions":[{"status":{"period":2,"type":{"state":"in"}}}]}""")
        val now=golf.single().time+129600000L
        assertEquals("Abierto",Fixtures.forDay(golf,"20261211",now).single().home)
        assertEquals("Ronda 2",golf.single().clock)
        assertTrue(Fixtures.forDay(golf,"20261213",now).none { it.live })
        assertTrue(Fixtures.forDay(golf,"20261214",now).isEmpty())
    }

    @Test fun overnightGameFollowsLocalDayAndOvertime() {
        val original=TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Chicago"))
            val game=Fixture("id",1767229200000L,"NBA","","A","B","","",true,false,"",emptyList())
            val rows=listOf(game)
            assertEquals("20251231-20260102", Fixtures.range("20260101"))
            assertEquals(rows,Fixtures.forDay(rows,"20251231",game.time))
            assertTrue(Fixtures.forDay(rows,"20260101",game.time).isEmpty())
            val afterMidnight=game.time+6*3600000
            assertEquals(rows,Fixtures.forDay(rows,"20260101",afterMidnight))
            assertTrue(Fixtures.forDay(listOf(game.copy(live=false,done=true)),"20260101",afterMidnight).isEmpty())
        } finally { TimeZone.setDefault(original) }
    }
}
