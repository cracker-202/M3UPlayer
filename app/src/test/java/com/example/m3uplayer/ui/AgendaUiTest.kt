package com.example.m3uplayer.ui

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.m3uplayer.data.Channel
import com.example.m3uplayer.data.RemotePlaylist
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w960dp-h540dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class AgendaUiTest {
    @get:Rule val ui=createComposeRule()
    private val ch=Channel("a","TUDN","https://example.invalid/one",null,"Deportes")
    private val event=Fixture("one",0,"Liga MX","","América","Chivas","","",true,false,
        "2 – 1",listOf("TUDN"),Sport.SOCCER,"67′")
    private val pacers=event.copy(id="pacers",league="NBA",sport=Sport.NBA,home="Pacers",away="Warriors",
        networks=listOf("DAZN IND US"),clock="C2 02:10",score="54 – 47")
    private val unrelated=listOf(
        ch.copy(name="beIN SPORTS XTRA en Español (1080p)"),
        Channel("e","ESPN 2 Latin America Colombia (1080p)","https://example.invalid/espn",null,"Deportes"),
        Channel("p","DAZN 1 España","https://example.invalid/es",null,"Deportes"),
        Channel("n","Canal Regional","https://example.invalid/general",null,"Locales"))
    private val games=listOf(event,
        event.copy(id="two",league="LaLiga",home="Real Madrid",away="Barcelona",
            score="1 – 1",clock="54′",networks=listOf("ESPN")),
        event.copy(id="three",league="Premier League",home="Arsenal",away="Liverpool",
            score="0 – 1",clock="32′",networks=listOf("ESPN 2")),
        event.copy(id="next",league="NBA",home="Lakers",away="Celtics",
            sport=Sport.NBA,live=false,clock="",score="VS",networks=emptyList()),
        event.copy(id="four",league="NFL",home="Bears",away="Packers",
            score="17 – 10",clock="C3 02:41",sport=Sport.NFL,networks=listOf("FOX")))
    private lateinit var view:View
    private var played=""
    private var updates=0
    private var forced=false
    private var lastDay=""
    private var navigate:CineSection?=null
    private var state by mutableStateOf(UiState(activated=true,ready=true,liveChannels=listOf(ch)))
    private var schedule=Schedule(games,0)
    private fun tag(id:String)=ui.onNodeWithTag(id,useUnmergedTree=id=="live-count")
    private fun tap(id:String)=tag(id).performTouchInput {click()}
    private fun mount(television:Boolean) {
        ui.setContent {
            val cfg=Configuration(LocalConfiguration.current)
            cfg.uiMode=(cfg.uiMode and Configuration.UI_MODE_TYPE_MASK.inv()) or
                if(television) Configuration.UI_MODE_TYPE_TELEVISION else Configuration.UI_MODE_TYPE_NORMAL
            CompositionLocalProvider(LocalConfiguration provides cfg) {
                view=LocalView.current
                M3UTheme {
                    AgendaScreen(state,false,{}, {navigate=it}, {}, {updates++},
                        loadList={url,_->if(url.endsWith("new"))listOf(ch.copy(id="b",url="https://example.invalid/two")) else emptyList()},
                        scores={day,manual->lastDay=day;forced=manual;schedule}
                    ) { rows,i -> played=rows[i].url }
                }
            }
        }
        ui.waitForIdle()
    }

    private fun save(name:String) {
        ui.runOnIdle {
            val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val file=File("build/agenda-preview/$name.png")
            file.parentFile?.mkdirs()
            file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
            bitmap.recycle()
        }
    }

    @Test fun tvRemoteFiltersAndPlays() {
        mount(true)
        save("tv-inicio")
        tag("live").assertIsSelected()
        tag("live-count").assertTextEquals("4")
        tag("sport-SOCCER").performSemanticsAction(SemanticsActions.RequestFocus)
        tag("sport-SOCCER").assertIsFocused()
        tag("sport-SOCCER").performKeyInput { pressKey(Key.DirectionRight) }
        tag("sport-NBA").assertIsFocused()
        tag("sport-NBA").performKeyInput { pressKey(Key.DirectionLeft) }
        tag("sport-SOCCER").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        tag("sport-SOCCER").assertIsSelected()
        tag("live-count").assertTextEquals("3")
        tag("event-three").assertIsDisplayed()
        ui.onNodeWithText("67′").assertIsDisplayed()
        tag("live").performSemanticsAction(SemanticsActions.RequestFocus)
        tag("live").performKeyInput { pressKey(Key.DirectionDown) }
        tag("event-one").assertIsFocused()
        save("tv")
        ui.waitUntil(5000) { ui.onAllNodesWithText("1 señal").fetchSemanticsNodes().isNotEmpty() }
        tag("event-one").performKeyInput {pressKey(Key.DirectionCenter)}
        ui.runOnIdle {assertEquals(ch.url,played)}
    }

    @Test @Config(qualifiers="w800dp-h360dp-land-xhdpi")
    fun phoneTouchUpdatesAndDates() {
        mount(false)
        tap("sport-SOCCER")
        save("phone")
        tag("live-count").assertTextEquals("3")
        tap("sport-NFL")
        tag("live-count").assertTextEquals("1")
        ui.onNodeWithText("C3 02:41").assertIsDisplayed()
        tap("sport-NBA")
        tap("next")
        tag("event-next").assertIsDisplayed()
        tap("live")
        tag("empty").assertIsDisplayed()
        tap("sport-GOLF")
        tag("sport-GOLF").assertIsSelected()
        tap("sport-UFC")
        tag("sport-UFC").assertIsSelected()
        val initial=lastDay
        tap("day-1")
        tag("next").assertIsSelected()
        ui.runOnIdle {assertNotEquals(initial,lastDay)}
        tap("live")
        tag("day-0").assertIsSelected()
        tag("live").assertIsSelected()
        tap("update")
        ui.runOnIdle {assertTrue(forced);assertEquals(1,updates)}
        tap("sport-ALL")
        ui.onRoot().performTouchInput {swipeLeft()}
        tag("day-1").assertIsSelected()
        ui.onRoot().performTouchInput {swipeRight()}
        tag("day-0").assertIsSelected()
        ui.onNodeWithText("📺 Listas IPTV").performTouchInput {click()}
        ui.runOnIdle {assertEquals(CineSection.IPTV,navigate)}
    }

    @Test @Config(qualifiers="w800dp-h360dp-land-xhdpi")
    fun newPlaylistAddsSecondSignalAndPickerReturnsToFilter() {
        mount(false)
        tap("sport-SOCCER")
        ui.runOnIdle {state=state.copy(playlists=listOf(RemotePlaylist("new","Panel","https://example.invalid/new",true)))}
        ui.waitUntil(5000) {ui.onAllNodesWithText("2 señales").fetchSemanticsNodes().size>=2}
        tap("event-one")
        tag("channel-1").assertIsDisplayed()
        ui.onNodeWithText("Panel").assertIsDisplayed()
        tap("channel-1")
        ui.runOnIdle {assertEquals("https://example.invalid/two",played)}
        tap("agenda-back")
        tag("sport-SOCCER").assertIsSelected()
        tag("live-count").assertTextEquals("3")
    }

    @Test fun offlineAndRetry() {
        schedule=Schedule(emptyList(),Fixtures.leagues.size)
        mount(true)
        tag("live-count").assertDoesNotExist()
        ui.onNodeWithText("Sin conexión con la agenda").assertIsDisplayed()
        schedule=Schedule(games,0)
        tag("update").performClick()
        tag("live-count").assertTextEquals("4")
        tag("event-one").assertIsDisplayed()
    }

    @Test fun missingSignalOnTvFocusesSearchInsteadOfAChannel() {
        schedule=Schedule(listOf(pacers),0)
        state=state.copy(liveChannels=unrelated)
        mount(true)
        ui.waitUntil(5000) {ui.onAllNodesWithText("3 señales").fetchSemanticsNodes().isNotEmpty()}
        tag("event-pacers").performSemanticsAction(SemanticsActions.RequestFocus)
        tag("event-pacers").performKeyInput {pressKey(Key.DirectionCenter)}
        ui.onNodeWithText("Sin señal coincidente").assertIsDisplayed()
        ui.onNodeWithText("Señal anunciada · DAZN IND US").assertIsDisplayed()
        tag("channel-0").assertDoesNotExist()
        tag("manual-search").assertIsFocused()
        save("pacers-tv")
        tag("manual-search").performKeyInput {pressKey(Key.DirectionCenter)}
        ui.onNodeWithText("Búsqueda inteligente").assertExists()
        ui.runOnIdle {assertEquals("",played)}
    }

    @Test @Config(qualifiers="w800dp-h360dp-land-xhdpi")
    fun manualSearchIsExplicitAndClearingRestoresTheEmptyMatch() {
        schedule=Schedule(listOf(pacers),0)
        state=state.copy(liveChannels=unrelated)
        mount(false)
        tap("sport-NBA")
        tap("event-pacers")
        ui.waitUntil(5000) {ui.onAllNodesWithTag("manual-search").fetchSemanticsNodes().isNotEmpty()}
        tag("channel-0").assertDoesNotExist()
        save("pacers-phone")
        tap("manual-search")
        val field=ui.onNode(hasSetTextAction())
        field.performTextInput("Regional")
        field.performImeAction()
        ui.waitUntil(5000) {ui.onAllNodesWithTag("channel-0").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Canal Regional").assertIsDisplayed()
        tag("channel-1").assertDoesNotExist()
        tap("clear-query")
        tag("channel-0").assertDoesNotExist()
        tag("manual-search").assertIsDisplayed()
        tap("agenda-back")
        tag("sport-NBA").assertIsSelected()
        tap("signals")
        tag("channel-0").assertIsDisplayed()
        ui.runOnIdle {assertEquals("",played)}
    }

    @Test @Config(qualifiers="w800dp-h360dp-land-xhdpi")
    fun delayedSourceDoesNotShowFalseMissAndLateMatchIsTheOnlyOption() {
        schedule=Schedule(listOf(pacers),0)
        state=state.copy(liveLoading=true,liveChannels=unrelated)
        mount(false)
        tap("event-pacers")
        ui.onNodeWithText("Leyendo listas…").assertIsDisplayed()
        tag("missing-signal").assertDoesNotExist()
        tag("channel-0").assertDoesNotExist()
        ui.runOnIdle { state=state.copy(liveLoading=false) }
        ui.waitUntil(5000) {ui.onAllNodesWithTag("manual-search").fetchSemanticsNodes().isNotEmpty()}
        val exact=ch.copy(name="DAZN IND US FHD",url="https://example.invalid/correct")
        ui.runOnIdle { state=state.copy(liveChannels=unrelated+exact) }
        ui.waitUntil(5000) {ui.onAllNodesWithTag("channel-0").fetchSemanticsNodes().isNotEmpty()}
        tag("manual-search").assertDoesNotExist()
        tag("channel-1").assertDoesNotExist()
        ui.onNodeWithText(exact.name).assertIsDisplayed()
        tap("channel-0")
        ui.runOnIdle {assertEquals(exact.url,played)}
    }

    @Test @Config(qualifiers="w800dp-h360dp-land-xhdpi")
    fun refreshedListingReplacesTheOldBroadcasterInsideThePicker() {
        schedule=Schedule(listOf(pacers.copy(networks=emptyList())),0)
        mount(false)
        tap("event-pacers")
        ui.waitUntil(5000) {ui.onAllNodesWithTag("manual-search").fetchSemanticsNodes().isNotEmpty()}
        tag("channel-0").assertDoesNotExist()
        ui.onNodeWithText("La agenda no indica qué canal transmite este evento.").assertIsDisplayed()
        schedule=Schedule(listOf(pacers.copy(networks=listOf("TUDN"))),0)
        ui.onNodeWithText("Actualizar",substring=true).performClick()
        ui.waitUntil(5000) {ui.onAllNodesWithTag("channel-0").fetchSemanticsNodes().isNotEmpty()}
        tag("manual-search").assertDoesNotExist()
        ui.onNodeWithText("TUDN").assertIsDisplayed()
    }
}
