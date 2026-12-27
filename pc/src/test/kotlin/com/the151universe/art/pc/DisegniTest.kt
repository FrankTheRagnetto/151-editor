package com.the151universe.art.pc

import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** #r2zh, #up20: i disegni su carta stanno nella stanza di PhotoCraft, sul PC e nella tasca del telefono (fogli finti, mai quelli veri). */
class DisegniTest {
    private fun cartella(): File = Files.createTempDirectory(File(System.getenv("XDG_CACHE_HOME")).apply { mkdirs() }.toPath(), "disegni").toFile()

    private fun disegno(r: File, progetto: String, foto: String, pulito: Boolean): File {
        val d = File(r, "Art/Drawings/$progetto")
        val f = File(d, "Photos/$foto").apply { parentFile.mkdirs(); writeText("foto") }
        if (pulito) for (u in listOf("bw", "grey", "sticker")) File(d, "${f.nameWithoutExtension} - $u.png").writeText(u)
        return f
    }

    @Test fun unaSchedaPerFotoNellaPortaDrawings() {
        val r = cartella()
        val a = disegno(r, "Isola", "Isola.jpg", pulito = true)
        val b = disegno(r, "Mare", "Mare 1.jpg", pulito = false); disegno(r, "Mare", "Mare 2.png", pulito = false)
        File(r, "Art/Drawings/Mare/colorato.png").writeText("dell'utente")   // un PNG nella cartella del disegno non è una scheda
        val v = disegni(r)
        assertEquals(listOf("Isola", "Mare 1", "Mare 2"), v.map(::nomeDi).sorted())
        assertTrue(v.all { it.disegno && stanzaDi(it)?.nome == "PhotoCraft" }, "tutte nella stanza di PhotoCraft")
        assertEquals(File(a.parentFile.parentFile, "Isola - bw.png").path, sorgente(v.first { nomeDi(it) == "Isola" }), "si apre la copia pulita")
        assertEquals(b.absolutePath, sorgente(v.first { nomeDi(it) == "Mare 1" }), "senza copia ancora: la foto")
        assertEquals(PROGRAMMI, PORTE, "sei porte: la porta Drawings è andata via (#up20)")
        assertNull(programmaDi(a.path))
        assertTrue(eDisegno(a, r, null)); assertFalse(eDisegno(File(a.parentFile.parentFile, "Isola - bw.png"), r, null))
    }

    @Test fun laCopiaRifattaCambiaLId() {
        val r = cartella(); val f = disegno(r, "Isola", "Isola.jpg", pulito = false)
        val prima = disegni(r).single().id()
        File(f.parentFile.parentFile, "Isola - bw.png").apply { writeText("nuova"); setLastModified(f.lastModified() + 10_000) }
        assertTrue(prima != disegni(r).single().id(), "copia pulita arrivata = scheda nuova per il telefono")
    }

    @Test fun ilTelefonoRinominaECestinaIlDisegnoIntero() {
        val box = cartella(); File(box, ".trash").mkdirs()
        val r = File(box, "Projects"); val t = File(box, "tasca")
        disegno(r, "Isola", "Isola.jpg", pulito = true)
        disegno(r, "Mare", "Mare 1.jpg", pulito = true); disegno(r, "Mare", "Mare 2.jpg", pulito = true)
        val tasca = Tasca(r, t)
        tasca.segni.segnaCompletato(File(r, "Art/Drawings/Isola/Photos/Isola.jpg").path, true)
        val az = File(t, "azioni").apply { mkdirs() }
        File(az, "1.json").writeText("""{"tipo":"rinomina","rel":"Art/Drawings/Isola/Photos/Isola.jpg","nuovo":"Atollo"}""")
        File(az, "2.json").writeText("""{"tipo":"cestina","rel":"Art/Drawings/Mare/Photos/Mare 1.jpg"}""")
        val esiti = tasca.eseguiAzioni()
        assertTrue(esiti.all { it.endsWith("fatto") }, "$esiti")
        val atollo = File(r, "Art/Drawings/Atollo")
        assertEquals(setOf("Photos", "Atollo - bw.png", "Atollo - grey.png", "Atollo - sticker.png"), atollo.list()!!.toSet(), "foto, copie e cartella insieme")
        assertTrue(File(atollo, "Photos/Atollo.jpg").isFile); assertFalse(File(r, "Art/Drawings/Isola").exists())
        assertTrue(tasca.segni.completato(File(atollo, "Photos/Atollo.jpg").path), "il ✓ segue il nome nuovo")
        assertEquals(setOf("Photos", "Mare 2 - bw.png", "Mare 2 - grey.png", "Mare 2 - sticker.png"), File(r, "Art/Drawings/Mare").list()!!.toSet(), "via solo «Mare 1» e le sue copie")
        assertEquals(4, File(box, ".trash").listFiles()!!.size, "nel cestino della Box, ripristinabili")
        File(az, "3.json").writeText("""{"tipo":"cestina","rel":"Art/Drawings/Mare/Photos/Mare 2.jpg"}""")
        tasca.eseguiAzioni()
        assertFalse(File(r, "Art/Drawings/Mare").exists(), "l'ultimo disegno: la cartella intera, un posto solo da ripristinare")
    }

