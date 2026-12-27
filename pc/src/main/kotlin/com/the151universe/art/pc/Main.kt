package com.the151universe.art.pc

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.zIndex
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.swing.JFileChooser

/** I colori del telefono (res/values/colors.xml, un posto solo): letti, mai riscritti a mano. */
object Tinte {
    private val c: Map<String, Long> = run {
        val xml = Tinte::class.java.getResourceAsStream("/colors.xml")?.bufferedReader()?.readText() ?: ""
        Regex("<color name=\"(\\w+)\">#([0-9A-Fa-f]{6,8})</color>").findAll(xml).associate { m ->
            val h = m.groupValues[2]; m.groupValues[1] to (if (h.length == 6) 0xFF000000 or h.toLong(16) else h.toLong(16))
        }
    }
    private fun t(n: String, riserva: Long) = Color((c[n] ?: riserva).toInt())
    val fondo = t("fondo", 0xFF1E1E1E); val carta = t("carta", 0xFF252525); val riga = t("riga", 0xFF303030)
    val testo = t("testo", 0xFFE6E6E6); val piano = t("testo_piano", 0xFF9A9A9A); val accento = t("accento", 0xFF8B5CF6)
    val bianco = t("bianco", 0xFFFFFFFF)
}

/** I colori di Material: sopra l'accento si scrive in bianco, come sul telefono (themes.xml colorOnPrimary; 4,2:1). Senza dirlo era viola scuro, 3,1:1. */
val VESTITO = darkColorScheme(primary = Tinte.accento, onPrimary = Tinte.bianco, background = Tinte.fondo, surface = Tinte.carta)

/** Le immagini già decodificate, al massimo [tetto] byte: oltre, esce quella vista da più tempo (tenerle tutte erano fino a 2 GB
 *  dopo aver scorso le stanze). Una scheda sullo schermo tiene la sua da sé; quella uscita si rilegge dalla cache su disco. */
class Immagini(private val tetto: Long) {
    private val m = LinkedHashMap<String, java.util.Optional<ImageBitmap>>(64, 0.75f, true)
    @get:Synchronized var byte = 0L; private set
    private fun peso(i: java.util.Optional<ImageBitmap>) = i.map { it.width * it.height * 4L }.orElse(0L)
    @Synchronized private fun cerca(k: String) = m[k]
    @Synchronized private fun metti(k: String, i: java.util.Optional<ImageBitmap>) {
        m.put(k, i)?.let { byte -= peso(it) }; byte += peso(i)
        val vecchie = m.entries.iterator()
        while (byte > tetto && vecchie.hasNext()) { val e = vecchie.next(); if (e.key != k) { byte -= peso(e.value); vecchie.remove() } }
    }
    /** [leggi] gira fuori dal lucchetto: due insieme al peggio decodificano due volte, ma nessuna aspetta l'altra. */
    fun di(k: String, leggi: () -> ImageBitmap?): ImageBitmap? =
        (cerca(k) ?: java.util.Optional.ofNullable(leggi()).also { metti(k, it) }).orElse(null)
}
private val immagini = Immagini(128L shl 20)   // circa 200 anteprime: quattro schermate della stanza più piena

/** Un'immagine (anteprima, icona) letta e decodificata FUORI dal disegno (#fs18: sul disegno fermava la pagina fino a 260 ms);
 *  [file] gira anche lui fuori (stat, magick). Finché non è pronta: null, la scheda mostra il suo segnaposto. */
@Composable
fun immagineDi(vararg chiavi: Any?, file: () -> File?): ImageBitmap? =
    produceState<ImageBitmap?>(null, *chiavi) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            file()?.let { f -> immagini.di(f.path) { runCatching { org.jetbrains.skia.Image.makeFromEncoded(f.readBytes()).toComposeImageBitmap() }.getOrNull() } }
        }
    }.value

fun main(args: Array<String>) { if ("--tasca" in args) kotlin.system.exitProcess(giroTasca(args)); Misura.da(args); finestra() }

