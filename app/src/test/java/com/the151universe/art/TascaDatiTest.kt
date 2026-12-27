package com.the151universe.art

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TascaDatiTest {
    private val testo = """{"aggiornato":5,"voci":[
        {"id":"a","rel":"Art/A/eroe.aseprite","programma":"Aseprite","nome":"eroe","cartella":"Art/A","completato":false,"quando":2,"copia":"a.gif","anteprima":"a.png"},
        {"id":"b","rel":"Art/A/vecchio.aseprite","programma":"Aseprite","nome":"vecchio","cartella":"Art/A","completato":true,"quando":9,"copia":null,"anteprima":null},
        {"id":"c","rel":"Art/B/cubo.blend","programma":"Blender","nome":"cubo","cartella":"Art/B","completato":false,"quando":3,"copia":"c.glb","anteprima":null},
        {"id":"d","rel":"Scuola/Quaderno.indd","programma":"DesignCraft","nome":"Quaderno","cartella":"Scuola","completato":false,"quando":1,"copia":"d.pdf","anteprima":null}]}"""

    @Test fun indiceLibreriaEVisori() {
        val i = TascaDati.leggi(testo)
        assertEquals(5L, i.aggiornato)
        assertEquals(listOf("eroe"), TascaDati.libreria(i, "Aseprite", TascaDati.Filtro.DAFARE).map { it.nome })
        assertEquals(listOf("vecchio"), TascaDati.libreria(i, "Aseprite", TascaDati.Filtro.COMPLETATI).map { it.nome })
        assertEquals(listOf("vecchio", "eroe"), TascaDati.libreria(i, "Aseprite", TascaDati.Filtro.TUTTI).map { it.nome })
        assertNull("copia null nel JSON = nessuna copia", i.voci[1].copia)
        assertEquals("immagine", TascaDati.visore(i.voci[0])); assertNull(TascaDati.visore(i.voci[1]))
        assertEquals("3d", TascaDati.visore(i.voci[2])); assertEquals("pdf", TascaDati.visore(i.voci[3]))
    }

    /** #gd18: sei porte come sul PC, Godot l'ultima e solo da guardare. */
    @Test fun nomeDeiDisegni() {   // #r2zh: il selettore dà «15180.jpg», il disegno prende il nome del progetto
        assertEquals("Isola.jpg", TascaCarica.nomeDisegno("Isola", "15180.jpg", 0, 1))
        assertEquals("Isola 2.png", TascaCarica.nomeDisegno("Isola", "15181.PNG", 1, 3))
        assertEquals("Isola 1.jpg", TascaCarica.nomeDisegno("Isola", null, 0, 2))
    }

    @Test fun portaGodot() {
        assertEquals(listOf("FilmCraft", "PhotoCraft", "DesignCraft", "Aseprite", "Blender", "Godot"), TascaDati.PORTE.map { it.programma })
        assertTrue(TascaDati.soloGuarda("Godot")); assertFalse(TascaDati.soloGuarda("Blender"))
    }

    @Test fun richiesteENomi() {
        val r = JSONObject(TascaDati.json(TascaDati.Attesa("rinomina", "Art/A/eroe.aseprite", "  Eroe  ")))
        assertEquals("rinomina", r.getString("tipo")); assertEquals("Eroe", r.getString("nuovo"))
        assertFalse(JSONObject(TascaDati.json(TascaDati.Attesa("completato", "x", si = false))).getBoolean("si"))
        JSONObject(TascaDati.json(TascaDati.Attesa("cestina", "x"))).let { assertEquals("cestina", it.getString("tipo")); assertEquals("x", it.getString("rel")); assertEquals(2, it.length()) }
        assertTrue(TascaDati.nomeBuono("Gita al mare")); assertFalse(TascaDati.nomeBuono("../x")); assertFalse(TascaDati.nomeBuono(".nascosto")); assertFalse(TascaDati.nomeBuono("  "))
        assertTrue("in ordine di tempo", TascaDati.nomeAzione(999, "z") < TascaDati.nomeAzione(1000, "a"))
        assertEquals("a_b.mp4", TascaDati.nomeFile("a/b.mp4")); assertEquals("clip.mp4", TascaDati.nomeFile("..clip.mp4"))
    }

    /** #ap18: «Move to Trash» toglie la scheda subito, e non torna finché il PC non l'ha tolta davvero dall'indice. */
    @Test fun attesePrimaDelPc() {
        val i = TascaDati.leggi(testo)
        val via = TascaDati.Attesa("cestina", "Art/A/eroe.aseprite")
        val nome = TascaDati.Attesa("rinomina", "Art/B/cubo.blend", "Dado")
        val fatto = TascaDati.Attesa("completato", "Scuola/Quaderno.indd", si = true)
        val v = TascaDati.conAttese(i, listOf(via, nome, fatto))
        assertEquals(listOf("vecchio", "Dado", "Quaderno"), v.voci.map { it.nome })
        assertTrue(v.voci.last().completato)
        assertTrue("senza attese l'indice è lo stesso", TascaDati.conAttese(i, emptyList()) === i)
        // indice vecchio del PC (non ha ancora fatto niente): le attese restano
        assertFalse(TascaDati.fatta(via, i)); assertFalse(TascaDati.fatta(nome, i)); assertFalse(TascaDati.fatta(fatto, i))
        // indice nuovo: il file è sparito / il segno c'è → fatte
        val dopo = TascaDati.leggi(testo.replace("Art/A/eroe.aseprite", "Art/A/altro.aseprite").replace("Art/B/cubo.blend", "Art/B/Dado.blend")
            .replace("\"completato\":false,\"quando\":1", "\"completato\":true,\"quando\":1"))
        assertTrue(TascaDati.fatta(via, dopo)); assertTrue(TascaDati.fatta(nome, dopo)); assertTrue(TascaDati.fatta(fatto, dopo))
    }

    private fun chiesta(n: Int, tipo: String, rel: String, nuovo: String = "", si: Boolean = false, nome: String = "eroe") =
        TascaDati.Attesa(tipo, rel, nuovo, si, nome, TascaDati.nomeAzione(1_000_000L + n, "x$n"), scritta = true)
    private fun conEsiti(t: String, vararg e: String) = TascaDati.leggi(t.dropLast(1) + ""","esiti":[${e.joinToString()}]}""")
    private fun esito(a: TascaDati.Attesa, e: String, nuovoRel: String? = null) =
        JSONObject().put("file", a.file).put("esito", e).put("rel", a.rel).put("nuovoRel", nuovoRel).toString()
    private fun restano(i: TascaDati.Indice, vararg a: TascaDati.Attesa) = a.filterNot { TascaDati.finita(it, i, 2_000_000L) }

    /** #n8h6: Complete e subito To do; il PC ne ha fatta una sola quando l'indice arriva. Lo schermo dice l'ultima, sempre. */
    @Test fun valeLUltimaParola() {
        val si = chiesta(1, "completato", "Art/A/eroe.aseprite", si = true); val no = chiesta(2, "completato", "Art/A/eroe.aseprite", si = false)
        fun fatto(i: TascaDati.Indice, a: List<TascaDati.Attesa>) = TascaDati.conAttese(i, a).voci.first { it.id == "a" }.completato
        val prima = conEsiti(testo); var a = restano(prima, si, no)
        assertEquals("nessuna fatta: aspettano tutte e due", listOf(si, no), a); assertFalse(fatto(prima, a))
        val mezzo = conEsiti(testo.replaceFirst("\"completato\":false", "\"completato\":true"), esito(si, "fatto"))
        a = restano(mezzo, si, no); assertEquals(listOf(no), a); assertFalse("fatta solo la prima: resta «To do»", fatto(mezzo, a))
        a = restano(conEsiti(testo, esito(si, "fatto"), esito(no, "fatto")), si, no); assertEquals(emptyList<TascaDati.Attesa>(), a)
        // rinominata e poi cestinata: fatta solo la prima, la scheda col nome nuovo non riappare
        val nome = chiesta(3, "rinomina", "Art/A/eroe.aseprite", "Re"); val via = chiesta(4, "cestina", "Art/A/eroe.aseprite")
        val i = conEsiti(testo.replace("Art/A/eroe.aseprite", "Art/A/Re.aseprite"), esito(nome, "fatto", "Art/A/Re.aseprite"))
        a = restano(i, nome, via); assertEquals(listOf(via), a); assertFalse(TascaDati.conAttese(i, a).voci.any { it.id == "a" })
    }

    /** #n8h6: un rifiuto lo sapeva solo il registro del PC, e il telefono teneva il nome nuovo finché l'app viveva. */
    @Test fun unRifiutoSiDiceELaSchedaTorna() {
        val a = chiesta(1, "rinomina", "Art/A/eroe.aseprite", "vecchio"); val i = conEsiti(testo, esito(a, "c'è già"))
        assertEquals(emptyList<TascaDati.Attesa>(), restano(i, a)); assertEquals("eroe", TascaDati.conAttese(i, restano(i, a)).voci[0].nome)
        assertEquals("Couldn't rename “eroe”: there's already a project with that name.", TascaDati.rifiuto(a, i))
        assertNull(TascaDati.rifiuto(a, conEsiti(testo, esito(a, "fatto")))); assertNull("non ancora fatta", TascaDati.rifiuto(a, conEsiti(testo)))
        val frasi = listOf("nome non valido", "non c'è più", "solo da guardare", "altro", "uno di domani").map { TascaDati.rifiuto(a, conEsiti(testo, esito(a, it)))!! }
        assertTrue("$frasi", frasi.all { it.startsWith("Couldn't rename “eroe”: ") }); assertEquals(4, frasi.toSet().size)
        assertTrue(chiesta(2, "cestina", "x").let { TascaDati.rifiuto(it, conEsiti(testo, esito(it, "altro")))!! }.startsWith("Couldn't move “eroe” to the Trash: "))
        assertTrue(chiesta(2, "completato", "x", si = true).let { TascaDati.rifiuto(it, conEsiti(testo, esito(it, "altro")))!! }.startsWith("Couldn't mark “eroe” as completed: "))
    }

    /** #n8h6: senza esiti (PC vecchio) la regola di prima; dopo 7 giorni non si aspetta più; il disco ricorda solo le scritte. */
    @Test fun leAttesePassanoAncheDaChiuse() {
        val i = TascaDati.leggi(testo); assertNull(i.esiti)
        val fatta = chiesta(1, "completato", "Art/A/vecchio.aseprite", si = true); val no = chiesta(2, "cestina", "Art/A/eroe.aseprite")
        assertEquals(listOf(no), restano(i, fatta, no))
        assertTrue("7 giorni", TascaDati.finita(no, conEsiti(testo), 1_000_002L + 7 * 86_400_000L + 1)); assertFalse(TascaDati.finita(no, conEsiti(testo), 1_000_002L + 7 * 86_400_000L))
        val perse = TascaDati.Attesa("cestina", "y", file = "z")   // mai arrivata sulla Box: il PC non ne darà mai l'esito
        val nome = chiesta(3, "rinomina", "Art/B/cubo.blend", "Dado", nome = "cubo")
        val lette = TascaDati.leggiAttese(TascaDati.jsonAttese(listOf(fatta, no, perse, nome)))
        assertEquals(listOf(fatta, no, nome).map { listOf(it.tipo, it.rel, it.nuovo, it.si, it.nome, it.file, true) }, lette.map { listOf(it.tipo, it.rel, it.nuovo, it.si, it.nome, it.file, it.scritta) })
    }

    /** #n8h6: due caricamenti di fila con lo stesso nome: due cartelle, due schede, e ognuna esce quando arriva la SUA. */
    @Test fun dueCaricamentiConLoStessoNome() {
        val c = List(2) { TascaCarica.cartellaUnica("Isola?") }
        assertTrue("$c", c[0] != c[1] && c.all { it.startsWith("Isola_-") && TascaDati.nomeFile(it) == it })
        val uno = TascaDati.InArrivo("Isola", 1_000_000L, 1, null, cartella = c[0]); val due = TascaDati.InArrivo("Isola", 1_060_000L, 2, null, cartella = c[1])
        assertEquals(listOf(2, 1), TascaDati.caricamenti(TascaDati.conInArrivo(TascaDati.Indice(5, emptyList()), listOf(uno, due))).map { it.pezzi })
        // arrivata la prima; la sua copia pulita è più nuova dell'inizio della seconda
        val v = TascaDati.Voce("i", "../Material/Uploads/Isola/Photos/Isola.jpg", "PhotoCraft", "Isola", "", false, 1_090_000L, null, null, "Material/Uploads/Isola", 1)
        val i = TascaDati.Indice(9, listOf(v), listOf(TascaDati.Esito(c[0], "fatto")))
        assertTrue(TascaDati.arrivato(uno, i, 2_000_000L)); assertFalse("la seconda è ancora in viaggio", TascaDati.arrivato(due, i, 2_000_000L))
        assertTrue("PC senza esiti: la regola di prima", TascaDati.arrivato(uno, TascaDati.Indice(9, listOf(v)), 2_000_000L))
        assertTrue("caricato prima della 0.69", TascaDati.arrivato(TascaDati.InArrivo("Isola", 1_000_000L, 1, null), i, 2_000_000L))
        assertEquals(c, TascaDati.leggiInArrivo(TascaDati.jsonInArrivo(listOf(uno, due))).map { it.cartella })
    }

    @Test fun anteprimeNette() {
        // un cane di prova (37×24) in una scheda del S24 (478×309 px): ×12, pixel tutti uguali, mai sfocato
        assertEquals(444 to 288, TascaDati.misuraAnteprima(37, 24, 478, 309, "Aseprite"))
        // più grande della scheda: resta com'è, la scheda la rimpicciolisce
        assertEquals(700 to 700, TascaDati.misuraAnteprima(700, 700, 478, 309, "Aseprite"))
        // non pixel art: mai toccata (niente ingrandimento sfocato)
        assertEquals(128 to 128, TascaDati.misuraAnteprima(128, 128, 478, 309, "Blender"))
        // #n8h6: uno striscione da 4082×11962 px chiudeva l'app; si legge ridotto, il resto intero
        assertEquals(8, TascaDati.unoOgni(4082, 11962)); assertEquals(1, TascaDati.unoOgni(2048, 1280)); assertEquals(2, TascaDati.unoOgni(2049, 10)); assertEquals(1, TascaDati.unoOgni(-1, -1))
    }

    private fun voce(rel: String, programma: String = "PhotoCraft", nome: String = "a", materiale: String? = null) =
        TascaDati.Voce("i$rel", rel, programma, nome, "", false, 1, null, null, materiale)

    /** #n8h6: un gioco si cerca col nome che ha sulla scheda, un progetto appena rinominato col nome nuovo. */
    @Test fun laRicercaGuardaAncheIlNome() {
        val i = TascaDati.Indice(1, listOf(voce("../../Projects/logistics-arcade/project.godot", "Godot", "Logistics Arcade"), voce("Art/B/cubo.blend", "Blender", "cubo")))
        assertEquals("No project matches “omino” in To do: 1 in Completed.", TascaDati.niente(" omino ", TascaDati.Filtro.DAFARE, 1))
        assertEquals("No project matches “omino”.", TascaDati.niente("omino", TascaDati.Filtro.DAFARE, 0)); assertEquals("Nothing here.", TascaDati.niente(" "))
        fun trova(ind: TascaDati.Indice, p: String, q: String) = TascaDati.libreria(ind, p, TascaDati.Filtro.TUTTI, q).map { it.nome }
        assertEquals(listOf("Logistics Arcade"), trova(i, "Godot", "Logistics Arcade"))
        assertEquals("dal percorso come prima", listOf("Logistics Arcade"), trova(i, "Godot", " logistics-a "))
        val dopo = TascaDati.conAttese(i, listOf(TascaDati.Attesa("rinomina", "Art/B/cubo.blend", "Dado")))
        assertEquals(listOf("Dado"), trova(dopo, "Blender", "dado")); assertEquals(emptyList<String>(), trova(dopo, "Blender", "sfera"))
    }

    /** #n8h6: «?» e «*» fermavano il caricamento (jolly di jsch); un nome lunghissimo perdeva l'estensione e il PC lo ignorava. */
    @Test fun nomiSicuriPerLaBox() {
        assertEquals("Where_.jpg", TascaDati.nomeFile("Where?.jpg")); assertEquals("a_b_", TascaDati.nomeFile("a*b?"))
        val lungo = TascaDati.nomeFile("x".repeat(300) + ".mp4")
        assertTrue(lungo, lungo.endsWith("x.mp4")); assertEquals(120, lungo.length)
        val emoji = TascaDati.nomeFile("\uD83D\uDC19".repeat(80) + ".jpg")
        assertTrue(emoji.endsWith(".jpg")); assertTrue("≤200 byte", emoji.toByteArray().size <= 200)
        assertEquals("nessuna emoji a metà", emoji, String(emoji.toByteArray()))
        assertEquals("clip", TascaDati.nomeFile("..")); assertEquals("Gita al mare", TascaDati.nomeFile(" Gita al mare "))
    }

    /** #n8h6: le HEIC il PC non le apre; jpg, png e webp restano byte per byte. */
    @Test fun soloIFormatiCheIlPcNonApreSiConvertono() {
        for (m in listOf("image/heic", "image/heif", "image/avif", "image/gif")) assertTrue(m, TascaDati.daConvertire(m, "15180.jpg"))
        for (m in listOf("image/jpeg", "image/png", "image/webp", "IMAGE/JPEG")) assertFalse(m, TascaDati.daConvertire(m, "x.heic"))
        assertTrue(TascaDati.daConvertire(null, "IMG_1.HEIC")); assertFalse(TascaDati.daConvertire(null, "a.PNG")); assertFalse(TascaDati.daConvertire(null, null))
    }

    /** #n8h6: niente selezione dove il PC rifiuterebbe la richiesta (Tasca.esegui: solo Projects e Material/Uploads). */
    @Test fun fuoriDaProjectsSiGuardaSoltanto() {
        assertFalse(TascaDati.soloGuarda(voce("Art/a.psd"))); assertFalse(TascaDati.soloGuarda(voce("../Material/Uploads/Isola/Photos/a.jpg", materiale = "Material/Uploads/Isola")))
        assertFalse("un .pcraft salvato accanto a un caricamento", TascaDati.soloGuarda(voce("../Material/Uploads/Isola/a.pcraft")))
        assertTrue(TascaDati.soloGuarda(voce("../../Altro/a.psd"))); assertTrue(TascaDati.soloGuarda(voce("/mnt/a.psd"))); assertTrue(TascaDati.soloGuarda(voce("")))
        assertTrue(TascaDati.soloGuarda(voce("Games/x/project.godot", "Godot")))
    }

    @Test fun frasiVere() {
        assertEquals("prima e dopo l'arrivo la stessa frase", TascaDati.perche(voce("", "FilmCraft")), TascaDati.perche(voce("Video/a.fcproj", "FilmCraft")))
        assertFalse(TascaDati.perche(voce("", "FilmCraft")).contains("opens here")); assertTrue(TascaDati.perche(voce("")).contains("On its way"))
        assertFalse("nessuna promessa su copie che non arriveranno", TascaDati.perche(voce("Art/a.psd")).contains("yet"))
        assertEquals("1 project", TascaDati.quanti(1)); assertEquals("0 projects", TascaDati.quanti(0)); assertEquals("2 projects", TascaDati.quanti(2))
        fun t(g: Int, h: Int) = java.util.GregorianCalendar(2026, 11, g, h, 5).timeInMillis
        assertEquals("Updated by the PC at 18:05", TascaDati.aggiornato(t(24, 18), t(24, 20)))
        assertEquals("Updated by the PC on 22 Dec, 18:05", TascaDati.aggiornato(t(22, 18), t(24, 20)))
    }

    /** #up20: un caricamento appena fatto è subito fra i caricamenti, ed esce quando il PC lo ha in indice (anche «Nome 2»). */
    @Test fun caricamentiInArrivo() {
        val a = TascaDati.InArrivo("Isola", 1_000_000L, 1, "arrivo-1.png", "PhotoCraft")
        val vuoto = TascaDati.Indice(5, emptyList())
        val c = TascaDati.caricamenti(TascaDati.conInArrivo(vuoto, listOf(a))).single()
        assertEquals("Isola", c.nome); assertTrue(c.inArrivo); assertEquals("arrivo-1.png", c.anteprima); assertEquals("PhotoCraft · 1 drawing", TascaDati.riga(c))
        fun voce(materiale: String, quando: Long, programma: String = "PhotoCraft", pezzi: Int = 1, nome: String = "a") =
            TascaDati.Voce("x$materiale$nome", "../$materiale/Photos/$nome.jpg", programma, nome, materiale, false, quando, null, null, materiale, pezzi)
        fun indice(vararg v: TascaDati.Voce) = TascaDati.Indice(9, v.toList())
        assertFalse(TascaDati.arrivato(a, vuoto, 2_000_000L))
        assertTrue(TascaDati.arrivato(a, indice(voce("Material/Uploads/Isola", 1_010_000L)), 2_000_000L))
        assertTrue("nome già preso: il PC la chiama «Isola 2»", TascaDati.arrivato(a, indice(voce("Material/Uploads/Isola 2", 1_010_000L)), 2_000_000L))
        assertFalse("un vecchio caricamento con lo stesso nome non conta", TascaDati.arrivato(a, indice(voce("Material/Uploads/Isola", 1_000L)), 2_000_000L))
        assertFalse(TascaDati.arrivato(a, indice(voce("Material/Uploads/Isolotto", 1_010_000L)), 2_000_000L))
        assertTrue("PC spento per una settimana: non resta per sempre", TascaDati.arrivato(a, vuoto, 1_000_000L + 8 * 86_400_000L))
        // una cartella, una scheda: due disegni dello stesso caricamento insieme; i video col numero delle clip
        val tutti = TascaDati.caricamenti(indice(voce("Material/Uploads/Mare", 5L, nome = "m1"), voce("Material/Uploads/Mare", 7L, nome = "m2"),
            voce("Material/Uploads/Gita", 9L, "FilmCraft", 3)))
        assertEquals("il più nuovo in alto", listOf("Gita", "Mare"), tutti.map { it.nome })
        assertEquals(listOf("FilmCraft · 3 videos", "PhotoCraft · 2 drawings"), tutti.map(TascaDati::riga))
        val dopo = TascaDati.leggiInArrivo(TascaDati.jsonInArrivo(listOf(a, TascaDati.InArrivo("Gita", 3L, 2, null, "FilmCraft")))).map { listOf(it.nome, it.inizio, it.quante, it.anteprima, it.programma) }
        assertEquals(listOf(listOf("Isola", 1_000_000L, 1, "arrivo-1.png", "PhotoCraft"), listOf("Gita", 3L, 2, null, "FilmCraft")), dopo)
        assertEquals("quelli della 0.66: disegni", "PhotoCraft", TascaDati.leggiInArrivo("""[{"nome":"V","inizio":1,"quante":1,"anteprima":null}]""").single().programma)
    }

    @Test fun unGiocoSiApreSoloCoiSuoiFile() {   // #gd4p
        assertEquals("gioco", TascaDati.visore(TascaDati.leggi("""{"aggiornato":1,"voci":[{"id":"g","rel":"Games/g/project.godot","programma":"Godot","nome":"G","cartella":"Games/g","completato":false,"quando":1,"copia":"g-1.zip","anteprima":null}]}""").voci[0]))
        assertTrue(TascaDati.nomeDiGioco("index.wasm")); assertTrue(TascaDati.nomeDiGioco("index.audio.worklet.js"))
        assertFalse(TascaDati.nomeDiGioco("../index.js")); assertFalse(TascaDati.nomeDiGioco("a/b.js")); assertFalse(TascaDati.nomeDiGioco(".nascosto")); assertFalse(TascaDati.nomeDiGioco(""))
        assertEquals("application/wasm", TascaDati.tipoDiGioco("index.wasm")); assertEquals("application/octet-stream", TascaDati.tipoDiGioco("index.pck"))
        assertEquals(1280 to 720, TascaDati.misuraGioco("""{"largo":1280,"alto":720}""")); assertEquals(16 to 9, TascaDati.misuraGioco(null)); assertEquals(16 to 9, TascaDati.misuraGioco("{rotto"))
        val casa = java.nio.file.Files.createTempDirectory("gioco").toFile()
        fun zip(nome: String, vararg voci: String) = java.io.File(casa, nome).also { f -> java.util.zip.ZipOutputStream(f.outputStream()).use { z ->
            for (v in voci) { z.putNextEntry(java.util.zip.ZipEntry(v)); z.write(v.toByteArray()); z.closeEntry() } } }
        val dir = java.io.File(casa, "g-uno")
        assertTrue(TascaDati.apriZip(zip("buono.zip", "index.html", "index.wasm", "../fuori.txt", "sotto/x.js"), dir))
        assertEquals(listOf("index.html", "index.wasm"), dir.list()!!.sorted()); assertFalse("uno zip non scrive fuori dalla sua cartella", java.io.File(casa, "fuori.txt").exists())
        assertFalse("senza index.html non è un gioco", TascaDati.apriZip(zip("vuoto.zip", "index.js"), java.io.File(casa, "g-due"))); assertFalse(java.io.File(casa, "g-due").exists())
        assertFalse("zip rotto", TascaDati.apriZip(java.io.File(casa, "rotto.zip").apply { writeText("no") }, java.io.File(casa, "g-tre")))
        casa.deleteRecursively()
    }
}
