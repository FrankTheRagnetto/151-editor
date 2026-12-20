package com.the151universe.art.pc

import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TascaTest {
    private fun cartella(): File = Files.createTempDirectory(File(System.getenv("XDG_CACHE_HOME")).apply { mkdirs() }.toPath(), "tasca").toFile()

    @Test fun leRichiesteDelTelefonoArrivanoInProjects() {
        val box = cartella(); File(box, ".trash").mkdirs()
        val r = File(box, "Projects"); val t = File(box, "sync/tasca")
        val a = File(r, "Art/vecchio.aseprite").apply { parentFile.mkdirs(); writeText("a") }
        val b = File(r, "Art/rifiuto.blend").apply { writeText("b") }
        File(r, "Art/fuori.txt").writeText("no")
        val tasca = Tasca(r, t); tasca.segni.segnaCompletato(a.path, true)
        val az = File(t, "azioni").apply { mkdirs() }
        File(az, "1.json").writeText(JSONObject().put("tipo", "rinomina").put("rel", "Art/vecchio.aseprite").put("nuovo", "Eroe").toString())
        File(az, "2.json").writeText(JSONObject().put("tipo", "cestina").put("rel", "Art/rifiuto.blend").toString())
        File(az, "3.json").writeText(JSONObject().put("tipo", "cestina").put("rel", "../sync/tasca/indice.json").toString())
        File(az, "4.json").writeText(JSONObject().put("tipo", "rinomina").put("rel", "Art/fuori.txt").put("nuovo", "../../x").toString())
        val esiti = tasca.eseguiAzioni()
        assertTrue(File(r, "Art/Eroe.aseprite").isFile, "rinominato, l'estensione resta"); assertFalse(a.exists())
        assertTrue(Segni(r).completato(File(r, "Art/Eroe.aseprite").path), "il «completato» segue il nome nuovo")
        assertFalse(b.exists(), "nel cestino della Box"); assertEquals(1, File(box, ".trash").listFiles()!!.size)
        assertTrue(esiti[2].contains("rifiutata") && esiti[3].contains("rifiutata"), "mai fuori da Projects: $esiti")
        assertTrue(File(r, "Art/fuori.txt").isFile); assertEquals(0, az.listFiles()!!.size, "ogni richiesta tolta dopo")
        File(r, "Games/G/project.godot").apply { parentFile.mkdirs(); writeText("config/name=\"G\"\n") }
        File(az, "5.json").writeText(JSONObject().put("tipo", "rinomina").put("rel", "Games/G/project.godot").put("nuovo", "x").toString())
        File(az, "6.json").writeText(JSONObject().put("tipo", "cestina").put("rel", "Games/G/project.godot").toString())
        assertTrue(tasca.eseguiAzioni().all { it.contains("solo da guardare") }); assertTrue(File(r, "Games/G/project.godot").isFile, "Godot dal telefono si guarda soltanto")
    }

    @Test fun iVideoCaricatiDiventanoUnToDoDiFilmCraft() {
        val box = cartella(); val r = File(box, "Projects").apply { mkdirs() }; val t = File(box, "tasca")
        val c = File(t, "caricati/Gita").apply { mkdirs() }
        File(c, "a.mp4").writeText("1"); File(c, "b.MOV").writeText("2")
        val tasca = Tasca(r, t)
        assertEquals(emptyList(), tasca.portaCaricati(), "senza .pronto si aspetta: il telefono sta ancora caricando")
        File(c, ".pronto").writeText("")
        assertEquals(listOf("Video/Gita"), tasca.portaCaricati())
        val d = File(r, "Video/Gita")
        assertEquals(listOf(d.path), daMontare(r).map { it.percorso })
        assertEquals(listOf("a.mp4", "b.MOV"), clipDi(d).map { File(it).name })
        File(d, "Gita.fcproj").writeText("x")
        assertEquals(emptyList(), daMontare(r), "salvato in FilmCraft: da lì in poi è il suo .fcproj")
    }

    @Test fun loScriptDeiColoriViaggiaConLApp() {   // senza, ogni .blend dava NullPointer e la tasca restava vecchia
        assertTrue(Tasca.scriptColori().readText().contains("export_scene.gltf"), "colori-3d.py dentro il pacchetto del PC")
    }

    @Test fun indiceECopieDellaTasca() {
        val box = cartella(); val r = File(box, "Projects"); val t = File(box, "tasca")
        val f = File(r, "Art/Blender/Cubo.blend").apply { parentFile.mkdirs(); writeText("x") }
        val tasca = Tasca(r, t)
        var conversioni = 0
        val finto: (Voce, File) -> Boolean = { _, out -> conversioni++; out.writeText("glb"); true }
        val v = Voce(f.path, f.lastModified(), f.length())
        tasca.aggiorna(listOf(v), finto); tasca.aggiorna(listOf(v), finto)
        assertEquals(1, conversioni, "un file che non cambia non si riconverte")
        val voce = JSONObject(File(t, "indice.json").readText()).getJSONArray("voci").getJSONObject(0)
        assertEquals("Art/Blender/Cubo.blend", voce.getString("rel")); assertEquals("Blender", voce.getString("programma"))
        assertEquals("${v.id()}${Tasca.RICETTA["glb"]}.glb", voce.getString("copia"))
        tasca.aggiorna(emptyList(), finto)
        assertEquals(0, File(t, "copie").listFiles()!!.size, "la copia di un progetto sparito si toglie")
    }

    @Test fun loScriptDelleAnteprime3dViaggiaConLApp() {   // anteprime dei .blend disegnate da Blender, 640×400
        val s = Anteprime.risorsa("anteprima-3d.py").readText()
        assertTrue(s.contains("render.render") && s.contains("LARGO, ALTO = 640, 400"), "anteprima-3d.py dentro il pacchetto del PC")
    }

    @Test fun anteprimaCambiataNomeNuovo() {   // «$id.png» restava per sempre e il telefono teneva la vecchia
        val box = cartella(); val r = File(box, "Projects"); val t = File(box, "tasca")
        val f = File(r, "Art/Foto/Prova.psd").apply { parentFile.mkdirs() }
        fun psd(c: String) = assertEquals(0, ProcessBuilder("magick", "-size", "40x30", "xc:$c", f.path).start().waitFor())
        val tasca = Tasca(r, t)
        val finto: (Voce, File) -> Boolean = { _, out -> out.writeText("png"); true }
        fun nome(): String {
            tasca.aggiorna(listOf(Voce(f.path, f.lastModified(), f.length())), finto)
            return JSONObject(File(t, "indice.json").readText()).getJSONArray("voci").getJSONObject(0).getString("anteprima")
        }
        psd("red"); val prima = nome()
        assertTrue(File(t, "anteprime/$prima").isFile)
        psd("blue"); f.setLastModified(f.lastModified() + 5000)
        val dopo = nome()
        assertNotEquals(prima, dopo, "file cambiato = anteprima col nome nuovo")
        assertEquals(listOf(dopo), File(t, "anteprime").list()!!.toList(), "la vecchia si toglie")
    }

    @Test fun piuClipInUnComando() {
        assertEquals(listOf("filmcraft", "@@", "/a.mp4", "/b.mp4", "@@"), comando("filmcraft @@ %F @@", listOf("/a.mp4", "/b.mp4")))
        assertEquals(listOf("blender", "/a.blend"), comando("blender %f", listOf("/a.blend", "/b.blend")))
    }
}
