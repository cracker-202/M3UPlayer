package com.example.m3uplayer.ui

import android.content.Context
import android.net.wifi.WifiManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PremiumStatus() {
    val context = LocalContext.current

    var time by remember { mutableStateOf("") }
    var signal by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            time = SimpleDateFormat(
                "hh:mm a",
                Locale.US
            ).format(Date())

            signal = try {
                val wifi = context.applicationContext
                    .getSystemService(Context.WIFI_SERVICE)
                    as WifiManager

                val info = wifi.connectionInfo

                if (wifi.isWifiEnabled && info.networkId != -1) {
                    WifiManager.calculateSignalLevel(
                        info.rssi, 5
                    )
                } else 0
            } catch (e: Exception) {
                0
            }

            delay(5000L)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = time,
            color = Color.White,
            fontSize = 15.sp
        )

        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            repeat(4) { index ->
                Box(
                    Modifier
                        .width(4.dp)
                        .height((5 + index * 4).dp)
                        .background(
                            if (index < signal)
                                Color.White
                            else
                                Color.White.copy(alpha = 0.2f),
                            RoundedCornerShape(1.dp)
                        )
                )
            }
        }
    }
}
