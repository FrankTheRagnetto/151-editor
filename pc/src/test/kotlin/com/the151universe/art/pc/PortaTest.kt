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

    /** la stanza di una voce si decide senza chiedere al disco (la Box sul disegno fermava la pagina fino a 5 s). */
    @Test fun stanzaSenzaDisco() {
        assertEquals("FilmCraft", stanzaDi(Voce("/non/esiste/Prova tasca", 0, 0, cartella = true))?.nome, "cartella di clip → Video, senza stat")
        assertNull(stanzaDi(Voce("/non/esiste/cartella", 0, 0)))
        val r = cartella(); val d = File(r, "Video/Dal telefono").apply { mkdirs() }; File(d, NUOVO).writeText("x")
        assertTrue(daMontare(r).single().cartella, "daMontare segna le sue voci come cartelle")
    }

    /** un gioco Godot è la CARTELLA con project.godot; dentro non si scende; nome da config/name; immagine dal progetto. */
    @Test fun giochiGodot() {
        assertEquals("Godot", programmaDi("/a/Gioco/project.godot")?.nome); assertNull(programmaDi("/a/altro.godot"))
        val r = cartella(); val pc = cartella()
        File(r, "Games/Salto/project.godot").apply { parentFile.mkdirs(); writeText("[application]\nconfig/name=\"Salto Salto\"\nconfig/icon=\"res://icon.svg\"\n") }
        File(r, "Games/Salto/icon.svg").writeText("<svg/>")
        File(r, "Games/Salto/.gitignore").writeText("x")
        File(r, "Games/Salto/arte/eroe.aseprite").apply { parentFile.mkdirs(); writeText("x") }   // risorsa del gioco, non progetto
        File(r, "Games/Razzo/Codice/project.godot").apply { parentFile.mkdirs(); writeText("config/name=\"Razzo!\"\n") }   // copia notturna
        File(pc, "razzo/project.godot").apply { parentFile.mkdirs(); writeText("config/name=\"Razzo!\"\n") }              // l'originale
        File(pc, "razzo/screenshot.png").writeText("png")
        File(pc, "a/b/c/d/profondo/project.godot").apply { parentFile.mkdirs(); writeText("config/name=\"Troppo giù\"\n") }
        val v = Indice(r).rileggi(emptySet(), altre = listOf(pc))!!
        assertEquals(listOf("Games/Salto/project.godot", "razzo/project.godot"),
            v.map { it.percorso.removePrefix(r.path + "/").removePrefix(pc.path + "/") }.sorted(), "un gioco una volta, l'originale del PC vince sulla copia")
        assertEquals(setOf("Salto Salto", "Razzo!"), v.map(::nomeDi).toSet())
        assertEquals(v.map { it.nome }.toSet(), Indice(r).salvato()!!.map { it.nome }.toSet(), "il nome resta nell'indice salvato")
        val bonk = v.first { it.nome == "Salto Salto" }
        assertEquals(File(r, "Games/Salto"), progettoDi(bonk), "il progetto è la cartella (cestino, Open folder)")
        assertEquals(File(r, "Games/Salto/icon.svg"), Anteprime.immagineGodot(File(bonk.percorso)), "senza schermata: l'icona del progetto")
        assertEquals(File(pc, "razzo/screenshot.png"), Anteprime.immagineGodot(File(pc, "razzo/project.godot")), "la schermata prima dell'icona")
        assertEquals("eroe", nomeDi(Voce("/x/eroe.aseprite", 0, 0)), "gli altri programmi: il nome del file come prima")
        assertEquals("PC: ~/Projects", dove(File(System.getProperty("user.home"), "Projects/razzo"), r), "la cartella dove sta il gioco, come le altre schede")
    }

    /** nelle «altre» cartelle anche i file dei programmi (i film di FilmCraft nel Video); le cartelle di codice restano fuori. */
    @Test fun fileNelleAltre() {
        val r = cartella(); val pc = cartella()
        File(pc, "Film/x.fcproj").apply { parentFile.mkdirs(); writeText("x") }
        File(pc, "repo/package.json").apply { parentFile.mkdirs(); writeText("{}") }
        File(pc, "repo/y.psd").writeText("x")   // risorsa di codice, non progetto
        val v = Indice(r).rileggi(emptySet(), altre = listOf(pc))!!
        assertEquals(listOf("Film/x.fcproj"), v.map { it.percorso.removePrefix(pc.path + "/") }, "il film fuori si trova, il psd del codice no")
        assertEquals("Video", stanzaDi(v.single())?.stanza)
    }

    /** il comando di DesignCraft ha una casa sola; pagina scelta solo per l'anteprima. */
    @Test fun designcraftUnaCasa() {
        val tutte = designcraftCli("/p/a b/q.indd", File("/c/out.pdf"))
        assertEquals(listOf("flatpak", "run", "--filesystem=/p/a b:ro", "--filesystem=/c", "--command=designcraft-cli",
            "ai.storyteller.designcraft", "run", "--in", "/p/a b/q.indd", "--export", "/c/out.pdf"), tutte)
        assertEquals(listOf("--page", "1", "--export", "/c/x.png"), designcraftCli("/p/q.indd", File("/c/x.png"), 1).takeLast(4))
    }
}
