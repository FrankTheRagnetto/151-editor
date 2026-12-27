package com.the151universe.art.pc

import androidx.compose.ui.graphics.luminance
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ciò che lo schermo decide e dice, provato senza finestra: gesti sulla Box, giri, schede, frasi. */
class SchermoTest {
    private fun cartella(): File = Files.createTempDirectory(File(System.getenv("XDG_CACHE_HOME")).apply { mkdirs() }.toPath(), "schermo").toFile()
    private fun voce(f: File) = Voce(f.path, 1, 1)
    private fun aspetta(cosa: () -> Boolean) { for (i in 1..200) { if (cosa()) return; Thread.sleep(25) }; assertTrue(cosa(), "non è mai successo") }

    @Test fun unCestinoCheFallisceLasciaLaScheda() {
        val box = cartella(); val cestino = File(box, ".trash").apply { mkdirs() }; val r = File(box, "Projects")
        val f = File(r, "a.blend").apply { parentFile.mkdirs(); writeText("a") }; val tolte = ArrayList<File>()
        cestino.setWritable(false)
        val detto = cestinaVoce(voce(f), f, r) { tolte += it }
        cestino.setWritable(true)
        assertEquals("Could not open the Trash", detto); assertTrue(f.exists()); assertEquals(emptyList(), tolte.toList(), "la scheda resta")
        assertEquals("“a.blend” moved to the Trash", cestinaVoce(voce(f), f, r) { tolte += it }); assertEquals(listOf(f), tolte.toList()); assertFalse(f.exists())
    }

    @Test fun unGestoSullaBoxNonFermaLaFinestraEDiceSeFallisce() {
        val via = CountDownLatch(1); val detti = java.util.Collections.synchronizedList(ArrayList<String?>())
        val t = sullaBox({ detti += it }) { via.await(5, TimeUnit.SECONDS); null }
        assertTrue(detti.isEmpty(), "chi chiama non aspetta la Box"); via.countDown(); t.join(5_000)
        sullaBox({ detti += it }) { throw java.io.IOException("i/o timeout") }.join(5_000)
        assertEquals(listOf(null, BOX_MUTA), detti.toList())
    }

    @Test fun unGiroPerVoltaENessunaRichiestaPersa() {
        val giri = AtomicInteger(); val insieme = AtomicInteger(); val via = CountDownLatch(1)
        val g = UnoPerVolta { assertEquals(1, insieme.incrementAndGet()); giri.incrementAndGet(); via.await(5, TimeUnit.SECONDS); insieme.decrementAndGet() }
        g.chiedi(); aspetta { giri.get() == 1 }
        g.chiedi(); g.chiedi(); g.chiedi(accoda = false); via.countDown()
        aspetta { giri.get() == 2 }; Thread.sleep(200); assertEquals(2, giri.get(), "tre richieste durante il giro: uno solo in più")
        val lento = CountDownLatch(1); val soli = AtomicInteger()
        val o = UnoPerVolta { soli.incrementAndGet(); lento.await(5, TimeUnit.SECONDS) }
        o.chiedi(); aspetta { soli.get() == 1 }; o.chiedi(accoda = false); lento.countDown(); Thread.sleep(200); assertEquals(1, soli.get(), "l'orologio non accoda")
    }

    @Test fun unGiroCheLanciaNonBloccaIProssimi() {
        val giri = AtomicInteger(); val g = UnoPerVolta { giri.incrementAndGet(); throw IllegalStateException("finto, voluto dalla prova") }
        g.chiedi(); aspetta { giri.get() == 1 }; Thread.sleep(100); g.chiedi(); aspetta { giri.get() == 2 }
    }

