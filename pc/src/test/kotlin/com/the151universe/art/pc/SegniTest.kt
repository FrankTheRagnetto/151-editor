package com.the151universe.art.pc

import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** I ✓ e le cartelle nascoste non si perdono mai (.151-editor.json sulla Box, che a volte non risponde). */
class SegniTest {
    private fun cartella(): File = Files.createTempDirectory(File(System.getenv("XDG_CACHE_HOME")).apply { mkdirs() }.toPath(), "segni").toFile()
    private fun conSegni(): Pair<File, File> { val r = cartella(); Segni(r).apply { segnaCompletato("$r/a.blend", true); nascondi("Vecchi", true) }; return r to File(r, ".151-editor.json") }

    @Test fun fileCheNonSiLeggeNonSiRiscrive() {
        val (r, f) = conSegni(); val prima = f.readBytes(); val s = Segni(r)
        f.setReadable(false)   // la Box non risponde: il file c'è, la lettura fallisce
        val esiti = listOf(runCatching { s.segnaCompletato("$r/b.blend", true) }, runCatching { s.nascondi("Altri", true) }, runCatching { s.passa("$r/a.blend", "$r/c.blend") },
            runCatching { Segni(r).segnaCompletato("$r/b.blend", true) })
        f.setReadable(true)
        assertContentEquals(prima, f.readBytes(), "il file resta com'era, byte per byte")
        assertTrue(esiti.all { it.isFailure }, "chi chiama lo sa e lo può dire")
        assertEquals(setOf("a.blend"), s.completati); assertEquals(setOf("Vecchi"), s.nascoste, "in memoria gli ultimi valori buoni")
        s.segnaCompletato("$r/b.blend", true); assertEquals(setOf("a.blend", "b.blend"), Segni(r).completati, "quando risponde si scrive di nuovo")
    }

    @Test fun fileRottoNonSiRiscrive() {
        val (r, f) = conSegni(); val s = Segni(r)
        for (rotto in listOf("", "{\"completati\": [\"a.bl", "{\"completati\": 3}")) {
            f.writeText(rotto); assertTrue(runCatching { s.segnaCompletato("$r/b.blend", true) }.isFailure); assertEquals(rotto, f.readText())
        }
        assertEquals(setOf("a.blend"), s.completati)
    }

    @Test fun boxStaccataNonCreaUnaCartellaFinta() {
        val r = File(cartella(), "Box/Projects")
        assertTrue(runCatching { Segni(r).segnaCompletato("$r/a.blend", true) }.isFailure)
        assertFalse(r.parentFile.exists(), "niente file scritti sotto il punto di montaggio vuoto")
    }

    /** L'Editor e il timer leggono e riscrivono lo stesso file: nessun ✓ si perde (qui fra i fili; fra i processi: [ilLucchettoValeFraProcessi]). */
    @Test fun tantiInsiemeNonSiPerdono() {
        val r = cartella()
        (1..24).map { n -> thread { Segni(r).segnaCompletato("$r/$n.blend", true) } }.forEach { it.join(20_000) }
        assertEquals((1..24).map { "$it.blend" }.toSet(), Segni(r).completati)
    }

    @Test fun ilLucchettoValeFraProcessi() {
        val r = cartella(); val via = File(r, "via"); val chiuso = File(r, "chiuso")
        val altro = ProcessBuilder("python3", "-c", "import fcntl,os,sys,time\nf=open(sys.argv[1],'w'); fcntl.lockf(f,fcntl.LOCK_EX); open(sys.argv[2],'w').close()\nfor _ in range(200):\n  if os.path.exists(sys.argv[3]): break\n  time.sleep(.05)",
            File(cartellaCache(), "segni.lock").path, chiuso.path, via.path).inheritIO().start()
        try {
            for (i in 1..200) { if (chiuso.exists()) break; Thread.sleep(50) }
            assertTrue(chiuso.exists())
            val t = thread { Segni(r).segnaCompletato("$r/a.blend", true) }
            t.join(700); assertFalse(File(r, ".151-editor.json").exists(), "un altro processo sta scrivendo: si aspetta")
            via.writeText(""); t.join(10_000); assertEquals(setOf("a.blend"), Segni(r).completati)
        } finally { altro.destroy() }
    }

    /** Il ✓ chiesto dal telefono mentre la Box non risponde resta in coda per il giro dopo, non sparisce. */
    @Test fun laRichiestaDelTelefonoAspettaLaBox() {
        val (r, f) = conSegni(); File(r, "b.blend").writeText("b"); val t = cartella(); val tasca = Tasca(r, t)
        val az = File(t, "azioni/1.json").apply { parentFile.mkdirs(); writeText(JSONObject().put("tipo", "completato").put("rel", "b.blend").put("si", true).toString()) }
        f.setReadable(false); runCatching { tasca.eseguiAzioni() }; f.setReadable(true)
        assertTrue(az.exists(), "la richiesta resta"); assertEquals(setOf("a.blend"), Segni(r).completati)
        tasca.eseguiAzioni(); assertFalse(az.exists()); assertEquals(setOf("a.blend", "b.blend"), Segni(r).completati)
    }
}
