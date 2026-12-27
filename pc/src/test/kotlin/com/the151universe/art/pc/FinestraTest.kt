package com.the151universe.art.pc

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** La Porta vera disegnata fuori schermo, con la rotella e i clic di una mano; cartelle finte, nessun programma lanciato. */
@OptIn(ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class FinestraTest {
    private fun cartella(): File = Files.createTempDirectory(File(System.getenv("XDG_CACHE_HOME")).apply { mkdirs() }.toPath(), "finestra").toFile()

    /** Tutto ciò che Compose riprende (un `delay` finito, un'animazione) gira sul filo della prova, fra un fotogramma e l'altro.
     *  Col `Dispatchers.Unconfined` di serie un `delay` riprendeva sul filo dei timer MENTRE la prova disegnava: due lucchetti di
     *  Compose presi in ordine opposto, stallo vero (24/12: un'ora col lucchetto delle build in mano, #n8h6). */
    private class SulFilo : CoroutineDispatcher() {
        private val coda = ConcurrentLinkedQueue<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { coda.add(block) }
        fun gira() { while (true) (coda.poll() ?: return).run() }
    }
    private val filo = SulFilo()
    private fun scena(largo: Int, alto: Int, d: Float = 1f, dentro: @Composable () -> Unit) = ImageComposeScene(largo, alto, Density(d), filo, dentro)

    private inner class Mano(val s: ImageComposeScene) {
        var ora = 0L
        fun passa(ms: Int) { repeat(ms / 20) { ora += 20; filo.gira(); Snapshot.sendApplyNotifications(); s.render(ora * 1_000_000).close(); Thread.sleep(5) } }
        fun rotella(dove: Offset, quanto: Float) { s.sendPointerEvent(PointerEventType.Scroll, dove, scrollDelta = Offset(0f, quanto), timeMillis = ora); passa(200) }
        fun clic(dove: Offset) {
            s.sendPointerEvent(PointerEventType.Move, dove, timeMillis = ora); s.sendPointerEvent(PointerEventType.Press, dove, timeMillis = ora); passa(40)
            s.sendPointerEvent(PointerEventType.Release, dove, timeMillis = ora); passa(600)   // oltre il tempo del doppio clic
        }
        fun foto() = s.render(ora * 1_000_000).toComposeImageBitmap().toPixelMap()
        fun colore(x: Int, y: Int) = foto()[x, y]
        /** Un tasto che non scrive (Esc, Fine, pagina giù…). */
        fun tasto(k: Key) { for (t in listOf(KeyEventType.KeyDown, KeyEventType.KeyUp)) s.sendKeyEvent(KeyEvent(k, t)); passa(300) }
        fun scrivi(testo: String) { for (c in testo) s.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, c.code,
            nativeEvent = java.awt.event.KeyEvent(javax.swing.JPanel(), java.awt.event.KeyEvent.KEY_TYPED, 0, 0, java.awt.event.KeyEvent.VK_UNDEFINED, c))); passa(300) }
        /** Il primo e l'ultimo y (o x) dove c'è [c] in quel riquadro; null = non c'è. */
        fun righe(c: Color, xs: IntRange, ys: IntRange) = foto().let { f -> ys.filter { y -> xs.any { x -> f[x, y] == c } } }.let { if (it.isEmpty()) null else it.first()..it.last() }
        fun colonne(c: Color, xs: IntRange, ys: IntRange) = foto().let { f -> xs.filter { x -> ys.any { y -> f[x, y] == c } } }.let { if (it.isEmpty()) null else it.first()..it.last() }
    }

    /** Il numero del gioco messo a posto col ✓ scendendo lungo la prima colonna; null = nessun ✓ lì. */
    private fun metti(m: Mano, r: File): Int? {
        val prima = Segni(r).completati
        for (y in 180..760 step 14) {
            m.clic(Offset(X_FATTO, y.toFloat()))
            (Segni(r).completati - prima).singleOrNull()?.let { return it.substringAfter('g').substringBefore('/').toInt() }
        }
        return null
    }

    /** [stanza]: il nome della porta da cui si parte. */
    private fun conPorta(r: File, stanza: String, largo: Int = 1280, alto: Int = 800, prova: (Mano) -> Unit) {
        val porta = File(cartellaConfig(), "porta.json"); val vecchioLancio = lancia
        lancia = {}; Impostazioni.scegli(r); Misura.da(arrayOf("--stanza", stanza))
        val s = scena(largo, alto) { MaterialTheme(VESTITO) { Porta() } }
        try { prova(Mano(s)) } finally { s.close(); lancia = vecchioLancio; porta.delete(); Misura.da(arrayOf("--stanza", "nessuna")) }
    }

    private fun giochi(r: File, n: Int) = (1..n).forEach { i ->
        File(r, "g$i/project.godot").apply { parentFile.mkdirs(); writeText("config/name=\"g$i\"\n"); setLastModified(2_000_000_000_000L - i * 60_000L) } }

    /** Il ✓ non riporta la lista in cima: due ✓ di fila nello stesso punto, a metà lista, prendono due schede di metà lista. */
    @Test fun ilCompletatoLasciaLaListaDovE() {
        val r = cartella(); giochi(r, 60); Indice(r).rileggi(emptySet())
        conPorta(r, "Godot") { m ->
            m.passa(1000); repeat(12) { m.rotella(Offset(640f, 500f), 5f) }; m.passa(600)
            val primo = metti(m, r); val secondo = metti(m, r)
            assertTrue(primo != null && primo > 12, "la lista era scesa: $primo"); assertTrue(secondo != null && secondo > 12, "dopo il ✓ la lista è tornata in cima: $secondo")
        }
    }

    /** Box non montata: l'elenco salvato si vede ancora e la cartella scelta resta scelta. */
    @Test fun boxNonMontataMostraLElencoSalvato() {
        val box = cartella(); val r = File(box, "Projects"); giochi(r, 3); Indice(r).rileggi(emptySet())
        val via = File(box, "smontata"); assertTrue(r.renameTo(via))
        conPorta(r, "Godot") { m ->
            m.passa(1500); assertEquals(Tinte.carta, m.colore(60, 470), "la prima scheda dell'elenco salvato è sullo schermo")
            assertEquals(r, Impostazioni.scelta()); assertEquals(3, Indice(r).salvato()!!.size, "l'elenco salvato non si svuota")
        }
    }

    /** Il bordo alto delle schede della prima colonna, sotto la barra. */
    private fun schede(m: Mano) = m.righe(Tinte.carta, 60..60, 150..700)!!.first

    /** Il messaggio («Opening…») compare e se ne va, col tempo o al gesto dopo, senza spostare la pagina; la Search scritta neanche. */
    @Test fun nienteSiSposta() {
        val r = cartella(); giochi(r, 9); Indice(r).rileggi(emptySet())
        conPorta(r, "Godot") { m ->
            m.passa(1500); val prima = schede(m); val sotto = 77..95; val tutta = 28..900
            assertEquals(null, m.righe(Tinte.accento, tutta, sotto), "nessun messaggio ancora")
            fun nuovo() = m.clic(Offset(1190f, 125f))   // «New project»
            nuovo(); assertTrue(m.righe(Tinte.accento, tutta, sotto) != null, "il messaggio c'è"); assertEquals(prima, schede(m), "e le schede non si sono mosse")
            m.clic(Offset(1000f, 790f)); assertEquals(null, m.righe(Tinte.accento, tutta, sotto), "via al gesto dopo")
            nuovo(); val fino = System.currentTimeMillis() + 12_000
            while (System.currentTimeMillis() < fino && m.righe(Tinte.accento, tutta, sotto) != null) m.passa(400)
            assertEquals(null, m.righe(Tinte.accento, tutta, sotto), "via da solo"); assertEquals(prima, schede(m))
            m.clic(Offset(450f, 125f)); m.scrivi("g"); assertEquals(prima, schede(m), "scrivere in Search non sposta le schede")
            m.scrivi("zzz"); assertEquals(null, m.righe(Tinte.carta, 60..60, 200..700), "nessuna scheda con «gzzz»")
            m.tasto(Key.Escape); assertEquals(prima, schede(m), "Esc svuota la ricerca")
            // Spazio e Invio non buttano fuori dal campo: quello che si scrive dopo arriva ancora (#n8h6: «swag baller» restava «swag»)
            m.clic(Offset(450f, 125f)); m.scrivi("g"); m.tasto(Key.Spacebar); m.tasto(Key.Enter); m.scrivi("zzz")
            assertEquals(null, m.righe(Tinte.carta, 60..60, 200..700), "dopo Spazio e Invio si scrive ancora in Search")
            m.tasto(Key.Escape); assertEquals(prima, schede(m))
        }
    }

    /** Il titolo sta alla stessa altezza in Casa e in una stanza (nessuna lettera scende sotto la riga in «151 Editor» e «Games · Godot»). */
    @Test fun ilTitoloNonSiSpostaEntrando() {
        val r = cartella(); giochi(r, 1); Indice(r).rileggi(emptySet())
        val base = listOf("nessuna", "Godot").map { dove -> var y = 0
            conPorta(r, dove) { m -> m.passa(800); y = m.righe(Tinte.testo, 28..500, 0..95)!!.last }; y }
        assertEquals(base[0], base[1])
    }

    /** Pagina giù, Fine e Inizio appena entrati, senza un clic prima. */
    @Test fun iTastiScorrono() {
        val r = cartella(); giochi(r, 60); Indice(r).rileggi(emptySet())
        conPorta(r, "Godot") { m ->
            m.passa(1000); m.tasto(Key.PageDown); val giu = metti(m, r); assertTrue(giu != null && giu in 4..12, "una pagina sotto: $giu")
            m.tasto(Key.MoveEnd); val fine = metti(m, r); assertTrue(fine != null && fine > 48, "in fondo: $fine")
            m.tasto(Key.MoveHome); assertEquals(1, metti(m, r), "in cima")
        }
    }

    /** Finestra stretta: «New project» e la riga in alto restano dentro, tutti interi. */
    @Test fun inUnaFinestraStrettaNienteEsce() {
        val r = cartella(); giochi(r, 9); Indice(r).rileggi(emptySet())
        for (largo in listOf(1366, 900, 667, 520)) conPorta(r, "Godot", largo, 700) { m ->
            m.passa(1200); val f = m.foto()
            val piena = (100..260).mapNotNull { y -> (0 until largo).filter { f[it, y] == Tinte.accento }.takeIf { it.size > 60 } }
            assertTrue(piena.isNotEmpty(), "$largo: «New project» non si vede"); assertTrue(piena.maxOf { it.last() } <= largo - 28, "$largo: esce a destra")
            assertTrue(m.colonne(Tinte.piano, largo / 2 until largo, 30..70) != null, "$largo: «Updated» non si vede")
        }
    }

    /** Il nome prende lo spazio dei bottoni troppo larghi (prima si fermava a 319), senza arrivarci sopra. */
    @Test fun ilNomeUsaLoSpazioLibero() {
        val r = cartella(); giochi(r, 1); File(r, "g1/project.godot").writeText("config/name=\"${"Il ".repeat(40)}\"\n"); Indice(r).rileggi(emptySet())
        conPorta(r, "Godot") { m -> m.passa(1200); val y = schede(m); val x = m.colonne(Tinte.testo, 40..425, y..y + 40)!!
            assertTrue(x.last in 330..349, "il nome finisce a ${x.last}") }
    }

    /** Le porte della Casa da 1366×768 in su e più strette: nome su una riga sola, conto intero sotto. */
    @Test fun laCasaNonSpezzaINomi() {
        for ((largo, alto, d) in listOf(Triple(2561, 1338, 1.5f), Triple(1920, 1044, 1.5f), Triple(1366, 732, 1f), Triple(900, 564, 1.5f))) {
            val s = scena(largo, alto, d) { MaterialTheme(VESTITO) { Box(Modifier.fillMaxSize().background(Tinte.fondo).padding(28.dp)) { Casa(emptyList()) {} } } }
            try { val m = Mano(s); m.passa(1500); val f = m.foto()
                val y = (0 until alto).filter { y -> f[largo / 2, y] == Tinte.riga || f[(28 * d).toInt() + (40 * d).toInt(), y] == Tinte.riga }
                assertTrue(y.isNotEmpty(), "$largo: nessuna porta")
                if (largo > 1000) { val scala = minOf(1f, ((largo - 56 * d - 100 * d) / 6) / (236 * d)) * d
                    for (i in 0..5) { val passo = (largo - 56 * d + 20 * d) / 6; val x0 = (28 * d + passo * i).toInt(); val x1 = (x0 + passo - 20 * d).toInt()
                        val nome = m.righe(Tinte.testo, x0 + 4..x1 - 4, (y.first() + (y.last() - y.first()) * 0.6f).toInt()..y.last())
                        assertTrue(nome != null && nome.last - nome.first < 34 * scala, "$largo porta $i: nome su più righe $nome")
                        val x = m.colonne(Tinte.testo, x0..x1, nome!!); assertTrue(x!!.first > x0 + 4 && x.last < x1 - 4, "$largo porta $i: nome fuori dalla porta")
                        val conto = m.righe(Tinte.accento, x0 + 4..x1 - 4, nome.last..y.last()) ?: m.righe(Tinte.piano, x0 + 4..x1 - 4, nome.last..y.last())
                        assertTrue(conto != null && conto.last < y.last() - 12 * scala, "$largo porta $i: conto tagliato $conto")
                    } }
            } finally { s.close() }
        }
    }

    /** Una finestra piccola (1366×768 con Plasma al 150%): le sei porte stanno tutte nella finestra, nessuna sotto il bordo (#n8h6: se ne vedevano 3). */
    @Test fun laCasaStaTuttaNellaFinestraPiccola() {
        val d = 1.5f
        // tante altezze: il bordo di sotto spariva solo dove l'arrotondamento al pixel cadeva male (768 e 600 meno la barra del titolo)
        for ((largo, alto) in (560..740 step 9).map { 1366 to it } + (500..580 step 9).map { 900 to it }) {
            val s = scena(largo, alto, d) { MaterialTheme(VESTITO) { Box(Modifier.fillMaxSize().background(Tinte.fondo).padding(28.dp)) { Casa(emptyList()) {} } } }
            try { val m = Mano(s); m.passa(300); val f = m.foto()
                // i bordi delle porte: quante colonne e quante file, e l'ultima riga di bordo sta sopra il margine
                val ys = (0 until alto).filter { y -> (0 until largo).count { x -> f[x, y] == Tinte.riga } > 100 }
                assertTrue(ys.isNotEmpty() && ys.last() <= alto - (28 * d).toInt(), "$largo×$alto: l'ultima fila di porte finisce dentro la finestra: ${ys.lastOrNull()}")
                val bordi = ys.zipWithNext().count { (a, b) -> b - a > 20 } + 1
                assertTrue(bordi >= 2 && bordi % 2 == 0, "$largo×$alto: ogni fila ha il bordo sopra e quello sotto: $bordi tratti di bordo")
            } finally { s.close() }
        }
    }

    /** Un `delay` dentro la pagina riprende sul filo della prova, mai su quello dei timer (lo stallo del 24/12 nasceva lì). */
    @Test fun unDelayRiprendeSulFiloDellaProva() {
        val dove = AtomicReference<Thread>()
        val s = scena(200, 100) { LaunchedEffect(Unit) { delay(40); dove.set(Thread.currentThread()) } }
        try { val m = Mano(s); for (i in 1..100) { if (dove.get() != null) break; m.passa(40) } } finally { s.close() }
        assertEquals(Thread.currentThread(), dove.get(), "il delay ha ripreso altrove")
    }

    private companion object { const val X_FATTO = 367f }
}