    @Test fun nellIndiceDelTelefono() {
        val box = cartella(); val r = File(box, "Projects"); val t = File(box, "tasca")
        disegno(r, "Isola", "Isola.jpg", pulito = true)
        val tasca = Tasca(r, t)
        var sorg = ""
        tasca.aggiorna(disegni(r), { v, out -> sorg = sorgente(v); out.writeText("png"); true })
        val o = JSONObject(File(t, "indice.json").readText()).getJSONArray("voci").getJSONObject(0)
        assertEquals("PhotoCraft", o.getString("programma")); assertEquals("Isola", o.getString("nome"))
        assertEquals("Art/Drawings/Isola", o.getString("cartella"), "la scheda dice dov'è il disegno, non Photos/")
        assertTrue(o.getString("copia").endsWith(".png")); assertTrue(sorg.endsWith("Isola - bw.png"), "al telefono va la copia pulita")
    }

    /** #up20: il materiale caricato va in Material/Uploads/<nome>, disegni in PhotoCraft, video in FilmCraft; il telefono lo elenca. */
    @Test fun ilMaterialeCaricatoVaInMaterialUploads() {
        val box = cartella(); File(box, ".trash").mkdirs()
        val r = File(box, "Projects").apply { mkdirs() }; val m = File(box, "Material").apply { mkdirs() }; val t = File(box, "tasca")
        fun carica(nome: String, app: String, vararg file: String, disegni: Boolean = false) = File(t, "caricati/$nome").apply {
            mkdirs(); file.forEach { File(this, it).writeText(it) }
            if (disegni) File(this, DISEGNI).writeText(""); File(this, MATERIALE).writeText(app); File(this, ".pronto").writeText("")
        }
        carica("Isola", "PhotoCraft", "Isola.jpg", disegni = true); carica("Gita", "FilmCraft", "a.mp4", "b.mp4")
        File(m, "Uploads/Gita").mkdirs(); File(m, "Uploads/Gita/c.mp4").writeText("già lì")   // un caricamento di prima con lo stesso nome
        File(m, "Uploads/Gita/$NUOVO").writeText("")
        File(t, "caricati/Vecchio").apply { mkdirs(); File(this, "v.mp4").writeText("v"); File(this, ".pronto").writeText("") }   // telefono vecchio: senza segno
        val tasca = Tasca(r, t, m)
        assertEquals(listOf("Material/Uploads/Gita 2", "Material/Uploads/Isola", "Video/Vecchio"), tasca.portaCaricati().sorted())
        assertTrue(File(m, "Uploads/Isola/Photos/Isola.jpg").isFile, "il disegno in Material/Uploads/Isola/Photos")
        assertTrue(File(m, "Uploads/Gita 2/a.mp4").isFile && File(m, "Uploads/Gita 2/$NUOVO").isFile, "i video in Material/Uploads/Gita 2, «To do»")
        assertEquals("già lì", File(m, "Uploads/Gita/c.mp4").readText(), "stesso nome: «Gita 2», niente sovrascritto")
        assertTrue(File(r, "Video/Vecchio/v.mp4").isFile, "un telefono vecchio carica come prima")
        assertFalse(File(m, "Uploads/Isola/Photos/$MATERIALE").exists(), "i segni non restano nel materiale")

        File(m, "Uploads/Isola/Isola - bw.png").writeText("bw")
        val d = disegni(r, m); val clip = daMontare(r, m).filter { it.percorso.contains("/Uploads/") }
        assertEquals(listOf("Isola"), d.map(::nomeDi)); assertEquals("PhotoCraft", stanzaDi(d.single())?.nome)
        assertEquals(setOf("Gita", "Gita 2"), clip.map(::nomeDi).toSet()); assertTrue(clip.all { stanzaDi(it)?.nome == "FilmCraft" })
        tasca.aggiorna(d + clip, { _, out -> out.writeText("x"); true })
        val voci = JSONObject(File(t, "indice.json").readText()).getJSONArray("voci").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        val gita = voci.first { it.getString("nome") == "Gita 2" }
        assertEquals("Material/Uploads/Gita 2", gita.getString("materiale")); assertEquals(2, gita.getInt("pezzi"), "due clip")
        assertEquals("Material/Uploads/Isola", voci.first { it.getString("nome") == "Isola" }.getString("materiale"))
        assertEquals("Material/Uploads", gita.getString("cartella"))

        // il telefono cestina il disegno: dai caricamenti si può (rel con «..» che finisce in Material/Uploads), fuori no
        val az = File(t, "azioni").apply { mkdirs() }
        File(az, "1.json").writeText("""{"tipo":"cestina","rel":"../Material/Uploads/Isola/Photos/Isola.jpg"}""")
        File(az, "2.json").writeText("""{"tipo":"cestina","rel":"../Material/Altro.txt"}""")
        File(m, "Altro.txt").writeText("dell'utente")
        val esiti = tasca.eseguiAzioni()
        assertTrue(esiti[0].endsWith("fatto"), "$esiti"); assertFalse(File(m, "Uploads/Isola").exists())
        assertTrue(esiti[1].contains("rifiutata") && File(m, "Altro.txt").isFile, "fuori dai caricamenti: mai")
    }

