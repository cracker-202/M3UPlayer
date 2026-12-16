package com.example.m3uplayer.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.m3uplayer.R

@Composable
internal fun ChannelLoading(iptv:Boolean, detail:String?=null, connecting:Boolean=false) {
    val glow=if(iptv) Color(0xff3c2b12) else Color(0xff301b56)
    val accent=if(iptv) Color(0xffffca55) else Color(0xffb694ff)
    val title=if(iptv) "Listas IPTV" else "TV en vivo"
    val message=if(connecting) "Conectando" else if(iptv) "Cargando lista" else "Cargando canales"
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(glow,Color(0xff090a10)))),
        contentAlignment=Alignment.Center) {
        val compact=maxHeight<220.dp
        Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.fillMaxWidth(0.86f)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_launcher),"Zorrillo TV",
                    Modifier.size(if(compact) 44.dp else 76.dp))
                Spacer(Modifier.width(14.dp))
                Text(title,color=Color.White,fontSize=if(compact) 22.sp else 30.sp,fontWeight=FontWeight.Black)
            }
            Spacer(Modifier.height(if(compact) 8.dp else 18.dp))
            LinearProgressIndicator(Modifier.width(260.dp).height(4.dp).clip(RoundedCornerShape(4.dp)),
                color=accent,trackColor=Color(0x33ffffff))
            Spacer(Modifier.height(10.dp))
            val subtitle=detail?.takeUnless { it.isBlank() || it.contains("://") }
            Text(if(subtitle==null) "$message…" else "$message · $subtitle",color=Color(0xffe5e2ec),
                fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
    }
}
