package com.example.m3uplayer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], qualifiers="w800dp-h360dp-land")
@LooperMode(LooperMode.Mode.PAUSED)
class MobileTouchTest {
    @get:Rule val ui=createComposeRule()

    @Test fun loadingReplacesNavigationUntilContentOrError() {
        var section by mutableStateOf(CineSection.MOVIES)
        var state by mutableStateOf(UiState(ready=true, activated=true))
        ui.setContent {
            SectionGate(state, section, true, false) {
                androidx.compose.material3.Text("Menú principal")
            }
        }
        ui.onNodeWithText("Cargando catálogo…").assertIsDisplayed()
        ui.onNodeWithText("Menú principal").assertDoesNotExist()
        ui.runOnIdle { state=state.copy(catalogReady=true) }
        ui.onNodeWithText("Menú principal").assertIsDisplayed()
        ui.runOnIdle { section=CineSection.LIVE_TV; state=state.copy(liveLoading=true) }
        ui.onNodeWithText("Cargando canales…").assertIsDisplayed()
        ui.onNodeWithText("Menú principal").assertDoesNotExist()
        ui.runOnIdle { section=CineSection.IPTV; state=state.copy(loading=true) }
        ui.onNodeWithText("Cargando lista…").assertIsDisplayed()
        ui.onNodeWithText("Menú principal").assertDoesNotExist()
        ui.runOnIdle { state=state.copy(loading=false,error="Sin conexión") }
        ui.onNodeWithText("Menú principal").assertIsDisplayed()
        ui.runOnIdle { section=CineSection.MOVIES; state=state.copy(catalogReady=false,catalogError="Reintentar") }
        ui.onNodeWithText("Menú principal").assertIsDisplayed()
    }

    @Test fun panelStartupThenRetry() {
        var state by mutableStateOf(UiState(ready=true, activated=true))
        var live by mutableStateOf(false)
        var attempts=0
        ui.setContent {
            HomeScreen(state=state,restoreTick=0,onPlay={_,_->},onToggleFavorite={},onSearch={},
                onClearSearch={},onChangePlaylist={},onRefresh={ attempts++ },adultsUnlocked=false,
                onRequestAdultPin={},allowPlaylistChange=!live)
        }
        ui.onNodeWithText("Cargando lista…").assertIsDisplayed()
        ui.onNodeWithText("Añadir lista").assertDoesNotExist()
        ui.onNodeWithText("Añade tu lista M3U").assertDoesNotExist()
        ui.runOnIdle { live=true }
        ui.onNodeWithText("Cargando canales…").assertIsDisplayed()
        ui.runOnIdle { state=state.copy(error="Panel no disponible") }
        ui.onNodeWithText("Reintentar").performTouchInput { click() }
        ui.runOnIdle {
            Assert.assertEquals(1,attempts)
            live=false
            state=state.copy(error=null,playlistUrl="https://example.invalid",loading=true)
        }
        ui.onNodeWithText("Cambiar lista").assertIsDisplayed()
        ui.onNodeWithText("Añadir lista").assertDoesNotExist()
    }

    @Test fun loadingScreens() {
        var iptv by mutableStateOf(false)
        var playing by mutableStateOf(false)
        ui.setContent { ChannelLoading(iptv, if(playing) "ESPN HD" else null, playing) }
        ui.onNodeWithText("TV en vivo").assertIsDisplayed()
        ui.onNodeWithText("Cargando canales…").assertIsDisplayed()
        ui.runOnIdle { iptv=true }
        ui.onNodeWithText("Listas IPTV").assertIsDisplayed()
        ui.runOnIdle { playing=true }
        ui.onNodeWithText("Conectando · ESPN HD").assertIsDisplayed()
    }

    @Test fun mobileHeaderAndDayGestures() {
        var opening by mutableStateOf(false)
        var page by mutableIntStateOf(0)
        var action=""
        ui.setContent {
            if (!opening) HomeScreen(
                onAgenda={opening=true},
                state=UiState(playlistUrl="https://example.invalid"),
                restoreTick=0, onPlay={_,_->}, onToggleFavorite={}, onSearch={action="search"},
                onClearSearch={}, onChangePlaylist={}, onRefresh={action="refresh"},
                adultsUnlocked=false, onRequestAdultPin={action="pin"}, allowPlaylistChange=false
            ) else Box(Modifier.fillMaxSize().agendaDaySwipe(page){page=it})
        }
        for((label,key) in listOf("Buscar" to "search","Actualizar" to "refresh","Adultos · PIN" to "pin")) {
            ui.onNodeWithText(label).performScrollTo().performTouchInput { click() }
            ui.runOnIdle { Assert.assertEquals(key,action) }
        }
        ui.onNodeWithText("Agenda deportiva").performScrollTo().performTouchInput {click()}
        ui.runOnIdle { Assert.assertTrue(opening) }
        ui.onRoot().performTouchInput { swipeLeft() }
        ui.runOnIdle { Assert.assertEquals(1,page) }
        ui.onRoot().performTouchInput { swipeRight() }
        ui.runOnIdle { Assert.assertEquals(0,page) }
    }
}
