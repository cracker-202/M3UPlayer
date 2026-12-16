package com.example.m3uplayer.ui

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.window.DialogWindowProvider
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

@Composable
fun PlaylistDialog(
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val clean = text.trim()
    val valid = clean.startsWith("http://", ignoreCase = true) ||
        clean.startsWith("https://", ignoreCase = true)
    val requester = remember { FocusRequester() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        LaunchedEffect(Unit) { runCatching { requester.requestFocus() } }

        Column(
            Modifier
                .padding(horizontal = 16.dp).widthIn(max = 720.dp).fillMaxWidth()
                .background(SurfaceDark, RoundedCornerShape(20.dp))
                .padding(32.dp)
        ) {
            Text(
                "Tu lista M3U",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Escribe o pega la dirección de tu lista (.m3u / .m3u8). " +
                    "Con la app de Fire TV en el móvil puedes escribir más rápido.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(20.dp))
            TvTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = "https://ejemplo.com/lista.m3u",
                modifier = Modifier.fillMaxWidth().focusRequester(requester),
                imeAction = ImeAction.Done,
                keyboardType = KeyboardType.Uri,
                onImeAction = { if (valid) onConfirm(clean) },
            )
            if (clean.isNotEmpty() && !valid) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "La dirección debe empezar por http:// o https://",
                    style = MaterialTheme.typography.bodySmall,
                    color = ErrorColor,
                )
            }
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AdaptiveButton(onClick = { onConfirm(clean) }, enabled = valid) { Text("Cargar lista") }
                AdaptiveButton(onClick = onDismiss) { Text("Cancelar") }
            }
        }
    }
}

@Composable
fun SearchDialog(
    initial: String,
    suggestionChannels: List<com.example.m3uplayer.data.Channel> = emptyList(),
    onDismiss: () -> Unit,
    onSearch: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val requester = remember { FocusRequester() }

    val context = androidx.compose.ui.platform.LocalContext.current

    val history = remember(context) {
        com.example.m3uplayer.data.SearchHistory(context)
    }

    var historyRevision by remember { mutableStateOf(0) }

    val suggestions = remember(text, historyRevision) {
        history.suggestions(text)
    }

    var catalogSuggestions by remember {
        mutableStateOf<List<String>>(emptyList())
    }

    LaunchedEffect(text, suggestionChannels) {
        catalogSuggestions = emptyList()

        val query = text.trim()

        if (query.length >= 2) {
            kotlinx.coroutines.delay(300L)

            catalogSuggestions = kotlinx.coroutines.withContext(
                kotlinx.coroutines.Dispatchers.Default
            ) {
                suggestionChannels
                    .map {
                        it.name to
                            com.example.m3uplayer.data.SmartSearch.score(
                                query, it.name
                            )
                    }
                    .filter { it.second > 0 }
                    .sortedByDescending { it.second }
                    .map { it.first }
                    .distinct()
                    .take(3)
            }
        }
    }

    val submit: (String) -> Unit = { query ->
        history.save(query)
        onSearch(query.trim())
    }


    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val dialogView = androidx.compose.ui.platform.LocalView.current

        DisposableEffect(dialogView) {
            val window = (dialogView.parent as? DialogWindowProvider)?.window
            val previous = window?.attributes?.softInputMode

            window?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )

            onDispose {
                if (previous != null) {
                    window?.setSoftInputMode(previous)
                }
            }
        }

        LaunchedEffect(Unit) { runCatching { requester.requestFocus() } }

        Column(
            Modifier
                .padding(horizontal = 16.dp).widthIn(max = 720.dp).fillMaxWidth()
                .background(SurfaceDark, RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Text(
                "Búsqueda inteligente",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Encuentra contenido incluso con errores al escribir.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text.ifBlank { "Busca peliculas, series o canales" },
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        androidx.compose.ui.graphics.Color(0xFF29292D),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(12.dp),
                color = androidx.compose.ui.graphics.Color(0xFFD4A843),
                maxLines = 2
            )

            Spacer(Modifier.height(8.dp))

            if (catalogSuggestions.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))

                Text(
                    "Coincidencias del catalogo",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )

                catalogSuggestions.forEach { suggestion ->
                    AdaptiveButton(
                        onClick = { submit(suggestion) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(suggestion, maxLines = 1)
                    }
                }
            }

            if (suggestions.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))

                Text(
                    if (text.isBlank()) "Busquedas recientes"
                    else "Sugerencias",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )

                suggestions.filter { it !in catalogSuggestions }.take(2).forEach { suggestion ->
                    AdaptiveButton(
                        onClick = { submit(suggestion) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(suggestion, maxLines = 1)
                    }
                }

                AdaptiveButton(onClick = {
                    history.clear()
                    historyRevision++
                }) {
                    Text("Borrar historial")
                }
            }

            Spacer(Modifier.height(8.dp))

            if (isTelevision()) {
                PremiumKeyboard(
                    value = text,
                    onChange = { text = it },
                    onSearch = { submit(text.trim()) },
                    requester = requester
                )
            } else {
                TvTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = "Escribe para buscar",
                    modifier = Modifier.fillMaxWidth()
                        .focusRequester(requester),
                    imeAction = ImeAction.Search,
                    onImeAction = { submit(text.trim()) }
                )

                Spacer(Modifier.height(8.dp))

                AdaptiveButton(
                    onClick = { submit(text.trim()) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Buscar")
                }
            }

            Spacer(Modifier.height(4.dp))

            AdaptiveButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    }
}


@Composable
fun PinDialog(
    title: String,
    description: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    val requester = remember { FocusRequester() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        LaunchedEffect(Unit) { runCatching { requester.requestFocus() } }
        Column(
            Modifier.padding(horizontal = 16.dp).widthIn(max = 520.dp).fillMaxWidth()
                .background(SurfaceDark, RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState())
                .padding(if (isTelevision()) 32.dp else 12.dp)
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
            Spacer(Modifier.height(8.dp))
            Text(description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            Spacer(Modifier.height(20.dp))
            TvTextField(
                value = pin,
                onValueChange = { value -> if (value.length <= 4 && value.all(Char::isDigit)) pin = value },
                placeholder = "PIN",
                modifier = Modifier.fillMaxWidth().focusRequester(requester),
                keyboardType = KeyboardType.NumberPassword,
                onImeAction = { if (pin.length == 4) onConfirm(pin) },
            )
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AdaptiveButton(onClick = { onConfirm(pin) }, enabled = pin.length == 4) { Text("Confirmar") }
                AdaptiveButton(onClick = onDismiss) { Text("Cancelar") }
            }
        }
    }
}