fun finestra() = application {
    // a tutto schermo, con la sua icona (#ed18); la classe della finestra combacia con StartupWMClass del .desktop
    // su XWayland «Maximized» da solo lascia il contenuto a 800×600 (PC di sviluppo, 18/12): la misura dello schermo va data anche come grandezza
    val schermo = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    val stato = rememberWindowState(placement = WindowPlacement.Maximized, size = DpSize(schermo.width.dp, schermo.height.dp))
    Window(onCloseRequest = ::exitApplication, title = "151 Editor", state = stato, icon = painterResource("icona.png")) {
        val scala = remember { scalaSchermo() }
        LaunchedEffect(Unit) { kotlinx.coroutines.delay(300); scalda(scala) }
        CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(scala, 1f)) {
        MaterialTheme(colorScheme = VESTITO) {
            Surface(Modifier.fillMaxSize(), color = Tinte.fondo) { Porta() }
        }
        }
    }
}

/** La prima stanza aperta fermava la pagina circa 200 ms, anche vuota: Java carica chip, campo, griglia e scheda la prima volta.
 *  Si paga appena la Casa è disegnata e niente si muove, con una stanza finta fuori schermo: niente Box, niente scritto, niente
 *  programmi. Sul filo della finestra, MAI su un altro: due scene di Compose su fili diversi si aspettano a vicenda per sempre (provato). */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
suspend fun scalda(scala: Float) {
    val r = File("/nessuna-cartella"); val v = Voce("$r/x/x.fcproj", 1, 1)
    val s = androidx.compose.ui.ImageComposeScene(1280, 800, androidx.compose.ui.unit.Density(scala)) { MaterialTheme(VESTITO) {
        Libreria(FILMCRAFT, listOf(v), Segni(r), r, 0, null, Filtro.DAFARE, {}, null, {}, "", {}, "", { 0 }, emptyList(), {}, {}, {}, {}, {}, {})
    } }
    try { for (i in 0..2) { s.render(i * 16_000_000L).close(); withFrameNanos { } } } finally { s.close() }
}

