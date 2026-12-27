package com.the151universe.art.pc

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.io.File

/** Una stanza: i progetti di un programma (filtri, cerca, schede); clic = sceglie, doppio clic = apre nel programma vero (come Storage, 20/12). Solo disegno: mai disco qui (#fs18), i gesti che scrivono passano da [sullaBox]. */
enum class Filtro(val nome: String) { DAFARE("To do"), COMPLETATI("Completed"), TUTTI("All") }

/** Una stanza senza schede dice perché: la Box mai letta, cartelle nascoste, o davvero niente. */
fun fraseVuota(p: Programma, cartella: String, letta: Boolean, staccata: Boolean, nascoste: Int): String = when {
    !letta && staccata -> "The Box isn't connected: your projects will show up when it is."
    !letta -> "Checking the Box: your projects will show up here."
    nascoste > 0 -> "No ${p.nome} projects in the folders you see: ${if (nascoste == 1) "1 folder is" else "$nascoste folders are"} hidden."
    else -> "No ${p.nome} projects in $cartella yet."
}

/** La stanza ha progetti ma filtro o ricerca non ne lasciano: una ricerca senza risultati lo dice con le parole del telefono.
 *  Se quel che si cerca c'è ma sotto l'altro filtro ([altrove] quanti), lo dice: «No project matches» era falso (#n8h6). */
fun fraseNiente(cerca: String, filtro: Filtro = Filtro.TUTTI, altrove: Int = 0): String {
    if (cerca.isBlank()) return "Nothing here."
    val q = cerca.trim()
    if (altrove == 0 || filtro == Filtro.TUTTI) return "No project matches “$q”."
    val altro = if (filtro == Filtro.DAFARE) Filtro.COMPLETATI else Filtro.DAFARE
    return "No project matches “$q” in ${filtro.nome}: $altrove in ${altro.nome}."
}

/** La ricerca guarda il percorso e il nome sulla scheda; gli spazi attorno non contano («stem poster » non trovava niente, #n8h6). */
fun trovata(v: Voce, segni: Segni, cerca: String): Boolean = cerca.trim().let { q ->
    q.isEmpty() || segni.relativo(v.percorso).contains(q, ignoreCase = true) || v.nome?.contains(q, ignoreCase = true) == true }

/** Quanti progetti dell'Editor stanno dentro [cartella], ognuno una volta: dall'elenco in memoria, mai dal disco. */
fun quantiIn(cartella: File, voci: List<Voce>): Int = voci.distinctBy { it.percorso }.count { sotto(File(it.percorso), listOf(cartella)) }

/** Cosa va nel cestino con la cartella attorno a un progetto: detto prima del clic. */
fun fraseCartella(nome: String, quanti: Int) = "The whole folder “$nome”, with ${if (quanti == 1) "the project" else "the $quanti projects"} inside."

/** I pixel di Aseprite restano netti; foto, loghi e render rimpiccioliti si ammorbidiscono, o i bordi escono a scalini. */
fun filtroImmagine(p: Programma) = if (p.nome == "Aseprite") FilterQuality.None else FilterQuality.Medium

