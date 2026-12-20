package com.the151universe.art.pc

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import javax.swing.JFileChooser
import kotlin.concurrent.thread

/** La Casa: le sei porte, una per programma, col numero dei progetti (il menu principale). */
@Composable
fun Casa(voci: List<Voce>, apri: (Programma) -> Unit) {
    val conta = voci.groupingBy { stanzaDi(it) }.eachCount()
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        for (p in PROGRAMMI) {
            val installato = remember(p) { trovaDesktop(p.desktop) != null }
            Column(Modifier.weight(1f).aspectRatio(0.75f).clip(RoundedCornerShape(24.dp)).background(Tinte.carta)
                .border(1.dp, Tinte.riga, RoundedCornerShape(24.dp)).clickable { apri(p) }.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                immagineDi(p) { Anteprime.icona(p) }?.let { Image(it, p.nome, Modifier.fillMaxWidth(0.75f).aspectRatio(1f)) }
                Spacer(Modifier.height(20.dp))
                Text(p.nome, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Tinte.testo)
                Text(p.stanza, fontSize = 18.sp, color = Tinte.piano)
                Spacer(Modifier.height(8.dp))
                Text(if (installato) "${conta[p] ?: 0} projects" else "not installed", fontSize = 18.sp, color = if (installato) Tinte.accento else Tinte.piano)
            }
        }
    }
}