    /** Il lavoro dell'utente accanto al disegno non finisce mai nel cestino con lui: solo la foto e ciò che il PC ne ha fatto. */
    @Test fun nelCestinoSoloLaFotoSeAccantoCELavoroDiNico() {
        val box = cartella(); File(box, ".trash").mkdirs(); val r = File(box, "Projects")
        fun cestinati() = File(box, ".trash").listFiles()!!.flatMap { it.list()!!.toList() }.filter { it != "meta.json" }.toSet()
        val a = disegno(r, "Isola", "Isola.jpg", pulito = true); val d = File(r, "Art/Drawings/Isola")
        for (n in listOf("Isola - colori.png", "Isola.pcraft")) File(d, n).writeText("dell'utente")
        assertNull(cestinaDisegno(a, r))
        assertEquals(setOf("Isola - colori.png", "Isola.pcraft", "Photos"), d.list()!!.toSet()); assertFalse(a.exists())
        assertEquals(setOf("Isola.jpg", "Isola - bw.png", "Isola - grey.png", "Isola - sticker.png"), cestinati())
        val b = disegno(r, "Mare", "Mare.jpg", pulito = true); File(r, "Art/Drawings/Mare/.directory").writeText("")
        assertNull(cestinaDisegno(b, r)); assertFalse(File(r, "Art/Drawings/Mare").exists(), "solo il disegno dentro: la cartella intera"); assertTrue("Mare" in cestinati())
        val c = disegno(r, "Lago", "Lago.jpg", pulito = true); val vero = leggiCartella
        try { leggiCartella = { null }; assertTrue(runCatching { cestinaDisegno(c, r) }.isFailure) } finally { leggiCartella = vero }
        assertTrue(c.isFile, "non si legge cosa c'è accanto: non si tocca niente")
    }

    @Test fun ilNomeDiUnAltroDisegnoERifiutato() {
        val r = cartella(); val a = disegno(r, "Isola", "Isola.jpg", pulito = true); disegno(r, "Lago", "Lago.jpg", pulito = true)
        val e = runCatching { rinominaDisegno(a, "Lago") }.exceptionOrNull()
        assertTrue(e is Rifiutata && e.codice == ESITO_C_E_GIA, "c'è già un disegno «Lago»: $e")
        assertTrue(a.isFile && File(r, "Art/Drawings/Lago/Photos/Lago.jpg").isFile, "niente si è mosso")
    }

    @Test fun rinominareTuttoONiente() {
        val r = cartella(); val a = disegno(r, "Isola", "Isola.jpg", pulito = true); val d = File(r, "Art/Drawings/Isola"); val prima = d.list()!!.toSet()
        a.parentFile.setWritable(false)   // le copie si spostano, la foto no
        val esito = runCatching { rinominaDisegno(a, "Atollo") }; a.parentFile.setWritable(true)
        assertTrue(esito.isFailure); assertEquals(prima, d.list()!!.toSet(), "le copie tornano al loro nome")
        assertEquals("rifiutata: nome «${"x".repeat(250)}»", runCatching { rinominaDisegno(a, "x".repeat(250)) }.exceptionOrNull()?.message, "col « - sticker.png» sarebbe troppo lungo")
        assertEquals(a, rinominaDisegno(a, "Isola"), "lo stesso nome: niente da fare"); assertTrue(a.isFile)
        assertEquals(File(r, "Art/Drawings/Atollo/Photos/Atollo.jpg"), rinominaDisegno(a, "Atollo")); assertTrue(File(r, "Art/Drawings/Atollo/Photos/Atollo.jpg").isFile)
    }

    /** Una foto che il PC non sa aprire lo dice, come una rotta; accanto alla stessa in JPEG tace. */
    @Test fun unaFotoCheIlPcNonApreLoDice() {
        val r = cartella(); val a = disegno(r, "Isola", "Isola.HEIC", pulito = false); val chiamate = ArrayList<File>()
        val finto = { foto: List<File>, _: File -> chiamate += foto; "" }
        assertEquals(emptyList(), disegna(r, null, finto)); assertTrue(chiamate.isEmpty(), "niente programma per una .heic")
        val nota = nonConvertita(a); assertEquals("Isola - not converted.txt", nota.name); assertTrue("cannot read .heic" in nota.readText(), nota.readText())
        nota.setLastModified(1_000_000L); disegna(r, null, finto); assertEquals(1_000_000L, nota.lastModified(), "non si riscrive a ogni giro")
        nota.delete(); val jpg = File(a.parentFile, "Isola.jpg").apply { writeText("f"); setReadable(false) }
        disegna(r, null, finto); assertEquals(listOf(jpg), chiamate.toList()); assertFalse(nota.exists(), "la .jpg adesso non si legge: si riprova, la nota non nasce")
    }
}