@Composable
fun Porta() {
    var radice by remember { mutableStateOf(Impostazioni.scelta()) }
    val r = radice
    if (r == null) { Scegli { radice = it }; return }

    val segni = remember(r) { Segni(r) }
    val indice = remember(r) { Indice(r) }
    var voci by remember(r) { mutableStateOf(indice.salvato() ?: emptyList()) }
    var quando by remember(r) { mutableStateOf(indice.quando()) }
    var cerco by remember(r) { mutableStateOf(false) }
    var staccata by remember(r) { mutableStateOf(!r.isDirectory) }     // la Box non è montata: si mostra l'elenco salvato, mai «scegli la cartella»
    var montare by remember(r) { mutableStateOf(emptyList<Voce>()) }   // cartelle di clip dal telefono (#ph18) e i loro progetti (#fc18)
    var carta by remember(r) { mutableStateOf(emptyList<Voce>()) }     // disegni su carta (#dnh8)
    var nostre by remember(r) { mutableStateOf(listOf(r)) }            // da dove si può cestinare: trovare Material tocca la Box, quindi non nel disegno
    var nonLette by remember(r) { mutableStateOf(0) }
    var anteprime by remember { mutableStateOf(0) }     // cambia → un'anteprima nuova è pronta
    var stanza by remember { mutableStateOf(Misura.stanzaIniziale) }
    // filtro, scheda scelta e cerca: una stanza nuova li azzera (solo stato del disegno)
    var filtro by remember(stanza) { mutableStateOf(Filtro.DAFARE) }
    var scelta by remember(stanza) { mutableStateOf<String?>(null) }
    var cerca by remember(stanza) { mutableStateOf("") }
    var avviso by remember { mutableStateOf<Avviso?>(null) }
    var godot by remember { mutableStateOf<String?>(null) }   // la versione del Godot installato, chiesta una volta in sottofondo (#gz18)
    LaunchedEffect(Unit) { godot = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { godotInstallato() } }

    fun leggiMateriale() { val m = Impostazioni.materiale(r); nostre = cartelleNostre(r, m); runCatching { montare = clipEProgetti(r, m) }; runCatching { carta = disegni(r, m) } }   // non letti = restano quelli di prima
    val giro = remember(r) { UnoPerVolta {
        cerco = true
        try {
            staccata = !r.isDirectory
            if (!staccata) {
                runCatching { segni.leggi() }   // non letti = restano quelli di prima
                val cestinati = indice.tolti
                val nuove = indice.rileggi(segni.nascoste, altre = Impostazioni.altre())
                leggiMateriale()   // anche lui legge la Box: qui, mai nel disegno
                if (nuove != null) { voci = nuove; quando = System.currentTimeMillis(); nonLette = indice.nonLette; indice.dimentica(cestinati) }
                anteprime++   // la Box è tornata: le schede in vista richiedono l'anteprima che prima non si leggeva (restavano con l'icona, #n8h6)
            }
        } finally { cerco = false }
    } }
    // si rilegge da solo all'apertura e ogni 10 minuti: niente bottoni da premere (18/12)
    LaunchedEffect(r) { while (true) { giro.chiedi(accoda = false); kotlinx.coroutines.delay(10 * 60_000L) } }
    // le cartelle di clip si vedono subito, senza aspettare il giro intero della Box
    LaunchedEffect(r) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { leggiMateriale() } }
    if (Misura.attiva) Misura.Pilota { stanza = it; avviso = null }
    avviso?.let { a -> LaunchedEffect(a) { kotlinx.coroutines.delay(a.durata); avviso = null } }
    // rifatte solo quando cambia ciò da cui nascono, mai a ogni ridisegno (un'anteprima in arrivo, una lettera in Search): sono migliaia
    val schede by remember(r) { derivedStateOf { indice.senzaTolti(visibili(montare, voci, carta, segni)) } }
    val perStanza by remember(r) { derivedStateOf { schede.groupBy(::stanzaDi) } }

    // il messaggio se ne va da solo o al gesto dopo: qui passa ogni clic, prima che arrivi a chi tocca
    Column(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope { while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) avviso = null }
    }.padding(start = MARGINE, top = MARGINE, bottom = MARGINE)) {
        // alta uguale in Casa e nelle stanze (48 = un bottone): entrando il titolo non si sposta
        Row(Modifier.fillMaxWidth().padding(end = MARGINE).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (stanza != null) {
                TextButton(onClick = { stanza = null }) { Text("‹ Home", fontSize = 18.sp) }
                Spacer(Modifier.width(8.dp))
            }
            Text(stanza?.let { "${it.stanza} · ${it.nome}" } ?: "151 Editor", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Tinte.testo, maxLines = 1)
            Spacer(Modifier.width(16.dp))
            Text(when {
                cerco -> "Checking the Box…"
                staccata -> "The Box isn't connected"
                else -> (if (quando > 0) aggiornato(quando) else "") +
                    (if (nonLette > 0) " · the Box didn't answer for $nonLette folders: showing them as before" else "")
            }, Modifier.weight(1f), color = Tinte.piano, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (staccata && !cerco) TextButton(onClick = { giro.chiedi() }) { Text("Try again", fontSize = 18.sp) }
        }
        // il messaggio vive nello spazio sotto il titolo e galleggia: comparendo o andandosene non sposta niente; uno lungo va a capo sopra la pagina
        Box(Modifier.zIndex(1f).padding(end = MARGINE).height(20.dp).wrapContentHeight(Alignment.Top, unbounded = true)) {
            avviso?.let { Text(it.testo, Modifier.background(Tinte.fondo), color = Tinte.accento, lineHeight = 20.sp) }
        }
        val s = stanza
        if (s == null) Box(Modifier.padding(end = MARGINE)) { Casa(schede) { stanza = it; avviso = null } }
        else Libreria(s, perStanza[s] ?: emptyList(), segni, r, anteprime, godot,
            filtro = filtro, filtra = { filtro = it; scelta = null }, scelta = scelta, scegli = { scelta = it },
            cerca = cerca, cercaCosi = { cerca = it }, vuota = fraseVuota(s, r.name, letta = quando > 0, staccata = staccata, nascoste = segni.nascoste.size),
            quantiIn = { c -> quantiIn(c, montare + voci + carta) },
            nostre = nostre, rileggi = { giro.chiedi() }, anteprimaPronta = { anteprime++ }, avvisa = { t -> avviso = t?.let(::Avviso) },
            montato = { montare = clipEProgetti(r, Impostazioni.materiale(r)) },   // la cartella è diventata un progetto: la scheda cambia subito (#fc18)
            confermato = { v -> voci = confermata(voci, v, godot) },
            rimosso = indice::togli)
    }
}

