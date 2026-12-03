package com.example.m3uplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Text

private val KeyboardGold = Color(0xFFD4A843)
private val KeyDark = Color(0xFF29292D)

@Composable
fun PremiumKeyboard(
    value: String,
    onChange: (String) -> Unit,
    onSearch: () -> Unit,
    requester: FocusRequester
) {
    var numbers by remember { mutableStateOf(false) }

    val rows = if (numbers) {
        listOf("1234567890", "@#&-+()!?", ".,:;/'")
    } else {
        listOf("QWERTYUIOP", "ASDFGHJKLÑ", "ZXCVBNM")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Color(0xFF101012),
                RoundedCornerShape(14.dp)
            )
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        rows.forEachIndexed { rowIndex, letters ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(
                    4.dp, Alignment.CenterHorizontally
                )
            ) {
                letters.forEachIndexed { index, letter ->
                    PremiumKey(
                        label = letter.toString(),
                        modifier = Modifier
                            .weight(1f)
                            .then(
                                if (rowIndex == 0 && index == 0)
                                    Modifier.focusRequester(requester)
                                else Modifier
                            ),
                        onClick = {
                            if (value.length < 150)
                                onChange(value + letter)
                        }
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PremiumKey(
                if (numbers) "ABC" else "123",
                Modifier.weight(1f)
            ) { numbers = !numbers }

            PremiumKey(
                "Espacio",
                Modifier.weight(2f)
            ) {
                if (value.length < 150)
                    onChange(value + " ")
            }

            PremiumKey(
                "⌫",
                Modifier.weight(1f)
            ) { onChange(value.dropLast(1)) }

            PremiumKey(
                "Limpiar",
                Modifier.weight(1.5f)
            ) { onChange("") }

            PremiumKey(
                "Buscar",
                Modifier.weight(1.5f),
                primary = true,
                onClick = onSearch
            )
        }
    }
}

@Composable
private fun PremiumKey(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    if (!isTelevision()) {
        androidx.compose.material3.Button(
            onClick = onClick,
            modifier = modifier.height(48.dp),
            contentPadding = PaddingValues(2.dp),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                containerColor = if (primary) KeyboardGold else KeyDark,
                contentColor = if (primary) Color.Black else Color.White
            )
        ) {
            Text(label, fontSize = 14.sp, maxLines = 1)
        }
        return
    }

    Button(
        onClick = onClick,
        modifier = modifier.height(38.dp),
        contentPadding = PaddingValues(
            horizontal = 2.dp,
            vertical = 0.dp
        ),
        colors = ButtonDefaults.colors(
            containerColor = if (primary) KeyboardGold else KeyDark,
            contentColor = if (primary) Color.Black else Color.White,
            focusedContainerColor = KeyboardGold,
            focusedContentColor = Color.Black
        )
    ) {
        Text(label, fontSize = 14.sp, maxLines = 1)
    }
}
