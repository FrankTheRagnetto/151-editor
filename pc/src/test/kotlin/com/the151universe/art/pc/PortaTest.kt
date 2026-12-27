package com.the151universe.art.pc

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PortaTest {
    private fun cartella(): File = Files.createTempDirectory(File(System.getenv("XDG_CACHE_HOME")).apply { mkdirs() }.toPath(), "porta").toFile()

    @Test fun ogniFormatoAlSuoProgramma() {
        assertEquals("FilmCraft", programmaDi("a/b.fcproj")?.nome)
        assertEquals("PhotoCraft", programmaDi("x.PSD")?.nome)
        assertEquals("DesignCraft", programmaDi("q.idml")?.nome)
        assertEquals("DesignCraft", programmaDi("Quaderno 2027.indd")?.nome, "InDesign: lo apre DesignCraft")
        assertEquals("Aseprite", programmaDi("s.aseprite")?.nome)
        assertEquals("Blender", programmaDi("m.blend")?.nome)
        assertNull(programmaDi("m.blend1")); assertNull(programmaDi("foto.png"))
    }

    @Test fun indiceTrovaSaltaPuntiENascoste() {
        val r = cartella()
        File(r, "Art/Pixel").mkdirs(); File(r, "Art/Pixel/eroe.aseprite").writeText("x")
        File(r, "Video/uno.fcproj").apply { parentFile.mkdirs(); writeText("x") }
        File(r, ".git/dentro.blend").apply { parentFile.mkdirs(); writeText("x") }
        File(r, "Engine/Assets/roccia.blend").apply { parentFile.mkdirs(); writeText("x") }
        File(r, "Video/nota.txt").writeText("x")
        File(r, "Apps/Gioco/Codice/.gitignore").apply { parentFile.mkdirs(); writeText("x") }
        File(r, "Apps/Gioco/Codice/tests/prova.aseprite").apply { parentFile.mkdirs(); writeText("x") }
        val i = Indice(r)
        val trovati = i.rileggi(setOf("Engine/Assets"))!!.map { it.percorso.removePrefix(r.path + "/") }.sorted()
        assertEquals(listOf("Art/Pixel/eroe.aseprite", "Video/uno.fcproj"), trovati)
        assertEquals(trovati, Indice(r).salvato()!!.map { it.percorso.removePrefix(r.path + "/") }.sorted(), "l'indice salvato è quello letto")
        assertNull(i.rileggi(emptySet(), ferma = { true }), "un giro fermato non sovrascrive l'indice")
    }

    @Test fun completatiENascosteSullaCartellaAtomici() {
        val r = cartella(); val f = File(r, "Art/a.aseprite").apply { parentFile.mkdirs(); writeText("x") }
        Segni(r).segnaCompletato(f.path, true)
        Segni(r).nascondi("Engine/Assets", true)
        val s = Segni(r)
        assertTrue(s.completato(f.path)); assertTrue(s.nascosto(File(r, "Engine/Assets/x/y.blend").path)); assertFalse(s.nascosto(File(r, "Engine/Altro.blend").path))
        assertEquals(listOf(".151-editor.json", "Art"), r.list()!!.sorted(), "nessun temporaneo lasciato")
        s.segnaCompletato(f.path, false); assertFalse(Segni(r).completato(f.path))
    }

    @Test fun execDelDesktopColFile() {
        val flatpak = "/usr/bin/flatpak run --branch=stable --arch=x86_64 --command=filmcraft --file-forwarding ai.storyteller.filmcraft @@ %F @@"
        assertEquals(listOf("/usr/bin/flatpak", "run", "--branch=stable", "--arch=x86_64", "--command=filmcraft", "--file-forwarding",
            "ai.storyteller.filmcraft", "@@", "/Box/Video/il mio film.fcproj", "@@"), comando(flatpak, "/Box/Video/il mio film.fcproj"))
        assertEquals(listOf("aseprite"), comando("aseprite %F", null), "senza file: il programma vuoto")
        assertEquals(listOf("blender", "/a b.blend"), comando("blender %f", "/a b.blend"))
        assertEquals(listOf("sh", "-c", "echo 100%"), comando("sh -c \"echo 100%%\" %i", null))
    }

    @Test fun cestinoDellaBoxComeStorage() {
        val box = cartella(); File(box, ".trash").mkdirs()
        val r = File(box, "Projects").apply { mkdirs() }
        val f = File(r, "Art/rifiuto.aseprite").apply { parentFile.mkdirs(); writeText("dentro") }
        assertNull(cestina(f, r)); assertFalse(f.exists())
        val voce = File(box, ".trash").listFiles()!!.single()
        val meta = org.json.JSONObject(File(voce, "meta.json").readText())
        assertEquals("Projects/Art/rifiuto.aseprite", meta.getString("origRel")); assertEquals("file", meta.getString("type"))
        assertEquals("dentro", File(voce, "rifiuto.aseprite").readText(), "il file è nel cestino, intero")
        val d = File(r, "Engine/Assets").apply { mkdirs(); File(this, "a.blend").writeText("x") }
        assertNull(cestina(d, r)); assertFalse(d.exists())
        assertEquals(2, File(box, ".trash").listFiles()!!.size)
    }

    @Test fun cartellaCheNonRispondeTieneIProgettiDiPrima() {
        val r = cartella()
        File(r, "Art/a.aseprite").apply { parentFile.mkdirs(); writeText("x") }
        File(r, "Video/b.blend").apply { parentFile.mkdirs(); writeText("x") }
        val i = Indice(r); assertEquals(2, i.rileggi(emptySet())!!.size)
        File(r, "Art/c.aseprite").writeText("x")
        val vero = leggiCartella
        try {
            leggiCartella = { d -> if (d.name == "Art") null else d.listFiles() }   // la Box cade su Art
            val dopo = i.rileggi(emptySet())!!.map { it.percorso.removePrefix(r.path + "/") }.sorted()
            assertEquals(listOf("Art/a.aseprite", "Video/b.blend"), dopo, "Art non letta: i suoi progetti di prima restano")
            assertEquals(1, i.nonLette)
        } finally { leggiCartella = vero }
        assertEquals(3, i.rileggi(emptySet())!!.size); assertEquals(0, i.nonLette)
    }

    /** #fs18: la stanza di una voce si decide senza chiedere al disco (la Box sul disegno fermava la pagina fino a 5 s). */
    @Test fun stanzaSenzaDisco() {
        assertEquals("FilmCraft", stanzaDi(Voce("/non/esiste/Prova tasca", 0, 0, cartella = true))?.nome, "cartella di clip → Video, senza stat")
        assertNull(stanzaDi(Voce("/non/esiste/cartella", 0, 0)))
        val r = cartella(); val d = File(r, "Video/Dal telefono").apply { mkdirs() }; File(d, NUOVO).writeText("x")
        assertTrue(daMontare(r).single().cartella, "daMontare segna le sue voci come cartelle")
    }

    /** #gd18: un gioco Godot è la CARTELLA con project.godot; dentro non si scende; nome da config/name; immagine dal progetto. */
    @Test fun giochiGodot() {
        assertEquals("Godot", programmaDi("/a/Gioco/project.godot")?.nome); assertNull(programmaDi("/a/altro.godot"))
        val r = cartella(); val pc = cartella()
        File(r, "Games/Bonk/project.godot").apply { parentFile.mkdirs(); writeText("[application]\nconfig/name=\"Tidoidian Bonk\"\nconfig/icon=\"res://icon.svg\"\n") }
        File(r, "Games/Bonk/icon.svg").writeText("<svg/>")
        File(r, "Games/Bonk/.gitignore").writeText("x")
        File(r, "Games/Bonk/arte/eroe.aseprite").apply { parentFile.mkdirs(); writeText("x") }   // risorsa del gioco, non progetto
        File(r, "Games/Zoing/Codice/project.godot").apply { parentFile.mkdirs(); writeText("config/name=\"Zoing!\"\n") }   // copia notturna
        File(pc, "zoing/project.godot").apply { parentFile.mkdirs(); writeText("config/name=\"Zoing!\"\n") }              // l'originale
        File(pc, "zoing/screenshot.png").writeText("png")
        File(pc, "a/b/c/d/profondo/project.godot").apply { parentFile.mkdirs(); writeText("config/name=\"Troppo giù\"\n") }
        val v = Indice(r).rileggi(emptySet(), altre = listOf(pc))!!
        assertEquals(listOf("Games/Bonk/project.godot", "zoing/project.godot"),
            v.map { it.percorso.removePrefix(r.path + "/").removePrefix(pc.path + "/") }.sorted(), "un gioco una volta, l'originale del PC vince sulla copia")
        assertEquals(setOf("Tidoidian Bonk", "Zoing!"), v.map(::nomeDi).toSet())
        assertEquals(v.map { it.nome }.toSet(), Indice(r).salvato()!!.map { it.nome }.toSet(), "il nome resta nell'indice salvato")
        val bonk = v.first { it.nome == "Tidoidian Bonk" }
        assertEquals(File(r, "Games/Bonk"), progettoDi(bonk), "il progetto è la cartella (cestino, Open folder)")
        assertEquals(File(r, "Games/Bonk/icon.svg"), Anteprime.immagineGodot(File(bonk.percorso)), "senza schermata: l'icona del progetto")
        assertEquals(File(pc, "zoing/screenshot.png"), Anteprime.immagineGodot(File(pc, "zoing/project.godot")), "la schermata prima dell'icona")
        assertEquals("eroe", nomeDi(Voce("/x/eroe.aseprite", 0, 0)), "gli altri programmi: il nome del file come prima")
        assertEquals("PC: ~/Projects", dove(File(System.getProperty("user.home"), "Projects/zoing"), r), "la cartella dove sta il gioco, come le altre schede")
    }

    /** #gz18: la versione del gioco da project.godot, nell'indice e nella sua cache; una cache di prima (senza «v») si legge e il giro la completa. */
    @Test fun versioneDelGioco() {
        assertEquals("4.7", versioneDelProgetto("[application]\nconfig/name=\"X\"\nconfig/features=PackedStringArray(\"4.7\", \"GL Compatibility\")\n"))
        assertEquals("4.8", versioneDelProgetto("config/features=PackedStringArray(\"4.8\")\n"))
        assertEquals("4.10", versioneDelProgetto("config/features=PackedStringArray(\"C#\", \"4.10\", \"Forward Plus\")"))
        assertNull(versioneDelProgetto("config/name=\"4.7\"\n"), "features assente")
        assertNull(versioneDelProgetto("config/features=PackedStringArray(\"GL Compatibility\")"))
        assertEquals("4.8", versioneBreve("4.8.stable.official.6b1d9928d\n")); assertEquals("4.10", versioneBreve("4.10.1.stable"))
        assertNull(versioneBreve("")); assertNull(versioneBreve("Godot non parte"))
        val r = cartella()
        File(r, "Finto/project.godot").apply { parentFile.mkdirs(); writeText("config/name=\"Finto\"\nconfig/features=PackedStringArray(\"4.7\", \"GL Compatibility\")\n") }
        val i = Indice(r); assertEquals("4.7", i.rileggi(emptySet())!!.single().versione)
        assertEquals("4.7", Indice(r).salvato()!!.single().versione, "la versione resta nell'indice salvato")
        val cache = File(cartellaCache(), "indice-" + hash(r.absolutePath) + ".json")
        cache.writeText(cache.readText().replace(",\"v\":\"4.7\"", "").replace("\"v\":\"4.7\",", "")); assertFalse("\"v\"" in cache.readText())
        val vecchia = Indice(r).salvato()!!.single(); assertEquals("Finto", vecchia.nome); assertNull(vecchia.versione)
        Indice(r).rileggi(emptySet()); assertEquals("4.7", Indice(r).salvato()!!.single().versione, "il primo giro completa la cache vecchia")
    }

    /** #gz18: si chiede solo quando Godot riscriverebbe davvero project.godot; se una delle due versioni non si sa, si apre come sempre. */
    @Test fun godotRiscriverebbe() {
        assertTrue(riscriverebbe("4.7", "4.8")); assertTrue(riscriverebbe("4.6", "4.8"))
        assertFalse(riscriverebbe("4.8", "4.8")); assertFalse(riscriverebbe(null, "4.8")); assertFalse(riscriverebbe("4.7", null))
        val gioco = Voce("/x/G/project.godot", 1, 2, nome = "G", versione = "4.7"); val altro = Voce("/x/H/project.godot", 1, 2, nome = "H", versione = "4.7")
        val dopo = confermata(listOf(gioco, altro), gioco, "4.8")
        assertFalse(riscriverebbe(dopo[0].versione, "4.8"), "confermato una volta: non si richiede"); assertEquals("G", dopo[0].nome)
        assertTrue(riscriverebbe(dopo[1].versione, "4.8"), "gli altri giochi chiedono ancora")
    }

    /** #r9zr: nelle «altre» cartelle anche i file dei programmi (i film di FilmCraft nel Video); le cartelle di codice restano fuori. */
    @Test fun fileNelleAltre() {
        val r = cartella(); val pc = cartella()
        File(pc, "Film/x.fcproj").apply { parentFile.mkdirs(); writeText("x") }
        File(pc, "repo/package.json").apply { parentFile.mkdirs(); writeText("{}") }
        File(pc, "repo/y.psd").writeText("x")   // risorsa di codice, non progetto
        val v = Indice(r).rileggi(emptySet(), altre = listOf(pc))!!
        assertEquals(listOf("Film/x.fcproj"), v.map { it.percorso.removePrefix(pc.path + "/") }, "il film fuori si trova, il psd del codice no")
        assertEquals("Video", stanzaDi(v.single())?.stanza)
    }

    /** #7uzn: il comando di DesignCraft ha una casa sola; pagina scelta solo per l'anteprima. */
    @Test fun designcraftUnaCasa() {
        val tutte = designcraftCli("/p/a b/q.indd", File("/c/out.pdf"))
        assertEquals(listOf("flatpak", "run", "--filesystem=/p/a b:ro", "--filesystem=/c", "--command=designcraft-cli",
            "ai.storyteller.designcraft", "run", "--in", "/p/a b/q.indd", "--export", "/c/out.pdf"), tutte)
        assertEquals(listOf("--page", "0", "--export", "/c/x.png"), designcraftCli("/p/q.indd", File("/c/x.png"), soloPrima = true).takeLast(4), "la prima pagina è la 0")
        val v = Voce("/p/q.indd", 1, 2)
        assertTrue(Anteprime.chiave(v) != hash("/p/q.indd|1|2"), "ricetta nuova: le anteprime della seconda pagina e i .none di chi ne ha una sola si rifanno")
    }

    /** setsid -f esce bene anche se il programma non c'è: «Opening…» restava per sempre. Qui il lancio è quello vero, e non parte niente. */
    @Test fun unProgrammaCheNonCELoDice() {
        val p = PROGRAMMI.first { it.nome == "Blender" }
        val d = File(System.getenv("XDG_DATA_HOME"), "applications/${p.desktop}").apply { parentFile.mkdirs() }
        val c = Files.createTempFile("a", ".blend").toFile()
        try {
            for (exec in listOf("/non/esiste/blender %f", "blender-che-non-esiste-151 %f")) {
                d.writeText("[Desktop Entry]\nExec=$exec\n")
                assertEquals("Blender isn't installed on this PC", apri(p, c.path))
            }
            // il file non c'è (Box staccata): non si apre il programma su «File not found», lo si dice (#n8h6)
            d.writeText("[Desktop Entry]\nExec=sh %f\n"); val veri = lancia; val partiti = mutableListOf<List<String>>(); lancia = { partiti += it }
            try { assertEquals(BOX_NON_APRE, apri(p, "/x/non-c-e.blend")); assertTrue(partiti.isEmpty(), "niente parte")
                assertEquals(null, apri(p, c.path)); assertEquals(1, partiti.size) } finally { lancia = veri }
        } finally { d.delete(); c.delete() }
        assertEquals("Finto isn't installed on this PC", apri(Programma("X", "Finto", "non.esiste.desktop", emptyList()), null))
        assertTrue(eseguibile("sh") && eseguibile("/bin/sh")); assertFalse(eseguibile("/bin"  + "/non-esiste"))
    }

    /** #n8h6: «New project» di FilmCraft apriva il suo «Demo Project» con le clip finte: parte vuoto; con un progetto niente in più. */
    @Test fun filmcraftNuovoParteVuoto() {
        val d = File(System.getenv("XDG_DATA_HOME"), "applications/${FILMCRAFT.desktop}").apply { parentFile.mkdirs() }
        try {
            d.writeText("[Desktop Entry]\nExec=flatpak run --file-forwarding ai.storyteller.filmcraft @@ %F @@\n")
            assertEquals("--empty", comandoPer(FILMCRAFT, null)!!.last())
            assertEquals(listOf("@@", "/x/film.fcproj", "@@"), comandoPer(FILMCRAFT, "/x/film.fcproj")!!.takeLast(3))
        } finally { d.delete() }
        assertTrue(PROGRAMMI.filter { it != FILMCRAFT }.all { it.nuovo.isEmpty() }, "gli altri si aprono già vuoti")
    }

    /** Material muta un attimo non è «assente»: i caricamenti finirebbero in Projects e le richieste rifiutate. */
    @Test fun materialeMutoNonEAssente() {
        val box = cartella(); val r = File(box, "Projects").apply { mkdirs() }
        assertNull(Impostazioni.materiale(r), "non c'è")
        val m = File(box, "Material").apply { writeText("un file, non una cartella") }; assertNull(Impostazioni.materiale(r))
        m.delete(); m.mkdirs(); assertEquals(m, Impostazioni.materiale(r))
        box.setExecutable(false)
        val muta = try { Impostazioni.materiale(r) } finally { box.setExecutable(true) }
        assertEquals(m, muta)
    }

    /** Il .pcraft salvato accanto a un disegno caricato è un progetto come quelli in Projects. */
    @Test fun iProgettiAccantoAiCaricamenti() {
        val box = cartella(); val r = File(box, "Projects").apply { mkdirs() }; val u = File(box, "Material/Uploads/Isola")
        File(u, "Photos/Isola.jpg").apply { parentFile.mkdirs(); writeText("foto") }; val f = File(u, "Isola a colori.pcraft").apply { writeText("x") }
        File(box, "Material/fuori.psd").writeText("x")   // Material, ma non un caricamento
        val i = Indice(r); assertEquals(listOf(f.path), i.rileggi(emptySet())!!.map { it.percorso })
        val vero = leggiCartella
        try { leggiCartella = { d -> if (d.path == u.path) null else d.listFiles() }; assertEquals(listOf(f.path), i.rileggi(emptySet())!!.map { it.percorso }, "non letta: resta quello di prima") }
        finally { leggiCartella = vero }
        assertEquals("PhotoCraft", stanzaDi(i.salvato()!!.single())?.nome)
        assertTrue(sotto(f, cartelleNostre(r, File(box, "Material"))), "e si può cestinare")
    }
}