/** Lo spazio attorno alla pagina; a destra lo mette ogni pezzo da sé, così la barra di scorrimento sta nel margine. */
val MARGINE = 28.dp

/** Un messaggio in alto; ognuno è diverso anche a parole uguali, così il suo tempo riparte. Più è lungo, più resta. */
class Avviso(val testo: String) { val durata = (4_000L + 50L * testo.length).coerceAtMost(15_000L) }

/** «Updated 18:05»; di un altro giorno anche la data («Updated 22 Dec, 18:05»), o un elenco di ieri sembrerebbe di oggi. */
fun aggiornato(quando: Long, adesso: Long = System.currentTimeMillis()): String {
    fun f(forma: String, t: Long) = SimpleDateFormat(forma, Locale.ENGLISH).format(Date(t))
    return "Updated " + f(if (f("yyyyMMdd", quando) == f("yyyyMMdd", adesso)) "HH:mm" else "d MMM, HH:mm", quando)
}

@Composable
fun Scegli(scelta: (File) -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("151 Editor", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Tinte.testo)
        Spacer(Modifier.height(12.dp))
        Text("Choose the folder where your projects live.", color = Tinte.piano, fontSize = 18.sp)
        Spacer(Modifier.height(20.dp))
        Button(onClick = { scegliCartella { Impostazioni.scegli(it); scelta(it) } }) { Text("Choose folder") }
    }
}

/** Il dialogo del sistema: quello di Plasma, altrimenti quello di GNOME; escono 0 = scelta, 1 = annullato. */
var dialoghiCartella: List<List<String>> = System.getProperty("user.home").let { casa -> listOf(
    listOf("kdialog", "--title", "Choose folder", "--getexistingdirectory", casa),
    listOf("zenity", "--file-selection", "--directory", "--title=Choose folder", "--filename=$casa/")) }
private val scegliendo = java.util.concurrent.atomic.AtomicBoolean()

/** Chiede una cartella fuori dal disegno (la finestra resta viva); annullato = niente. Uno per volta: un secondo clic non ne apre un altro. */
fun scegliCartella(scelta: (File) -> Unit) {
    if (scegliendo.compareAndSet(false, true)) kotlin.concurrent.thread(isDaemon = true) { try { chiediCartella()?.let(scelta) } finally { scegliendo.set(false) } }
}

/** [riserva]: il dialogo di Java, minuscolo e grigio, solo se il sistema non ne ha uno suo. */
fun chiediCartella(riserva: () -> File? = ::cartellaDaJava): File? {
    for (cmd in dialoghiCartella) {
        if (!eseguibile(cmd.first())) continue
        val p = runCatching { ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.DISCARD).start() }.getOrNull() ?: continue
        val detto = p.inputStream.bufferedReader().readText().removeSuffix("\n")
        when (p.waitFor()) { 0 -> return File(detto).takeIf { detto.isNotBlank() && it.isDirectory }; 1 -> return null }   // altro = non è partito: il prossimo
    }
    return riserva()
}

private fun cartellaDaJava(): File? {
    var c: File? = null
    javax.swing.SwingUtilities.invokeAndWait {
        val ch = JFileChooser(System.getProperty("user.home")).apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY; dialogTitle = "Choose folder" }
        if (ch.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) c = ch.selectedFile
    }
    return c
}

/** La scala dello schermo (Plasma a 150% = Xft.dpi 144): su XWayland Compose disegna a 100% e tutto esce minuscolo. */
fun scalaSchermo(): Float = runCatching {
    val p = ProcessBuilder("xrdb", "-query").redirectErrorStream(true).start()
    val dpi = p.inputStream.bufferedReader().readText().lineSequence().firstOrNull { it.startsWith("Xft.dpi:") }?.substringAfter(':')?.trim()?.toFloat()
    p.waitFor(); dpi?.let { (it / 96f).coerceIn(1f, 3f) }
}.getOrNull() ?: System.getenv("GDK_SCALE")?.toFloatOrNull() ?: 1f