    @Test fun ilCestinatoDuranteUnGiroNonTorna() {
        val r = cartella(); val a = File(r, "Art/a.blend").apply { parentFile.mkdirs(); writeText("a") }; File(r, "b.blend").writeText("b")
        val i = Indice(r); assertEquals(2, i.rileggi(emptySet())!!.size)
        val cache = File(cartellaCache(), "indice-" + hash(r.absolutePath) + ".json").apply { setLastModified(1_000_000_000_000L) }
        i.togli(File(r, "Art")); assertEquals(listOf("b.blend"), Indice(r).salvato()!!.map { File(it.percorso).name }, "riaprendo l'Editor non torna")
        assertEquals(1_000_000_000_000L, cache.lastModified(), "l'elenco non sembra riletto adesso")
        i.dimentica(i.tolti); val vero = leggiCartella
        try {   // il giro ha già letto Art quando la cartella va nel cestino
            leggiCartella = { d -> d.listFiles().also { if (d.name == "Art") i.togli(File(r, "Art")) } }
            assertEquals(listOf("b.blend"), i.rileggi(emptySet())!!.map { File(it.percorso).name })
        } finally { leggiCartella = vero }
        assertEquals(1, Indice(r).salvato()!!.size); assertEquals(emptyList(), i.senzaTolti(listOf(voce(a))), "neanche dalle cartelle di clip")
        i.dimentica(i.tolti); assertEquals(2, i.rileggi(emptySet())!!.size, "ripristinato dal cestino: al giro dopo torna")
    }

    @Test fun nascostaValeAncheSuiClip() {
        val r = cartella(); val s = Segni(r).apply { nascondi("Video", true) }
        val clip = Voce("$r/Video/Gita", 1, 0, cartella = true); val altra = Voce("$r/Film/Mare", 1, 0, cartella = true); val b = voce(File(r, "b.blend"))
        assertEquals(listOf(altra, b), visibili(listOf(clip, altra), listOf(b, altra), emptyList(), s), "nascosta = nascosta, e ognuna una volta")
    }

    @Test fun daDoveSiCestina() {
        val r = File("/box/Projects"); val n = cartelleNostre(r, File("/box/Material"))
        assertTrue(sotto(File("/box/Projects/a.blend"), n)); assertTrue(sotto(File("/box/Material/Uploads/Gita"), n), "un video caricato, come dal telefono")
        for (no in listOf("/box/Material/Uploads", "/box/Material/x.psd", "/box/ProjectsAltro/a.blend", "/pc/film.fcproj")) assertFalse(sotto(File(no), n), no)
        assertEquals(listOf(r), cartelleNostre(r, null))
    }

    @Test fun boxNonMontataNonEUnPrimoGiorno() {
        val porta = File(cartellaConfig(), "porta.json"); val prima = porta.takeIf { it.exists() }?.readBytes()
        try {
            porta.delete(); assertNull(Impostazioni.scelta(), "mai scelta: il primo giorno")
            val r = File(cartella(), "Projects"); Impostazioni.scegli(r)
            assertEquals(r, Impostazioni.scelta(), "scelta ma non raggiungibile: resta scelta"); assertNull(Impostazioni.cartella(), "per il timer: niente da fare")
            r.mkdirs(); assertEquals(r, Impostazioni.cartella())
        } finally { if (prima != null) porta.writeBytes(prima) else porta.delete() }
    }

    @Test fun leFrasi() {
        fun t(g: Int, h: Int) = java.util.GregorianCalendar(2026, 11, g, h, 5).timeInMillis
        assertEquals("Updated 18:05", aggiornato(t(24, 18), t(24, 20))); assertEquals("Updated 22 Dec, 18:05", aggiornato(t(22, 18), t(24, 9)))
        assertEquals(listOf("0 projects", "1 project", "2 projects"), (0..2).map(::quantiProgetti))
        assertEquals("Nothing here.", fraseNiente("")); assertEquals("No project matches “zzqq”.", fraseNiente(" zzqq "), "una ricerca senza risultati lo dice")
        assertEquals("No project matches “omino” in To do: 1 in Completed.", fraseNiente("omino", Filtro.DAFARE, 1), "c'è, ma sotto l'altro filtro: lo dice")
        assertEquals("No project matches “omino” in Completed: 2 in To do.", fraseNiente("omino", Filtro.COMPLETATI, 2))
        assertEquals("No project matches “omino”.", fraseNiente("omino", Filtro.DAFARE, 0))
        val rad = File("/nessuna-cartella"); val om = Voce("$rad/Art/Stem Poster.psd", 1, 1)
        assertTrue(trovata(om, Segni(rad), "stem poster ") && trovata(om, Segni(rad), " stem") && !trovata(om, Segni(rad), "zz"), "gli spazi attorno non contano")
        val a = PROGRAMMI.first { it.nome == "Aseprite" }
        assertEquals("No Aseprite projects in Projects yet.", fraseVuota(a, "Projects", letta = true, staccata = false, nascoste = 0))
        assertEquals("No Aseprite projects in the folders you see: 2 folders are hidden.", fraseVuota(a, "Projects", letta = true, staccata = false, nascoste = 2), "forse ci sono, ma nascosti")
        assertTrue(fraseVuota(a, "Projects", letta = false, staccata = false, nascoste = 0).startsWith("Checking the Box")); assertTrue("isn't connected" in fraseVuota(a, "Projects", letta = false, staccata = true, nascoste = 2))
    }