private val FRA = 16.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Libreria(p: Programma, voci: List<Voce>, segni: Segni, radice: File, anteprime: Int, godot: String?,
             filtro: Filtro, filtra: (Filtro) -> Unit, scelta: String?, scegli: (String?) -> Unit, cerca: String, cercaCosi: (String) -> Unit, vuota: String, quantiIn: (File) -> Int,
             nostre: List<File>, rileggi: () -> Unit, anteprimaPronta: () -> Unit, avvisa: (String?) -> Unit, montato: () -> Unit, confermato: (Voce) -> Unit, rimosso: (File) -> Unit) {
    // [Segni] è stato di Compose: un ✓ rifà l'elenco, un'anteprima in arrivo no
    val mostrate by remember(voci, segni, filtro, cerca) { derivedStateOf { voci.filter {
        (filtro == Filtro.TUTTI || (filtro == Filtro.COMPLETATI) == segni.completato(it.percorso)) &&
            trovata(it, segni, cerca)
    }.sortedByDescending { it.modificato } } }
    val icona = immagineDi(p) { Anteprime.icona(p) }
    val fuoco = remember { FocusRequester() }
    val griglia = rememberLazyGridState(); val filo = rememberCoroutineScope()
    // i tasti valgono appena entrati, senza un clic prima, e anche quando la scheda col fuoco se ne va (✓, cestino)
    var haFuoco by remember { mutableStateOf(false) }
    LaunchedEffect(haFuoco) { if (!haFuoco) { withFrameNanos { }; runCatching { fuoco.requestFocus() } } }
    // un filtro o una ricerca nuovi si guardano dalla cima: da metà lista si vedeva la coda dei risultati (#n8h6)
    LaunchedEffect(filtro, cerca) { griglia.scrollToItem(0) }
    /** Una schermata di file intere: la prima riga sotto non è mai tagliata a metà. */
    fun pagina(verso: Int) { filo.launch {
        val riga = (griglia.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.height ?: return@launch) + griglia.layoutInfo.mainAxisItemSpacing
        griglia.scrollBy(verso * (griglia.layoutInfo.viewportSize.height / riga).coerceAtLeast(1) * riga.toFloat())
    } }

    // clic sul vuoto o Esc = nessuna scelta (Storage, CloudPane: vuoto / Key.Escape); Esc con qualcosa in Search svuota prima quello.
    // Pagina su/giù anche mentre si scrive in Search; Inizio/Fine lì sono del testo
    Column(Modifier.fillMaxSize()
        .onPreviewKeyEvent { when {
            it.type != KeyEventType.KeyDown -> false
            it.key == Key.PageDown -> { pagina(1); true }
            it.key == Key.PageUp -> { pagina(-1); true }
            else -> false } }
        .onKeyEvent { when {
            it.type != KeyEventType.KeyDown -> false
            it.key == Key.Escape && cerca.isNotEmpty() -> { cercaCosi(""); true }
            it.key == Key.Escape && scelta != null -> { scegli(null); true }
            it.key == Key.MoveHome -> { filo.launch { griglia.scrollToItem(0) }; true }
            it.key == Key.MoveEnd -> { filo.launch { if (mostrate.isNotEmpty()) griglia.scrollToItem(mostrate.lastIndex) }; true }
            else -> false } }
        .onFocusChanged { haFuoco = it.hasFocus }
        .focusRequester(fuoco)
        .focusable()
        // solo il tocco del mouse: `clickable` vale anche per Spazio e Invio, che risalivano dal campo Search e lo svuotavano del fuoco
        // («swag baller» restava «swag», #n8h6)
        .pointerInput(Unit) { detectTapGestures { scegli(null); runCatching { fuoco.requestFocus() } } }) {
        // due gruppi ai due capi della riga; se la finestra è stretta il secondo va a capo e Search si accorcia: niente fuori schermo
        FlowRow(Modifier.fillMaxWidth().padding(end = MARGINE), horizontalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (f in Filtro.entries) FilterChip(selected = filtro == f, onClick = { filtra(f) }, label = { Text(f.nome, maxLines = 1, softWrap = false) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Tinte.accento, selectedLabelColor = Tinte.bianco))
                CampoCerca(cerca, cercaCosi, Modifier.weight(1f, fill = false).width(320.dp))
            }
            FlowRow(Modifier.align(Alignment.CenterVertically), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Nascoste(segni) { n -> sullaBox(avvisa) { segni.nascondi(n, false); rileggi(); null } }  // una cartella mostrata di nuovo va riletta
                // i progetti a cartella (Godot) vivono spesso fuori dalla cartella dei progetti: l'utente dice dove (#gd18)
                if (p.file != null) TextButton(onClick = { scegliCartella { Impostazioni.aggiungiAltra(it); avvisa("Also looking in ${it.name}…"); rileggi() } }) { Text("Also look in…") }
                Button(onClick = { avvisa(apri(p, null) ?: "Opening ${p.nome}…") }) { Text("New project") }
            }
        }
        Spacer(Modifier.height(18.dp))
        if (mostrate.isEmpty()) Text(if (voci.isEmpty()) vuota else fraseNiente(cerca, filtro, if (cerca.isBlank() || filtro == Filtro.TUTTI) 0 else voci.count { trovata(it, segni, cerca) }), Modifier.padding(end = MARGINE), color = Tinte.piano, fontSize = 18.sp)
        Box {
            LazyVerticalGrid(GridCells.Adaptive(300.dp), state = griglia, contentPadding = PaddingValues(end = MARGINE), horizontalArrangement = Arrangement.spacedBy(FRA), verticalArrangement = Arrangement.spacedBy(FRA)) {
                items(mostrate, key = { it.percorso }) { v ->
                    Scheda(v, p, segni, radice, icona, anteprime, godot, quantiIn, nostre, anteprimaPronta, avvisa, montato, confermato, rimosso,
                        scelta = scelta == v.percorso, scegli = { scegli(v.percorso); runCatching { fuoco.requestFocus() } })
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(griglia), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 10.dp),
                style = ScrollbarStyle(48.dp, 8.dp, RoundedCornerShape(4.dp), 200, Tinte.piano.copy(alpha = 0.4f), Tinte.piano))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Scheda(v: Voce, p: Programma, segni: Segni, radice: File, icona: ImageBitmap?, anteprime: Int, godot: String?, quantiIn: (File) -> Int,
           nostre: List<File>, anteprimaPronta: () -> Unit, avvisa: (String?) -> Unit, montato: () -> Unit, confermato: (Voce) -> Unit, rimosso: (File) -> Unit,
           scelta: Boolean = false, scegli: () -> Unit = {}) {
    val f = progettoDi(v)   // Godot: la cartella del gioco, non project.godot (#gd18)
    val dentro = sotto(File(v.percorso), listOf(radice))   // solo in Projects si nasconde e si butta la cartella attorno (in Material sarebbe Uploads intera)
    val cestinabile = v.disegno || sotto(File(v.percorso), nostre)   // Projects e caricamenti (#up20), come dal telefono; altrove si apre e si guarda
    val rel = (if (v.disegno) segni.relativo(cartellaDisegno(f).path) else File(segni.relativo(f.path)).parent) ?: ""
    val fatto = segni.completato(v.percorso)
    var menu by remember { mutableStateOf(false) }
    var butta by remember { mutableStateOf<Pair<File, Boolean>?>(null) }   // cosa e se è una cartella: deciso qui, mai chiesto al disco
    var attorno by remember { mutableStateOf(false) }   // è la cartella attorno, non il progetto: si dice quanti progetti ha dentro
    var chiedi by remember { mutableStateOf(false) }   // gioco di un altro Godot: prima di aprirlo si chiede (#gz18)
    val apriOra = { apriVoce(p, v, segni, avvisa) { if (v.cartella) montato() }; Unit }
    val anteprima = immagineDi(v, anteprime) { Anteprime.di(v, anteprimaPronta) }   // cartella di clip: un fotogramma (#up20)
    // scelta = velo d'accento sulla carta e bordo d'accento più spesso; ✓ e ⋯ prendono il loro clic e non scelgono
    Column(Modifier.clip(RoundedCornerShape(16.dp)).background(Tinte.carta).background(if (scelta) Tinte.accento.copy(alpha = 0.22f) else Color.Transparent)
        .border(if (scelta) 2.dp else 1.dp, if (fatto || scelta) Tinte.accento else Tinte.riga, RoundedCornerShape(16.dp))
        .pointerHoverIcon(PointerIcon.Hand)
        .combinedClickable(onDoubleClick = { scegli(); if (riscriverebbe(v.versione, godot)) chiedi = true else apriOra() }, onClick = scegli)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.6f).background(Tinte.riga), contentAlignment = Alignment.Center) {
            if (anteprima != null) Image(anteprima, f.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
                filterQuality = filtroImmagine(p))
            else icona?.let { Image(it, p.nome, Modifier.size(96.dp), filterQuality = filtroImmagine(p)) }
        }
        // i due bottoni larghi quanto serve al dito del mouse (36, non 48 e 58): il resto è del nome; la riga resta alta com'era
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            val posto = if (dentro) rel else dove(f, radice)
            // il cartellino esce solo se qualcosa finisce coi puntini: su un nome già intero copriva il ○ per niente (#n8h6)
            var nomeTagliato by remember { mutableStateOf(false) }; var postoTagliato by remember { mutableStateOf(false) }
            TooltipArea({ if (nomeTagliato || postoTagliato) PerIntero(nomeDi(v), posto) }, Modifier.weight(1f)) {
                Column(Modifier.fillMaxWidth()) {
                    Text(nomeDi(v), color = Tinte.testo, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        onTextLayout = { nomeTagliato = it.hasVisualOverflow })
                    Text(posto, color = Tinte.piano, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, onTextLayout = { postoTagliato = it.hasVisualOverflow })
                }
            }
            Bottoncino({ sullaBox(avvisa) { segni.segnaCompletato(v.percorso, !fatto); null } }) {
                Text(if (fatto) "✓" else "○", fontSize = 20.sp, color = if (fatto) Tinte.accento else Tinte.piano)
            }
            Box {
                Bottoncino({ menu = true }) { Text("⋯", fontSize = 20.sp, color = Tinte.piano) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Open folder") }, { menu = false; (if (p.file != null) f else if (v.disegno) cartellaDisegno(f) else f.parentFile)?.let(::apriCartella) })
                    if (dentro && rel.isNotEmpty() && !v.disegno) DropdownMenuItem({ Text("Hide folder “$rel”") }, { menu = false; sullaBox(avvisa) { segni.nascondi(rel, true); null } })
                    if (cestinabile) DropdownMenuItem({ Text("Move to Trash") }, { menu = false; when { v.disegno -> butta = f to false; v.cartella || p.file != null -> butta = f to true; else -> chiediCestino(f) { butta = it } } })
                    if (dentro && rel.isNotEmpty() && !v.disegno) DropdownMenuItem({ Text("Move folder “$rel” to Trash") }, { menu = false; attorno = true; butta = f.parentFile?.let { it to true } })
                }
                if (chiedi) AlertDialog(onDismissRequest = { chiedi = false }, containerColor = Tinte.carta,
                    title = { Text("“${nomeDi(v)}” was made with Godot ${v.versione}") },
                    text = { Text("Opening it in Godot $godot rewrites its project file to $godot.") },
                    confirmButton = { Button(onClick = { chiedi = false; confermato(v); apriOra() }) { Text("Open in Godot $godot") } },
                    dismissButton = { TextButton(onClick = { chiedi = false }) { Text("Cancel") } })
                butta?.let { (b, eCartella) ->
                    val via = { butta = null; attorno = false }
                    AlertDialog(onDismissRequest = via, containerColor = Tinte.carta,
                        title = { Text("Move “${if (v.disegno) nomeDi(v) else b.name}” to the Trash?") },
                        text = { Text(if (v.disegno) "The photo and its clean copies. You can restore them from the Trash in 151 Storage for 30 days."
                                      else if (attorno) "${fraseCartella(b.name, remember(b) { quantiIn(b) })} You can restore it from the Trash in 151 Storage for 30 days."
                                      else if (eCartella) "The whole folder, with everything inside. You can restore it from the Trash in 151 Storage for 30 days."
                                      else "You can restore it from the Trash in 151 Storage for 30 days.") },
                        confirmButton = { Button(onClick = { via(); sullaBox(avvisa) { cestinaVoce(v, b, radice, rimosso) } }) { Text("Move to Trash") } },
                        dismissButton = { TextButton(onClick = via) { Text("Cancel") } })
                }
            }
        }
    }
}

