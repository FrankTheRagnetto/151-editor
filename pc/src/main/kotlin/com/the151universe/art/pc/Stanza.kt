package com.the151universe.art.pc

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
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

/** Una stanza: i progetti di un programma (filtri, cerca, schede); clic = sceglie, doppio clic = apre nel programma vero (come 151 Storage). Solo disegno: mai disco qui. */
enum class Filtro(val nome: String) { DAFARE("To do"), COMPLETATI("Completed"), TUTTI("All") }

@Composable
fun Libreria(p: Programma, voci: List<Voce>, segni: Segni, radice: File, anteprime: Int,
             filtro: Filtro, filtra: (Filtro) -> Unit, scelta: String?, scegli: (String?) -> Unit, cerca: String, cercaCosi: (String) -> Unit,
             aggiorna: () -> Unit, rileggi: () -> Unit, anteprimaPronta: () -> Unit, avvisa: (String?) -> Unit, rimosso: (File) -> Unit) {
    val mostrate = voci.filter {
        val c = segni.completato(it.percorso)
        (filtro == Filtro.TUTTI || (filtro == Filtro.COMPLETATI) == c) &&
            (cerca.isBlank() || segni.relativo(it.percorso).contains(cerca, ignoreCase = true) || it.nome?.contains(cerca, ignoreCase = true) == true)
    }.sortedByDescending { it.modificato }
    val icona = immagineDi(p) { Anteprime.icona(p) }
    val fuoco = remember { FocusRequester() }

    // clic sul vuoto o Esc = nessuna scelta (Storage, CloudPane: vuoto / Key.Escape)
    Column(Modifier.fillMaxSize()
        .onKeyEvent { if (it.type == KeyEventType.KeyDown && it.key == Key.Escape && scelta != null) { scegli(null); true } else false }
        .focusRequester(fuoco)
        .clickable(remember { MutableInteractionSource() }, indication = null) { scegli(null); runCatching { fuoco.requestFocus() } }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (f in Filtro.entries) FilterChip(selected = filtro == f, onClick = { filtra(f) }, label = { Text(f.nome) })
            OutlinedTextField(cerca, cercaCosi, placeholder = { Text("Search") }, singleLine = true, modifier = Modifier.width(320.dp))
            Spacer(Modifier.weight(1f))
            Nascoste(segni) { aggiorna(); rileggi() }  // una cartella mostrata di nuovo va riletta
            // i progetti a cartella (Godot) vivono spesso fuori dalla cartella dei progetti: l'utente dice dove
            if (p.file != null) TextButton(onClick = { scegliCartella()?.let { Impostazioni.aggiungiAltra(it); avvisa("Also looking in ${it.name}…"); rileggi() } }) { Text("Also look in…") }
            Button(onClick = { avvisa(apri(p, null) ?: "Opening ${p.nome}…") }) { Text("+ New in ${p.nome}") }
        }
        Spacer(Modifier.height(18.dp))
        if (mostrate.isEmpty()) Text(if (voci.isEmpty()) "No ${p.nome} projects in ${radice.name} yet." else "Nothing here.", color = Tinte.piano, fontSize = 18.sp)
        LazyVerticalGrid(GridCells.Adaptive(300.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items(mostrate, key = { it.percorso }) { v ->
                Scheda(v, p, segni, radice, icona, anteprime, aggiorna, anteprimaPronta, avvisa, rimosso,
                    scelta = scelta == v.percorso, scegli = { scegli(v.percorso); runCatching { fuoco.requestFocus() } })
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Scheda(v: Voce, p: Programma, segni: Segni, radice: File, icona: ImageBitmap?, anteprime: Int,
           aggiorna: () -> Unit, anteprimaPronta: () -> Unit, avvisa: (String?) -> Unit, rimosso: (File) -> Unit,
           scelta: Boolean = false, scegli: () -> Unit = {}) {
    val f = progettoDi(v)   // Godot: la cartella del gioco, non project.godot
    val dentro = v.percorso.startsWith(radice.absolutePath + "/")   // fuori dalla cartella dei progetti: si apre e si guarda, mai nascosta né cestinata
    val rel = File(segni.relativo(f.path)).parent ?: ""
    val fatto = segni.completato(v.percorso)
    var menu by remember { mutableStateOf(false) }
    var butta by remember { mutableStateOf<Pair<File, Boolean>?>(null) }   // cosa e se è una cartella: deciso qui, mai chiesto al disco
    val anteprima = immagineDi(v, anteprime) { if (v.cartella) null else Anteprime.di(v, anteprimaPronta) }
    // scelta = velo d'accento sulla carta e bordo d'accento più spesso; ✓ e ⋯ prendono il loro clic e non scelgono
    Column(Modifier.clip(RoundedCornerShape(16.dp)).background(Tinte.carta).background(if (scelta) Tinte.accento.copy(alpha = 0.22f) else Color.Transparent)
        .border(if (scelta) 2.dp else 1.dp, if (fatto || scelta) Tinte.accento else Tinte.riga, RoundedCornerShape(16.dp))
        .pointerHoverIcon(PointerIcon.Hand)
        .combinedClickable(onDoubleClick = { scegli(); avvisa(apri(p, v.percorso) ?: "Opening ${nomeDi(v)} in ${p.nome}…") }, onClick = scegli)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.6f).background(Tinte.riga), contentAlignment = Alignment.Center) {
            if (anteprima != null) Image(anteprima, f.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
                filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
            else icona?.let { Image(it, p.nome, Modifier.size(96.dp)) }
        }
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(nomeDi(v), color = Tinte.testo, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (dentro) rel else dove(f, radice), color = Tinte.piano, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconToggleButton(fatto, { segni.segnaCompletato(v.percorso, it); aggiorna() }) {
                Text(if (fatto) "✓" else "○", fontSize = 20.sp, color = if (fatto) Tinte.accento else Tinte.piano)
            }
            Box {
                TextButton(onClick = { menu = true }) { Text("⋯", fontSize = 20.sp, color = Tinte.piano) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Open folder") }, { menu = false; (if (p.file != null) f else f.parentFile)?.let(::apriCartella) })
                    if (dentro && rel.isNotEmpty()) DropdownMenuItem({ Text("Hide folder “$rel”") }, { menu = false; segni.nascondi(rel, true); aggiorna() })
                    if (dentro) DropdownMenuItem({ Text("Move to Trash") }, { menu = false; butta = f to (v.cartella || p.file != null) })
                    if (dentro && rel.isNotEmpty()) DropdownMenuItem({ Text("Move folder “$rel” to Trash") }, { menu = false; butta = f.parentFile?.let { it to true } })
                }
                butta?.let { (b, eCartella) ->
                    AlertDialog(onDismissRequest = { butta = null }, containerColor = Tinte.carta,
                        title = { Text("Move “${b.name}” to the Trash?") },
                        text = { Text(if (eCartella) "The whole folder, with everything inside. You can restore it from the Trash in 151 Storage for 30 days."
                                      else "You can restore it from the Trash in 151 Storage for 30 days.") },
                        confirmButton = { Button(onClick = { butta = null; avvisa(cestina(b, radice) ?: "“${b.name}” moved to the Trash"); rimosso(b) }) { Text("Move to Trash") } },
                        dismissButton = { TextButton(onClick = { butta = null }) { Text("Cancel") } })
                }
            }
        }
    }
}

@Composable
fun Nascoste(segni: Segni, aggiorna: () -> Unit) {
    if (segni.nascoste.isEmpty()) return
    var menu by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { menu = true }) { Text("Hidden folders (${segni.nascoste.size})") }
        DropdownMenu(menu, { menu = false }) {
            for (n in segni.nascoste.sorted()) DropdownMenuItem({ Text("Show “$n” again") }, { menu = false; segni.nascondi(n, false); aggiorna() })
        }
    }
}
