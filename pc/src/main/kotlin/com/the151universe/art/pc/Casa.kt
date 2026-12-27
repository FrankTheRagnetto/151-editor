package com.the151universe.art.pc

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun quantiProgetti(n: Int) = if (n == 1) "1 project" else "$n projects"

/** Larghezza di una porta da cui tutto sta intero alla grandezza piena («DesignCraft» a 30 sp più i bordi), e quella sotto cui si va su più file. */
private val PIENA = 236.dp; private val STRETTA = 150.dp; private val FRA = 20.dp; private const val RAPPORTO = 0.75f

/** La Casa: le sei porte, una per programma, col numero dei progetti (il menu principale). Su una finestra più piccola ogni porta
 *  si rimpicciolisce tutta insieme (mai un nome spezzato); troppo stretta: tre o due per fila, e se non basta si scorre. */
@Composable
fun Casa(voci: List<Voce>, apri: (Programma) -> Unit) {
    val conta = remember(voci) { voci.groupingBy { stanzaDi(it) }.eachCount() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // quante per fila: sei se restano leggibili, altrimenti la disposizione in cui escono più grandi stando TUTTE nella finestra, in largo e in alto
        // (a 1366×768 con Plasma al 150% tre per fila non ci stavano in altezza: se ne vedevano 3 su 6, #n8h6)
        fun larga(n: Int): Dp { val file = (PORTE.size + n - 1) / n
            // 1 dp in meno per fila: l'altezza di ogni porta si arrotonda al pixel, e due file perdevano il bordo di sotto (2 px)
            return minOf((maxWidth - FRA * (n - 1)) / n, ((maxHeight - FRA * (file - 1)) / file - 1.dp) * RAPPORTO) }
        val perFila = listOf(6, 3, 2).let { f -> f.firstOrNull { larga(it) >= STRETTA } ?: f.maxBy { larga(it).value } }
        val porta = larga(perFila).coerceAtLeast(STRETTA * 0.5f)   // più piccola di così non si legge: allora si scorre
        val d = LocalDensity.current
        val dentro = Density(d.density * (porta / PIENA).coerceIn(0.3f, 1f), d.fontScale)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight), verticalArrangement = Arrangement.spacedBy(FRA, Alignment.CenterVertically)) {
            for (fila in PORTE.chunked(perFila)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FRA, Alignment.CenterHorizontally)) {
                for (p in fila) Box(Modifier.width(porta).aspectRatio(RAPPORTO).clip(RoundedCornerShape(24.dp)).background(Tinte.carta)
                    .border(1.dp, Tinte.riga, RoundedCornerShape(24.dp)).clickable { apri(p) }) {
                    CompositionLocalProvider(LocalDensity provides dentro) { Porticina(p, conta[p] ?: 0) }
                }
            }
        }
    }
}

@Composable
private fun Porticina(p: Programma, quanti: Int) {
    val installato = remember(p) { trovaDesktop(p.desktop) != null }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        immagineDi(p) { Anteprime.icona(p) }?.let { Image(it, p.nome, Modifier.fillMaxWidth(0.75f).aspectRatio(1f), filterQuality = filtroImmagine(p)) }
        Spacer(Modifier.height(20.dp))
        Text(p.nome, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Tinte.testo, maxLines = 1, softWrap = false)
        Text(p.stanza, fontSize = 18.sp, color = Tinte.piano, maxLines = 1)
        Spacer(Modifier.height(8.dp))
        Text(if (installato) quantiProgetti(quanti) else "not installed", fontSize = 18.sp, color = if (installato) Tinte.accento else Tinte.piano, maxLines = 1, softWrap = false)
    }
}
