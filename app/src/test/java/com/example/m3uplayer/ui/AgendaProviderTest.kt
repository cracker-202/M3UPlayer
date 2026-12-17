package com.example.m3uplayer.ui

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.TimeZone

class AgendaProviderTest {
    @Test fun providerCalendarUsesIndividualDays() {
        val zone=TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Chicago"))
            assertEquals(listOf("20251231","20260101"),Fixtures.teamDates("20251231",1767229200000L))
            val days=Fixtures.teamDates("20260101",1767229200000L+6*3600000L)
            assertTrue("20251231" in days)
            assertTrue(days.all { it.length==8 })
        } finally { TimeZone.setDefault(zone) }
    }

    // Optional integration run uses the same OkHttp request, parser and day filter as the APK.
    @Test fun realSportsCalendars() {
        assumeTrue(System.getenv("CHECK_SPORTS_FEEDS")=="1")
        runBlocking {
            val samples=mapOf("basketball/nba" to "20250101", "soccer/esp.1" to "20250405",
                "football/nfl" to "20250105", "golf/pga" to "20250410-20250412",
                "mma/ufc" to "20250307-20250309")
            val bad=mutableListOf<String>()
            for((path,dates) in samples) {
                try {
                    val list=Fixtures.fetch(path,dates)
                    println("SCOREBOARD $path $dates decoded=${list.size}")
                    if(list.isEmpty()) bad.add(path)
                } catch(e:Exception) {
                    println("SCOREBOARD $path $dates error=${e.javaClass.simpleName}: ${e.message?.take(120)}")
                    bad.add(path)
                }
            }
            val now=System.currentTimeMillis()
            val day=agendaDate(now,"yyyyMMdd")
            val schedule=Fixtures.get(day,true)
            println("SCOREBOARD $day games=${schedule.games.size} live=${schedule.games.byMode(AgendaMode.LIVE).size} failures=${schedule.failures}/${schedule.total}")
            assertFalse(schedule.unavailable)
            assertTrue("No events decoded from $bad",bad.isEmpty())
        }
    }
}