/** Search alto quanto i filtri accanto (32 dp, fisso: scrivendo le schede non si muovono). È il campo di Material coi suoi colori e il suo
 *  bordo, ma con meno aria sopra e sotto: OutlinedTextField quell'aria non la lascia togliere e sotto i 56 dp taglia il testo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CampoCerca(cerca: String, cercaCosi: (String) -> Unit, modifier: Modifier) {
    val tocco = remember { MutableInteractionSource() }
    BasicTextField(cerca, cercaCosi, modifier.height(FilterChipDefaults.Height), singleLine = true, interactionSource = tocco,
        textStyle = LocalTextStyle.current.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary)) { testo ->
        OutlinedTextFieldDefaults.DecorationBox(cerca, testo, enabled = true, singleLine = true, visualTransformation = VisualTransformation.None, interactionSource = tocco,
            placeholder = { Text("Search", maxLines = 1) }, contentPadding = PaddingValues(horizontal = 12.dp))
    }
}

/** Un bottone tondo e piccolo della scheda. */
@Composable
private fun Bottoncino(premi: () -> Unit, segno: @Composable () -> Unit) =
    Box(Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button, onClick = premi), contentAlignment = Alignment.Center) { segno() }

/** Il nome e la cartella per intero, fermandosi sopra: sulla scheda i lunghi finiscono coi puntini. */
@Composable
private fun PerIntero(nome: String, posto: String) = Column(Modifier.widthIn(max = 600.dp).background(Tinte.riga, RoundedCornerShape(8.dp))
    .border(1.dp, Tinte.piano.copy(alpha = 0.4f), RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) {
    Text(nome, color = Tinte.testo, fontSize = 15.sp)
    if (posto.isNotEmpty()) Text(posto, color = Tinte.piano, fontSize = 14.sp)
}

@Composable
fun Nascoste(segni: Segni, mostra: (String) -> Unit) {
    if (segni.nascoste.isEmpty()) return
    var menu by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { menu = true }) { Text("Hidden folders (${segni.nascoste.size})") }
        DropdownMenu(menu, { menu = false }) {
            for (n in segni.nascoste.sorted()) DropdownMenuItem({ Text("Show “$n” again") }, { menu = false; mostra(n) })
        }
    }
}
