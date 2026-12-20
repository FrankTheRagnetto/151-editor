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
}

private val immagini = java.util.concurrent.ConcurrentHashMap<String, java.util.Optional<ImageBitmap>>()

/** Un'immagine (anteprima, icona) letta e decodificata FUORI dal disegno (sul disegno fermava la pagina fino a 260 ms);
 *  [file] gira anche lui fuori (stat, magick). Finché non è pronta: null, la scheda mostra il suo segnaposto. */
@Composable
fun immagineDi(vararg chiavi: Any?, file: () -> File?): ImageBitmap? =
    produceState<ImageBitmap?>(null, *chiavi) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            file()?.let { f -> immagini.getOrPut(f.path) {
                java.util.Optional.ofNullable(runCatching { org.jetbrains.skia.Image.makeFromEncoded(f.readBytes()).toComposeImageBitmap() }.getOrNull()) }.orElse(null) }
        }
    }.value

fun main(args: Array<String>) { if ("--tasca" in args) kotlin.system.exitProcess(giroTasca(args)); Misura.da(args); finestra() }

fun finestra() = application {
    // a tutto schermo, con la sua icona; la classe della finestra combacia con StartupWMClass del .desktop
    // su XWayland «Maximized» da solo lascia il contenuto a 800×600: la misura dello schermo va data anche come grandezza
    val schermo = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    val stato = rememberWindowState(placement = WindowPlacement.Maximized, size = DpSize(schermo.width.dp, schermo.height.dp))
    Window(onCloseRequest = ::exitApplication, title = "151 Editor", state = stato, icon = painterResource("icona.png")) {
        val scala = remember { scalaSchermo() }
        CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(scala, 1f)) {
        MaterialTheme(colorScheme = darkColorScheme(primary = Tinte.accento, background = Tinte.fondo, surface = Tinte.carta)) {
            Surface(Modifier.fillMaxSize(), color = Tinte.fondo) { Porta() }
        }
        }
    }
}

@Composable
fun Porta() {
    var radice by remember { mutableStateOf(Impostazioni.cartella()) }
    val r = radice
    if (r == null) { Scegli { radice = it }; return }

    val segni = remember(r) { Segni(r) }
    val indice = remember(r) { Indice(r) }
    var voci by remember(r) { mutableStateOf(indice.salvato() ?: emptyList()) }
    var quando by remember(r) { mutableStateOf(indice.quando()) }
    var cerco by remember(r) { mutableStateOf<Int?>(null) }
    var montare by remember(r) { mutableStateOf(emptyList<Voce>()) }   // cartelle di clip dal telefono
    var nonLette by remember(r) { mutableStateOf(0) }
    var giro by remember(r) { mutableStateOf(0) }       // cambia → la griglia rilegge completati e nascoste
    var anteprime by remember { mutableStateOf(0) }     // cambia → un'anteprima nuova è pronta
    var stanza by remember { mutableStateOf<Programma?>(null) }
    // filtro, scheda scelta e cerca sopra key(giro): il ✓ non li azzera; una stanza nuova sì (solo stato del disegno)
    var filtro by remember(stanza) { mutableStateOf(Filtro.DAFARE) }
    var scelta by remember(stanza) { mutableStateOf<String?>(null) }
    var cerca by remember(stanza) { mutableStateOf("") }
    var avviso by remember { mutableStateOf<String?>(null) }

    fun rileggi() {
        if (cerco != null) return
        cerco = 0
        thread(isDaemon = true) {
            val nuove = indice.rileggi(segni.nascoste, altre = Impostazioni.altre())
            val clip = daMontare(r)   // anche lui legge la Box: qui, mai nel disegno
            montare = clip
            if (nuove != null) { voci = nuove; quando = System.currentTimeMillis(); nonLette = indice.nonLette }
            cerco = null
        }
    }
    // si rilegge da solo all'apertura e ogni 10 minuti: niente bottoni da premere
    LaunchedEffect(r) { while (true) { rileggi(); kotlinx.coroutines.delay(10 * 60_000L) } }
    // le cartelle di clip si vedono subito, senza aspettare il giro intero della Box
    LaunchedEffect(r) { montare = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { daMontare(r) } }
    if (Misura.attiva) Misura.Pilota { stanza = it; avviso = null }

    Column(Modifier.fillMaxSize().padding(28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (stanza != null) {
                TextButton(onClick = { stanza = null }) { Text("‹ Home", fontSize = 18.sp) }
                Spacer(Modifier.width(8.dp))
            }
            Text(stanza?.let { "${it.stanza} · ${it.nome}" } ?: "151 Editor", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Tinte.testo)
            Spacer(Modifier.weight(1f))
            Text(cerco?.let { "Checking the Box…" }
                ?: (if (quando > 0) "Updated ${SimpleDateFormat("HH:mm").format(Date(quando))}" else "") +
                    (if (nonLette > 0) " · the Box didn't answer for $nonLette folders: showing them as before" else ""), color = Tinte.piano)
        }
        avviso?.let { Text(it, color = Tinte.accento, modifier = Modifier.padding(top = 6.dp)) }
        Spacer(Modifier.height(20.dp))
        key(giro) {
            val visibili = voci.filter { !segni.nascosto(it.percorso) } + montare
            val s = stanza
            if (s == null) Casa(visibili) { stanza = it; avviso = null }
            else Libreria(s, visibili.filter { stanzaDi(it) == s }, segni, r, anteprime,
                filtro = filtro, filtra = { filtro = it; scelta = null }, scelta = scelta, scegli = { scelta = it },
                cerca = cerca, cercaCosi = { cerca = it },
                aggiorna = { giro++ }, rileggi = { rileggi() }, anteprimaPronta = { anteprime++ }, avvisa = { avviso = it },
                rimosso = { b -> val via = { v: Voce -> v.percorso != b.path && !v.percorso.startsWith(b.path + "/") }; voci = voci.filter(via); montare = montare.filter(via) })
        }
    }
}

@Composable
fun Scegli(scelta: (File) -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("151 Editor", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Tinte.testo)
        Spacer(Modifier.height(12.dp))
        Text("Choose the folder where your projects live.", color = Tinte.piano, fontSize = 18.sp)
        Spacer(Modifier.height(20.dp))
        Button(onClick = { scegliCartella()?.let { Impostazioni.scegli(it); scelta(it) } }) { Text("Choose folder") }
    }
}

fun scegliCartella(): File? {
    val ch = JFileChooser(System.getProperty("user.home")).apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY; dialogTitle = "Projects folder" }
    return if (ch.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) ch.selectedFile else null
}


/** La scala dello schermo (Plasma a 150% = Xft.dpi 144): su XWayland Compose disegna a 100% e tutto esce minuscolo. */
fun scalaSchermo(): Float = runCatching {
    val p = ProcessBuilder("xrdb", "-query").redirectErrorStream(true).start()
    val dpi = p.inputStream.bufferedReader().readText().lineSequence().firstOrNull { it.startsWith("Xft.dpi:") }?.substringAfter(':')?.trim()?.toFloat()
    p.waitFor(); dpi?.let { (it / 96f).coerceIn(1f, 3f) }
}.getOrNull() ?: System.getenv("GDK_SCALE")?.toFloatOrNull() ?: 1f