    @Test fun laCartellaAttornoDiceQuantiProgettiPorta() {
        val v = listOf("/b/P/Video/a.fcproj", "/b/P/Video/x/b.blend", "/b/P/Video/a.fcproj", "/b/P/Video2/c.blend", "/b/P/d.blend").map { voce(File(it)) }
        assertEquals(2, quantiIn(File("/b/P/Video"), v), "ognuno una volta, «Video2» non è dentro «Video»")
        assertEquals("The whole folder “Video”, with the 2 projects inside.", fraseCartella("Video", 2)); assertEquals("The whole folder “Video”, with the project inside.", fraseCartella("Video", 1))
    }

    @Test fun ilTestoSuiBottoniSiLegge() {
        fun luce(c: androidx.compose.ui.graphics.Color) = c.luminance() + 0.05
        val a = luce(VESTITO.primary); val b = luce(VESTITO.onPrimary); assertTrue(maxOf(a, b) / minOf(a, b) >= 4.0, "contrasto ${maxOf(a, b) / minOf(a, b)}")
    }

    @Test fun soloIPixelRestanoAScalini() = assertEquals(listOf("Aseprite"), PROGRAMMI.filter { filtroImmagine(it) == androidx.compose.ui.graphics.FilterQuality.None }.map { it.nome })

    @Test fun leImmaginiHannoUnTetto() {
        fun img() = androidx.compose.ui.graphics.ImageBitmap(10, 10)
        val i = Immagini(1000L); var letture = 0   // 400 byte l'una: ce ne stanno due
        fun di(k: String) = i.di(k) { letture++; img() }
        di("a"); di("b"); di("a"); di("c"); assertEquals(800L, i.byte); assertEquals(3, letture)
        di("a"); assertEquals(3, letture, "vista da poco: resta"); di("b"); assertEquals(4, letture, "la più vecchia era uscita: si rilegge")
        i.di("rotta") { letture++; null }; i.di("rotta") { letture++; null }; assertEquals(5, letture, "una che non si decodifica non si ritenta")
    }

    @Test fun lUltimaAnteprimaChiestaVaPerPrima() {
        val fatte = ArrayList<Int>(); val coda = UltimaPrima(); val r = (0..3).map { n -> Runnable { fatte += n } }
        r.forEach { coda.offer(it) }; coda.davanti(r[1]); coda.davanti(Runnable { fatte += 9 })   // chi non è in coda non ci entra
        while (true) { val r1 = coda.poll() ?: break; r1.run() }
        assertEquals(listOf(1, 3, 2, 0), fatte)
    }

    @Test fun ilDialogoDelSistemaScegliAnnullaORipiega() {
        val veri = dialoghiCartella; val c = cartella(); var riserva = 0; fun chiedi() = chiediCartella { riserva++; null }
        fun sh(s: String) = listOf("sh", "-c", s)
        try {
            dialoghiCartella = listOf(listOf("nessuno-si-chiama-cosi"), sh("echo '${c.path}'")); assertEquals(c, chiedi(), "chi non c'è si salta")
            dialoghiCartella = listOf(sh("exit 1"), sh("echo '${c.path}'")); assertNull(chiedi(), "annullato = niente, nessun secondo dialogo")
            assertEquals(0, riserva)
            dialoghiCartella = listOf(sh("exit 255"), listOf("nessuno-si-chiama-cosi")); chiedi(); assertEquals(1, riserva, "nessuno del sistema: quello di Java")
            // fuori dal disegno, uno per volta
            val aperti = AtomicInteger(); val via = File(c, "via"); dialoghiCartella = listOf(sh("while [ ! -e '${via.path}' ]; do sleep 0.02; done; echo '${c.path}'"))
            scegliCartella { aperti.incrementAndGet() }; scegliCartella { aperti.incrementAndGet() }; via.writeText(""); aspetta { aperti.get() == 1 }; Thread.sleep(200); assertEquals(1, aperti.get())
        } finally { dialoghiCartella = veri }
    }
}
