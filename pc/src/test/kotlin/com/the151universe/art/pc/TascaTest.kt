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
        assertTrue(tasca.eseguiAzioni().all { it.contains("solo da guardare") }); assertTrue(File(r, "Games/G/project.godot").isFile, "#gd18: Godot dal telefono si guarda soltanto")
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

    @Test fun iDisegniCaricatiDiventanoCopieBnGrigioSticker() {   // #r2zh
        val box = cartella(); val r = File(box, "Projects").apply { mkdirs() }; val t = File(box, "tasca")
        val c = File(t, "caricati/Isola").apply { mkdirs() }
        File(c, "foto.jpg").writeText("1"); File(c, "rotta.jpg").writeText("2")
        File(c, DISEGNI).writeText(""); File(c, ".pronto").writeText("")
        val tasca = Tasca(r, t)
        assertEquals(listOf("Art/Drawings/Isola"), tasca.portaCaricati(), "le foto dei disegni non vanno in Video")
        val d = File(r, "Art/Drawings/Isola")
        assertTrue(File(d, "Photos/foto.jpg").isFile && !File(d, "Photos/$DISEGNI").exists() && !File(d, NUOVO).exists())
        assertEquals(emptyList(), daMontare(r), "un disegno non è un To do di FilmCraft")
        File(d, "colorato.png").writeText("dell'utente")   // fuori da Photos: mai convertito
        var giri = 0
        val finto = { foto: List<File>, dove: File -> giri++
            foto.filter { it.name == "foto.jpg" }.forEach { f -> listOf("bw", "grey", "sticker").forEach { File(dove, "${f.nameWithoutExtension} - $it.png").writeText("x") } }
            "disegno: rotta.jpg could not be read: no" }
        assertEquals(listOf("Art/Drawings/Isola/foto"), disegna(r, null, finto))
        assertTrue(File(d, "rotta - not converted.txt").readText().contains("could not be read"), "una foto rotta lo dice all'utente")
        assertEquals(emptyList(), disegna(r, null, finto), "rotta e fatta non si rifanno ogni 5 minuti"); assertEquals(1, giri)
        assertEquals("dell'utente", File(d, "colorato.png").readText())
        assertTrue(Anteprime.risorsa("disegno.py").readText().contains("def converti"), "disegno.py dentro il pacchetto del PC")
    }

    @Test fun unGiocoHaLaSuaCopiaPerIlTelefono() {   // #gd4p: il gioco esportato per il web; cambia una scena = copia nuova
        val d = cartella(); File(d, "project.godot").writeText("x"); File(d, "scena.tscn").writeText("a"); File(d, ".godot").mkdirs()
        assertEquals("zip", Tasca.estensioneCopia(Voce(File(d, "project.godot").path, 1, 1)))
        val s = Tasca.stampoGioco(d)
        File(d, ".godot/cache").writeText("1"); assertEquals(s, Tasca.stampoGioco(d), "la cache di Godot non è il gioco")
        File(d, "scena2.tscn").writeText("b"); assertNotEquals(s, Tasca.stampoGioco(d), "una scena nuova = copia nuova")
        val script = Anteprime.risorsa("esporta-gioco.py").readText()
        assertTrue(script.contains("variant/thread_support=false"), "esporta-gioco.py dentro il pacchetto del PC, senza thread (il telefono non li ha)")
        assertTrue(Tasca.FUORI_DAL_GIOCO.all { "\"$it\"" in script }, "le stesse cartelle fuori dal gioco nello script e nello stampo")
    }

    @Test fun loScriptDeiColoriViaggiaConLApp() {   // #tv18: senza, ogni .blend dava NullPointer e la tasca restava vecchia
        assertTrue(Tasca.scriptColori().readText().contains("export_scene.gltf"), "colori-3d.py dentro il pacchetto del PC")
        assertTrue(File(Tasca.scriptColori().parentFile, "apri-3d.py").readText().contains("def apri("), "apri-3d.py accanto: colori-3d.py lo esegue da lì (#n8h6)")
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

    /** 20/12: 560 .psd arrivati insieme = un giro di ore, e il disegno caricato dal telefono non entrava mai nell'indice.
     *  Ora l'indice esce subito con tutte le voci, e le copie oltre il tempo del giro restano per il giro dopo. */
    @Test fun leCopieNonFermanoLIndice() {
        val box = cartella(); val r = File(box, "Projects"); val t = File(box, "tasca")
        val voci = (1..5).map { i -> File(r, "Art/B/c$i.blend").apply { parentFile.mkdirs(); writeText("$i") } }.map { Voce(it.path, it.lastModified(), it.length()) }
        val tasca = Tasca(r, t)
        var fatte = 0
        val finto: (Voce, File) -> Boolean = { _, out -> fatte++; out.writeText("glb"); true }
        assertEquals(10, tasca.aggiorna(voci, finto, fino = 0L), "tempo finito: nessuna copia né anteprima, tutte rimandate (5 + 5)")
        assertEquals(0, fatte)
        val indice = JSONObject(File(t, "indice.json").readText()).getJSONArray("voci")
        assertEquals(5, indice.length(), "l'indice ha già tutte le voci"); assertTrue((0 until 5).all { indice.getJSONObject(it).isNull("copia") })
        assertEquals(0, tasca.aggiorna(voci, finto), "col tempo: tutte fatte, nessuna rimandata"); assertEquals(5, fatte)
        assertEquals(0, tasca.aggiorna(voci, finto, fino = 0L), "fatte una volta: il giro dopo non ne ha da fare"); assertEquals(5, fatte)
    }

    @Test fun unaCopiaFallitaNonSiRiprovaOgniGiro() {   // #oom20: un .psb da 4,4 GB ucciso da earlyoom si rilanciava ogni 5 minuti
        val box = cartella(); val r = File(box, "Projects"); val t = File(box, "tasca")
        val f = File(r, "Art/B/grande.blend").apply { parentFile.mkdirs(); writeText("1") }
        val tasca = Tasca(r, t)
        var tentativi = 0
        val muore: (Voce, File) -> Boolean = { _, _ -> tentativi++; false }
        tasca.aggiorna(listOf(Voce(f.path, f.lastModified(), f.length())), muore)
        tasca.aggiorna(listOf(Voce(f.path, f.lastModified(), f.length())), muore)
        assertEquals(1, tentativi, "fallita una volta: il giro dopo non la riprova")
        f.writeText("22"); f.setLastModified(f.lastModified() + 5000)
        tasca.aggiorna(listOf(Voce(f.path, f.lastModified(), f.length())), muore)
        assertEquals(2, tentativi, "file cambiato: si riprova")
    }

    @Test fun magickHaLaRamATetto() {   // #oom20 #dr66: il tetto viaggia nel comando vero di anteprime e copie
        val c = Pesante.comando(listOf("magick", "a.psd[0]", "-thumbnail", "480x320", "b.png"))
        assertTrue(c.containsAll(MAGICK_LIMITI) && !MAGICK_TMP.startsWith("/tmp"), "magick coi suoi limiti, cache su disco vero")
        assertTrue(c.containsAll(listOf("nice", "-n", "19")) && c.indexOf("nice") < c.indexOf("magick"), "a bassa priorità")
        if (Pesante.tettoDuro) assertTrue(c.take(2) == listOf("systemd-run", "--user") && "MemoryMax=${Pesante.TETTO_MAGICK}" in c && "MemorySwapMax=0" in c, "tetto duro del kernel")
    }

    @Test fun unProgrammaUccisoLasciaIlTestimone() {   // #dr66: earlyoom uccide magick (o l'Editor muore a metà) → non si riprova in giro
        val d = cartella(); val part = File(d, "x.part.png"); val out = File(d, "x.png"); val t = File(d, "x.none")
        assertFalse(Pesante.esegui(listOf("sh", "-c", "kill -9 \$\$", part.path), part, out, 20, java.util.concurrent.TimeUnit.SECONDS, t))
        assertTrue(t.isFile, "ucciso: il testimone resta"); assertFalse(out.exists() || part.exists())
        assertTrue(Pesante.esegui(listOf("sh", "-c", "echo x > \"\$0\"", part.path), part, out, 20, java.util.concurrent.TimeUnit.SECONDS, t))
        assertTrue(out.isFile && !t.exists(), "riuscito: il nome buono, il testimone tolto")
    }

    @Test fun laGuardiaDellaRamFermaAncheIFigliScappati() {   // #dr66: flatpak (DesignCraft) esce dallo scope; la guardia conta l'albero
        val pr = ProcessBuilder("sh", "-c", "sh -c 'exec python3 -c \"b=bytearray(300<<20); import time; time.sleep(30)\"' & wait").start()
        var figli = emptyList<ProcessHandle>()
        repeat(50) { if (figli.isEmpty()) { Thread.sleep(100); figli = pr.toHandle().descendants().toList() } }
        assertTrue(figli.isNotEmpty(), "il figlio è partito")
        val inizio = System.currentTimeMillis()
        assertFalse(Pesante.aspetta(pr, "100M", 20_000), "un figlio a 300 MB sopra un tetto di 100 MB: fermato")
        assertTrue(System.currentTimeMillis() - inizio < 10_000, "fermato subito, non al tempo massimo")
        Thread.sleep(300); assertTrue(figli.none { it.isAlive } && !pr.isAlive, "nessun figlio sopravvive")
        assertTrue(Pesante.aspetta(ProcessBuilder("true").start(), "100M", 5_000), "uno piccolo finisce e basta")
    }

    /** #n8h6: l'anteprima di uno striscione era 4082×11962 px e fermava la stanza a ogni ingresso. */
    @Test fun unAnteprimaGiganteSiRimpicciolisce() {
        val d = cartella(); fun png(nome: String, w: Int, h: Int) = File(d, nome).also { javax.imageio.ImageIO.write(java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", it) }
        val grande = png("striscione.png", 600, 3000); val giusta = png("pagina.png", 595, 842); val prima = giusta.readBytes()
        assertTrue(Anteprime.stringi(grande), "oltre ${Anteprime.LATO} px: rimpicciolita")
        val i = javax.imageio.ImageIO.read(grande); assertEquals(256 to 1280, i.width to i.height, "stessa forma, lato lungo al tetto")
        assertFalse(Anteprime.stringi(giusta)); assertTrue(prima.contentEquals(giusta.readBytes()), "una pagina normale non si tocca")
        assertFalse(Anteprime.stringi(grande), "una volta sola")
    }

    @Test fun senzaDesignCraftNienteESegnatoImpossibile() {   // #n8h6: una casa di prova senza DesignCraft aveva segnato 15 schede per sempre
        val f = File(cartella(), "libro.indd").apply { writeText("x") }; val v = voce(f); val vero = designcraftInstallato
        try { designcraftInstallato = { false }; assertEquals(null, Anteprime.giaFatta(v)); assertTrue(Anteprime.manca(v), "si riprova quando DesignCraft c'è") }
        finally { designcraftInstallato = vero }
    }

    @Test fun unFileOltreIlTettoHaLaSchedaSemplice() {   // #dr66: un .psd oltre 1 GiB non accende nessun programma
        val d = cartella(); val f = File(d, "enorme.psd")
        java.io.RandomAccessFile(f, "rw").use { it.setLength(Pesante.TETTO_FILE + 1) }   // sparso: niente disco vero
        val v = Voce(f.path, f.lastModified(), f.length())
        val inizio = System.nanoTime()
        assertEquals(null, Anteprime.giaFatta(v)); assertFalse(Anteprime.manca(v), "segnata: non si riprova")
        assertTrue(System.nanoTime() - inizio < 2_000_000_000L, "nessun programma lanciato")
        assertFalse(Tasca.converti(v, File(d, "c.png")), "nemmeno la copia del telefono")
        f.delete()
    }

    @Test fun loScriptDelleAnteprime3dViaggiaConLApp() {   // #vw18: anteprime dei .blend disegnate da Blender, 640×400
        val s = Anteprime.risorsa("anteprima-3d.py").readText()
        assertTrue(s.contains("apri-3d.py") && Tasca.scriptColori().readText().contains("apri-3d.py"), "copia e anteprima aprono il progetto dalla stessa casa")
        assertTrue(s.contains("render.render") && s.contains("LARGO, ALTO = 640, 400"), "anteprima-3d.py dentro il pacchetto del PC")
    }

    @Test fun anteprimaCambiataNomeNuovo() {   // #vw18: «$id.png» restava per sempre e il telefono teneva la vecchia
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

    /** FilmCraft finto: [cli] fa da filmcraft-cli (\$1 = il progetto, poi le clip), [prova] riceve i comandi con cui si sarebbe aperto. */
    private fun conFilmcraftFinto(cli: String, prova: (List<List<String>>) -> Unit) {
        File(System.getenv("XDG_DATA_HOME"), "applications/ai.storyteller.filmcraft.desktop").apply { parentFile.mkdirs(); writeText("[Desktop Entry]\nExec=filmcraft @@ %F @@\n") }
        val vecchiaCli = filmcraftCli; val vecchioLancio = lancia
        val aperti = java.util.Collections.synchronizedList(ArrayList<List<String>>())
        try {
            filmcraftCli = { f, clip -> listOf("sh", "-c", cli, "cli", f.path) + clip }; lancia = { aperti += it }
            prova(aperti)
        } finally { filmcraftCli = vecchiaCli; lancia = vecchioLancio }
    }
    private val filmcraft = PROGRAMMI.first { it.nome == "FilmCraft" }
    private fun clip(d: File, vararg nomi: String) = d.apply { mkdirs(); nomi.forEach { File(this, it).writeText(it) }; File(this, NUOVO).writeText("") }

    /** #fc18: la cartella di clip diventa un progetto vero, una volta sola; le clip sciolte (Demo Project mai salvato) mai più. */
    @Test fun unaCartellaDiClipSiApreComeProgetto() = conFilmcraftFinto("echo giro >> \"\$(dirname \"\$1\")/giri.txt\"; f=\"\$1\"; shift; echo \"\$@\" > \"\$f\"; echo '{\"errors\":[]}'") { aperti ->
        val d = clip(File(cartella(), "Gita al mare"), "b.MOV", "a b.mp4"); val p = File(d, "Gita al mare.fcproj")
        val v = Voce(d.path, 0, 0, cartella = true); val avvisi = java.util.Collections.synchronizedList(ArrayList<String?>()); var finito = 0
        apriVoce(filmcraft, v, Segni(d.parentFile), { avvisi += it }) { finito++ }.join(20_000)
        assertEquals(listOf<String?>("Opening Gita al mare in FilmCraft…"), avvisi.toList()); assertEquals(1, finito)
        assertEquals(listOf(listOf("filmcraft", "@@", p.path, "@@")), aperti.toList(), "si apre il progetto, non le clip")
        assertEquals("${d.path}/a b.mp4 ${d.path}/b.MOV", p.readText().trim(), "dentro ci sono tutte le clip")
        p.writeText("montato dall'utente")
        assertEquals(null, apri(filmcraft, d.path)); assertEquals("montato dall'utente", p.readText(), "un progetto che c'è non si riscrive")
        assertEquals(1, File(d, "giri.txt").readLines().size, "creato una volta"); assertEquals(aperti[0], aperti[1])
        val altro = clip(File(cartella(), "Altro"), "a.mp4"); File(altro, "Nome mio.fcproj").writeText("x")
        apri(filmcraft, altro.path); assertEquals(File(altro, "Nome mio.fcproj").path, aperti.last()[2], "anche con un altro nome")
        assertFalse(File(altro, "Altro.fcproj").exists())
    }

    @Test fun seFilmcraftNonFaIlProgettoLoDice() = conFilmcraftFinto("echo mezzo > \"\$1\"; echo 'filmcraft-cli: saving: Permission denied (os error 13)' >&2; exit 1") { aperti ->
        val d = clip(File(cartella(), "Gita"), "a.mp4"); val avvisi = java.util.Collections.synchronizedList(ArrayList<String?>())
        apriVoce(filmcraft, Voce(d.path, 0, 0, cartella = true), Segni(d.parentFile), { avvisi += it }) {}.join(20_000)
        assertEquals("FilmCraft could not make the project: saving: Permission denied (os error 13)", avvisi.last())
        assertTrue(aperti.isEmpty(), "niente ripiego sulle clip sciolte"); assertFalse(File(d, "Gita.fcproj").exists(), "niente progetto a metà")
        assertTrue(apri(filmcraft, File(cartella(), "Vuota").apply { mkdirs() }.path)!!.contains("no clips")); assertTrue(aperti.isEmpty())
        filmcraftCli = { _, _ -> listOf("/non/esiste/filmcraft-cli") }
        assertTrue(apri(filmcraft, d.path)!!.startsWith("FilmCraft could not make the project: ")); assertTrue(aperti.isEmpty())
    }

    /** filmcraft-cli esce 0 anche se scarta delle clip (misurato 24/12): il progetto si apre, ma l'utente lo sa. */
    @Test fun clipCheFilmcraftNonLegge() = conFilmcraftFinto("echo x > \"\$1\"; echo \"{\\\"errors\\\":[\\\"\$2: media: unsupported\\\"]}\"") { aperti ->
        val d = clip(File(cartella(), "Due"), "a.mp4", "b.mp4")
        assertEquals("FilmCraft could not read a.mp4: the project has the other clips", apri(filmcraft, d.path)); assertEquals(1, aperti.size)
        val sola = clip(File(cartella(), "Sola"), "a.mp4")
        assertEquals("FilmCraft could not make the project: it cannot read a.mp4", apri(filmcraft, sola.path)); assertEquals(1, aperti.size)
        assertFalse(File(sola, "Sola.fcproj").exists())
    }

    /** #fc18: aperta in FilmCraft, la cartella resta nella stanza Video e, se è materiale, una scheda sola in «Upload material» del telefono. */
    @Test fun ilProgettoDelleClipRestaNellaStanzaESulTelefono() {
        val box = cartella(); val r = File(box, "Projects"); val m = File(box, "Material"); val t = File(box, "tasca")
        val v = clip(File(r, "Video/Festa"), "a.mp4"); val u = clip(File(m, "Uploads/Gita"), "a.mp4", "b.mp4")
        val esito = ProcessBuilder("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=red:s=64x48:d=2", File(u, "a.mp4").path).start().waitFor(); assertEquals(0, esito)
        assertEquals(setOf(v.path, u.path), clipEProgetti(r, m).map { it.percorso }.toSet(), "prima: le cartelle")
        File(v, "Festa.fcproj").writeText("{}"); File(u, "Gita.fcproj").writeText("{}")
        val dopo = clipEProgetti(r, m)
        assertEquals(setOf("Festa", "Gita"), dopo.map(::nomeDi).toSet()); assertEquals(2, dopo.size)
        assertTrue(dopo.all { stanzaDi(it)?.nome == "FilmCraft" && !it.cartella }, "progetti normali nella stanza Video"); assertEquals(emptyList(), daMontare(r, m))
        File(u, "Gita prova.fcproj").apply { writeText("{}"); setLastModified(1_000_000L) }   // una copia vecchia: non raddoppia le clip
        val tutte = (clipEProgetti(r, m) + Indice(r).rileggi(emptySet())!!).distinctBy { it.percorso }
        assertEquals(3, tutte.size, "Festa sta anche nell'indice: una volta sola")
        Tasca(r, t, m).aggiorna(tutte, { _, _ -> true })
        val voci = JSONObject(File(t, "indice.json").readText()).getJSONArray("voci").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        val gita = voci.filter { it.has("materiale") }.single()
        assertEquals("Material/Uploads/Gita", gita.getString("materiale")); assertEquals(2, gita.getInt("pezzi")); assertEquals("Gita", gita.getString("nome"))
        assertEquals("FilmCraft", gita.getString("programma")); assertEquals("../Material/Uploads/Gita/Gita.fcproj", gita.getString("rel"))
        assertFalse(gita.isNull("anteprima"), "l'anteprima resta: un fotogramma della clip")
    }

    /** #fc18: il ✓ della cartella passa al progetto quando nasce, una volta; senza ✓ non si scrive niente. */
    @Test fun ilCompletatoPassaAlProgetto() = conFilmcraftFinto("echo '{}' > \"\$1\"") { _ ->
        val r = cartella(); val si = clip(File(r, "Video/Festa"), "a.mp4"); val no = clip(File(r, "Video/Gita"), "a.mp4")
        fun apre(d: File) = apriVoce(filmcraft, Voce(d.path, 0, 0, cartella = true), Segni(r), {}) {}.join(20_000)
        apre(no); assertFalse(File(r, ".151-editor.json").exists(), "nessun ✓: niente da scrivere")
        Segni(r).segnaCompletato(si.path, true); Segni(r).segnaCompletato(File(r, "Art/x.blend").path, true)
        apre(si); assertEquals(setOf("Video/Festa/Festa.fcproj", "Art/x.blend"), Segni(r).completati)
        Segni(r).segnaCompletato(File(si, "Festa.fcproj").path, false); apre(si)
        assertEquals(setOf("Art/x.blend"), Segni(r).completati, "riaprirlo non rimette il ✓ tolto dall'utente")
    }

    /** #fc18: il progetto di una cartella di clip va nel cestino con la sua cartella, o le clip tornerebbero «To do». */
    @Test fun nelCestinoVaLaCartellaDiClipIntera() {
        val box = cartella(); File(box, ".trash").mkdirs(); val r = File(box, "Projects"); val m = File(box, "Material"); val t = File(box, "tasca")
        val u = clip(File(m, "Uploads/Gita"), "a.mp4"); File(u, "Gita.fcproj").writeText("{}")
        val v = clip(File(r, "Video/Festa"), "a.mp4"); File(v, "Festa.fcproj").writeText("{}")
        val film = File(r, "Video/Film/Film.fcproj").apply { parentFile.mkdirs(); writeText("{}") }; File(film.parentFile, "a.mp4").writeText("a")   // senza segno
        val due = clip(File(r, "Video/Due"), "a.mp4"); File(due, "Due.fcproj").writeText("{}"); File(due, "Prova.fcproj").writeText("{}")
        // il menu del PC: cosa e se è una cartella, da cui il testo del dialogo
        fun menu(f: File): Pair<File, Boolean>? { var p: Pair<File, Boolean>? = null; chiediCestino(f) { p = it }.join(5_000); return p }
        assertEquals(v to true, menu(File(v, "Festa.fcproj"))); assertEquals(film to false, menu(film))
        val az = File(t, "azioni").apply { mkdirs() }
        listOf("../Material/Uploads/Gita/Gita.fcproj", "Video/Festa/Festa.fcproj", "Video/Film/Film.fcproj", "Video/Due/Prova.fcproj").forEachIndexed { i, rel ->
            File(az, "$i.json").writeText(JSONObject().put("tipo", "cestina").put("rel", rel).toString()) }
        val esiti = Tasca(r, t, m).eseguiAzioni(); assertTrue(esiti.all { it.endsWith("fatto") }, "$esiti")
        assertFalse(u.exists() || v.exists(), "clip e progetto insieme"); assertEquals(listOf(due.path), clipEProgetti(r, m).map { File(it.percorso).parent }, "nessuna cartella torna «To do»")
        assertEquals(listOf("a.mp4"), film.parentFile.list()!!.toList(), "un progetto normale: solo il suo file")
        assertTrue(File(due, "Due.fcproj").isFile && File(due, "a.mp4").isFile, "un altro progetto accanto non se ne va")
        assertEquals(setOf("Gita", "Festa", "Film.fcproj", "Prova.fcproj"), File(box, ".trash").listFiles()!!.flatMap { it.list()!!.toList() }.filter { it != "meta.json" }.toSet())
    }

    /** Con le copie in coda indice.json si riscrive a ogni giro: la mezz'ora si conta anche sull'elenco, o Projects non si rileggerebbe mai. */
    @Test fun conLeCopieInCodaProjectsSiRilegge() {
        val box = cartella(); val r = File(box, "Projects"); val t = File(box, "tasca").apply { mkdirs() }
        val porta = File(cartellaConfig(), "porta.json")
        porta.writeText(JSONObject().put("cartella", r.path).put("tasca", t.path).toString())
        try {
            fun gioco(n: String) = File(r, "Games/$n/project.godot").apply { parentFile.mkdirs(); writeText("config/name=\"$n\"\nconfig/features=PackedStringArray(\"4.7\")\n") }
            fun nomi() = Indice(r).salvato()!!.map { it.nome to it.versione }.toSet()
            gioco("Uno"); assertEquals(0, giroTasca()); assertEquals(setOf<Pair<String?, String?>>("Uno" to "4.7"), nomi())
            gioco("Due"); File(t, ".copie-da-fare").writeText("1")
            giroTasca(); assertEquals(1, nomi().size, "elenco letto da poco: si risparmia la Box")
            val cache = File(cartellaCache(), "indice-" + hash(r.absolutePath) + ".json")
            cache.setLastModified(System.currentTimeMillis() - 40 * 60_000L); File(t, ".copie-da-fare").writeText("1")   // indice.json è di adesso
            giroTasca(); assertEquals(setOf<Pair<String?, String?>>("Uno" to "4.7", "Due" to "4.7"), nomi(), "elenco vecchio: si rilegge anche con le copie in coda")
        } finally { porta.delete() }
    }

    /** #n8h6: la soglia di memoria è dell'Editor (bin/pc); qui la mette build.gradle.kts, e nessun programma lanciato la deve vedere. */
    @Test fun iProgrammiNonEreditanoLaMemoriaDellEditor() {
        assertEquals("131072", System.getenv("MALLOC_MMAP_THRESHOLD_"), "la prova parte come l'Editor vero")
        val d = cartella(); fun ambiente(f: File): String { for (i in 1..100) { if (File(f.path + ".ok").exists()) break; Thread.sleep(50) }; return f.readText() }
        fun scrive(f: File) = listOf("sh", "-c", "env > \"\$1\"; : > \"\$1.ok\"", "sh", f.path)
        val a = File(d, "lancia"); lancia(scrive(a))
        val b = File(d, "pesante"); assertEquals("", Pesante.conErrori(scrive(b), 20, java.util.concurrent.TimeUnit.SECONDS))
        val c = File(d, "filmcraft"); val vera = filmcraftCli
        try { filmcraftCli = { f, _ -> listOf("sh", "-c", "env > \"\$1\"; : > \"\$1.ok\"; echo x > \"\$2\"", "sh", c.path, f.path) }; montaClip(clip(File(d, "Gita"), "a.mp4")) } finally { filmcraftCli = vera }
        for (f in listOf(a, b, c)) ambiente(f).let { assertTrue("PATH=" in it, "$f"); assertFalse("MALLOC_MMAP_THRESHOLD_" in it, "${f.name} la eredita") }
        val vecchio = lancia; val aperti = ArrayList<List<String>>()
        try { lancia = { aperti += it }; apriCartella(d) } finally { lancia = vecchio }
        assertEquals(listOf(listOf("xdg-open", d.absolutePath)), aperti, "la cartella si apre dalla stessa porta")
    }

    @Test fun piuClipInUnComando() {
        assertEquals(listOf("filmcraft", "@@", "/a.mp4", "/b.mp4", "@@"), comando("filmcraft @@ %F @@", listOf("/a.mp4", "/b.mp4")))
        assertEquals(listOf("blender", "/a.blend"), comando("blender %f", listOf("/a.blend", "/b.blend")))
    }

    private fun File.voci() = JSONObject(File(this, "indice.json").readText()).getJSONArray("voci").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    private fun voce(f: File) = Voce(f.path, f.lastModified(), f.length())
    private fun chiedi(t: File, n: Int, tipo: String, rel: String, vararg altro: Pair<String, Any>) = File(t, "azioni/$n.json").apply {
        parentFile.mkdirs(); writeText(JSONObject().put("tipo", tipo).put("rel", rel).also { j -> altro.forEach { (k, v) -> j.put(k, v) } }.toString()) }

    /** Il ✓ sta sulla foto o su project.godot, non sulla cartella attorno: al telefono non arrivava mai. */
    @Test fun ilCompletatoDiDisegniEGiochiArrivaAlTelefono() {
        val box = cartella(); val r = File(box, "Projects"); val t = File(box, "tasca")
        val foto = File(r, "Art/Drawings/Isola/Photos/Isola.jpg").apply { parentFile.mkdirs(); writeText("f") }
        val gioco = File(r, "Games/G/project.godot").apply { parentFile.mkdirs(); writeText("config/name=\"G\"\n") }
        val tasca = Tasca(r, t); val voci = disegni(r) + voce(gioco)
        fun fatti(): List<Boolean> { tasca.aggiorna(voci, { _, _ -> false }, fino = 0L); return t.voci().map { it.getBoolean("completato") } }
        assertEquals(listOf(false, false), fatti())
        tasca.segni.segnaCompletato(foto.path, true); assertEquals(listOf(true, false), fatti())
        tasca.segni.segnaCompletato(gioco.path, true); assertEquals(listOf(true, true), fatti())
    }

    /** Una richiesta che inciampa resta per il giro dopo e non ferma le altre; una che non potrà mai riuscire è rifiutata. */
    @Test fun unaRichiestaCheInciampaNonFermaLeAltre() {
        val box = cartella(); val cestino = File(box, ".trash").apply { mkdirs() }; val r = File(box, "Projects"); val t = File(box, "tasca")
        for (n in listOf("a", "b", "c")) File(r, "$n.blend").apply { parentFile.mkdirs(); writeText(n) }
        val tasca = Tasca(r, t)
        val muta = chiedi(t, 1, "completato", "a.blend", "si" to true).apply { setReadable(false) }
        val lungo = chiedi(t, 2, "rinomina", "b.blend", "nuovo" to "è".repeat(130)); val nul = chiedi(t, 3, "rinomina", "b.blend", "nuovo" to "x\u0000y")
        val butta = chiedi(t, 4, "cestina", "c.blend"); val dopo = chiedi(t, 5, "completato", "c.blend", "si" to true)
        val rotta = File(t, "azioni/6.json").apply { writeText("{rotta") }; val buona = chiedi(t, 7, "completato", "b.blend", "si" to true)
        cestino.setWritable(false)
        val esiti = tasca.eseguiAzioni()
        cestino.setWritable(true); muta.setReadable(true)
        assertTrue(muta.exists(), "non letta: resta"); assertTrue(butta.exists() && File(r, "c.blend").isFile, "il cestino non risponde: resta")
        assertTrue(dopo.exists(), "la richiesta venuta dopo sullo stesso progetto aspetta il suo turno")
        assertFalse(lungo.exists() || nul.exists() || rotta.exists(), "impossibili: via"); assertFalse(buona.exists())
        assertEquals(listOf("2.json", "3.json", "6.json", "7.json"), esiti.map { it.substringBefore(":") }, "$esiti"); assertTrue(esiti.last().endsWith("fatto"))
        assertEquals(setOf("b.blend"), Segni(r).completati)
        tasca.eseguiAzioni(); assertEquals(emptyList(), File(t, "azioni").list()!!.toList()); assertFalse(File(r, "c.blend").exists())
        assertEquals(setOf("a.blend", "b.blend"), Segni(r).completati)
    }

    /** Gli esiti nell'indice che il telefono legge: file → (esito, rel, nuovoRel). */
    private fun File.esiti(): Map<String, List<String?>> = (JSONObject(File(this, "indice.json").readText()).optJSONArray("esiti") ?: org.json.JSONArray()).let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.associate { o -> o.getString("file") to listOf(o.getString("esito"), o.getString("rel"), o.optString("nuovoRel").ifEmpty { null }) } }

    /** #n8h6: un rifiuto restava nel registro del PC e il telefono indovinava. Ogni richiesta finita lascia il suo esito nell'indice. */
    @Test fun ogniRichiestaFinitaHaIlSuoEsito() {
        val box = cartella(); val cestino = File(box, ".trash").apply { mkdirs() }; val r = File(box, "Projects"); val t = File(box, "tasca")
        for (n in listOf("a", "b", "c", "d")) File(r, "Art/$n.blend").apply { parentFile.mkdirs(); writeText(n) }
        File(r, "Games/G/project.godot").apply { parentFile.mkdirs(); writeText("config/name=\"G\"\n") }
        chiedi(t, 1, "rinomina", "Art/a.blend", "nuovo" to "b"); chiedi(t, 2, "rinomina", "Art/a.blend", "nuovo" to "../x"); chiedi(t, 3, "rinomina", "Art/a.blend", "nuovo" to "x\u0000y")
        chiedi(t, 4, "cestina", "Art/via.blend"); chiedi(t, 5, "completato", "Games/G/project.godot"); chiedi(t, 6, "cestina", "../altrove.txt")
        chiedi(t, 7, "rinomina", "Art/c.blend", "nuovo" to "Cubo"); val inciampa = chiedi(t, 8, "cestina", "Art/d.blend"); chiedi(t, 9, "rinomina", "Art/a.blend", "nuovo" to "a")
        cestino.setWritable(false); Tasca(r, t).apply { eseguiAzioni(); aggiorna(emptyList()) }; cestino.setWritable(true)
        val attesi = mapOf("1.json" to listOf("c'è già", "Art/a.blend", null), "2.json" to listOf("nome non valido", "Art/a.blend", null), "3.json" to listOf("nome non valido", "Art/a.blend", null),
            "4.json" to listOf("non c'è più", "Art/via.blend", null), "5.json" to listOf("solo da guardare", "Games/G/project.godot", null), "6.json" to listOf("altro", "../altrove.txt", null),
            "7.json" to listOf("fatto", "Art/c.blend", "Art/Cubo.blend"), "9.json" to listOf("fatto", "Art/a.blend", null))
        assertEquals(attesi, t.esiti(), "8 resta per il prossimo giro: nessun esito"); assertTrue(inciampa.exists())
        Tasca(r, t).aggiorna(emptyList()); assertEquals(attesi, t.esiti(), "il giro dopo li ricorda")
        Tasca(r, t).apply { eseguiAzioni(); aggiorna(emptyList()) }; assertEquals(attesi + ("8.json" to listOf("fatto", "Art/d.blend", null)), t.esiti())
        // il giro salta dopo aver fatto le richieste (Box muta): l'esito non si perde
        chiedi(t, 10, "cestina", "Art/via.blend"); Tasca(r, t).eseguiAzioni(); Tasca(r, t).aggiorna(emptyList()); assertEquals("non c'è più", t.esiti()["10.json"]?.first())
    }

    /** Gli esiti non crescono per sempre: 7 giorni, al massimo 200, i più nuovi. */
    @Test fun gliEsitiVecchiSeNeVanno() {
        val box = cartella(); val r = File(box, "Projects").apply { mkdirs() }; val t = File(box, "tasca").apply { mkdirs() }; val adesso = System.currentTimeMillis()
        fun e(n: String, giorni: Int) = JSONObject().put("file", n).put("esito", "fatto").put("rel", "x").put("quando", adesso - giorni * 86_400_000L)
        File(t, ".esiti.json").writeText(org.json.JSONArray(listOf(e("vecchio", 8), e("di-ieri", 1))).toString())
        Tasca(r, t).aggiorna(emptyList()); assertEquals(setOf("di-ieri"), t.esiti().keys)
        File(t, ".esiti.json").writeText(org.json.JSONArray((1..210).map { e("$it", 1) }).toString())
        Tasca(r, t).aggiorna(emptyList()); assertEquals((11..210).map { "$it" }.toSet(), t.esiti().keys)
        File(t, ".esiti.json").writeText("{rotto"); Tasca(r, t).aggiorna(emptyList()); assertEquals(emptySet(), t.esiti().keys, "rotto: si ricomincia, il giro va")
    }

    /** #n8h6: rinominata e subito cestinata: la seconda portava ancora il nome di prima, e il PC la rifiutava. */
    @Test fun laRichiestaColNomeDiPrimaSegueLaRinomina() {
        val box = cartella(); File(box, ".trash").mkdirs(); val r = File(box, "Projects"); val t = File(box, "tasca")
        fun f(p: String) = File(r, p).apply { parentFile.mkdirs(); writeText(p) }
        fun giro() = Tasca(r, t).eseguiAzioni().also { e -> assertTrue(e.all { it.endsWith("fatto") }, "$e") }
        f("Art/a.blend"); chiedi(t, 1, "rinomina", "Art/a.blend", "nuovo" to "b"); chiedi(t, 2, "completato", "Art/a.blend"); giro()
        assertEquals(setOf("Art/b.blend"), Segni(r).completati, "nello stesso giro")
        chiedi(t, 3, "rinomina", "Art/a.blend", "nuovo" to "c"); giro(); assertTrue(File(r, "Art/c.blend").isFile, "in un giro dopo")
        f("Art/a.blend"); chiedi(t, 4, "completato", "Art/a.blend"); giro()
        assertEquals(setOf("Art/a.blend", "Art/c.blend"), Segni(r).completati, "il nome vecchio c'è di nuovo: vale lui")
        File(r, "Art/a.blend").delete(); chiedi(t, 5, "cestina", "Art/a.blend"); giro(); assertFalse(File(r, "Art/c.blend").exists(), "in catena: a → b → c")
        // un disegno: con la foto cambia nome la cartella, e ciò che le sta accanto
        f("Art/Drawings/Isola/Photos/Isola.jpg"); f("Art/Drawings/Isola/mio.pcraft")
        chiedi(t, 6, "rinomina", "Art/Drawings/Isola/Photos/Isola.jpg", "nuovo" to "Atollo"); chiedi(t, 7, "completato", "Art/Drawings/Isola/Photos/Isola.jpg")
        chiedi(t, 8, "completato", "Art/Drawings/Isola/mio.pcraft"); giro()
        assertTrue(Segni(r).completati.containsAll(listOf("Art/Drawings/Atollo/Photos/Atollo.jpg", "Art/Drawings/Atollo/mio.pcraft")), "${Segni(r).completati}")
        // una cartella di clip in Material/Uploads (rel con «..») col suo progetto dentro
        val m = File(box, "Material"); File(m, "Uploads/Gita/Gita.fcproj").apply { parentFile.mkdirs(); writeText("x"); File(parentFile, NUOVO).writeText("") }
        chiedi(t, 90, "rinomina", "../Material/Uploads/Gita", "nuovo" to "Mare"); chiedi(t, 91, "cestina", "../Material/Uploads/Gita/Gita.fcproj")
        val e = Tasca(r, t, m).eseguiAzioni(); assertTrue(e.size == 2 && e.all { it.endsWith("fatto") }, "$e"); assertEquals(emptyList(), File(m, "Uploads").list()!!.toList())
    }

    /** #n8h6: due «Isola» caricate di fila prima del giro del PC: la seconda foto prendeva il posto della prima. */
    @Test fun dueCaricamentiColloStessoNome() {
        val box = cartella(); val r = File(box, "Projects").apply { mkdirs() }; val m = File(box, "Material"); val t = File(box, "tasca")
        fun carica(cartella: String, nome: String?, foto: String) = File(t, "caricati/$cartella").apply { mkdirs(); File(this, "Isola.jpg").writeText(foto)
            nome?.let { File(this, ".151-editor-nome").writeText(it) }; for (s in listOf(DISEGNI, MATERIALE, ".pronto")) File(this, s).writeText("") }
        carica("Isola-1a2b3c4d", "Isola", "una"); carica("Isola-5e6f7a8b", " Isola\n", "due"); carica("Vecchio", null, "tre"); carica("Furbo-1", "../../fuori", "quattro")
        // «due» è stata finita per prima dal telefono, anche se la sua cartella viene dopo nell'alfabeto
        File(t, "caricati/Isola-5e6f7a8b/.pronto").setLastModified(1_000_000_000_000L); File(t, "caricati/Isola-1a2b3c4d/.pronto").setLastModified(1_000_000_060_000L)
        val tasca = Tasca(r, t, m); assertEquals(4, tasca.portaCaricati().size); val u = File(m, "Uploads")
        assertEquals(setOf("Isola", "Isola 2", "Vecchio", "Furbo-1"), u.list()!!.toSet(), "telefono vecchio, o nome non buono: il nome della cartella")
        assertEquals(listOf("due", "una"), listOf("Isola", "Isola 2").map { File(u, "$it/Photos/$it.jpg").readText() },
            "nessuna foto sovrascritta; il «2» va alla seconda caricata, e la sua foto si chiama come la cartella (due schede «Isola» in PhotoCraft)")
        assertEquals(listOf("Isola.jpg"), File(u, "Isola/Photos").list()!!.toList(), "i segni non restano")
        tasca.aggiorna(emptyList()); assertEquals(setOf("Isola-1a2b3c4d", "Isola-5e6f7a8b", "Vecchio", "Furbo-1"), t.esiti().filterValues { it[0] == "fatto" }.keys, "il telefono sa quale è arrivato")
    }

    /** Se i ✓ non si possono scrivere il file non cambia nome: al giro dopo la richiesta rifà tutto. */
    @Test fun ilCompletatoNonRestaSulNomeVecchio() {
        val box = cartella(); val r = File(box, "Projects"); val t = File(box, "tasca"); val a = File(r, "a.blend").apply { parentFile.mkdirs(); writeText("a") }
        val tasca = Tasca(r, t); tasca.segni.segnaCompletato(a.path, true); val segni = File(r, ".151-editor.json")
        chiedi(t, 1, "rinomina", "a.blend", "nuovo" to "z"); segni.setReadable(false)
        runCatching { tasca.eseguiAzioni() }; segni.setReadable(true)
        assertTrue(a.isFile, "il nome vecchio, col suo ✓"); assertEquals(setOf("a.blend"), Segni(r).completati)
        tasca.eseguiAzioni(); assertTrue(File(r, "z.blend").isFile); assertEquals(setOf("z.blend"), Segni(r).completati)
        // il ✓ passa ma il file non si sposta: il ✓ torna indietro
        val d = File(r, "chiusa").apply { mkdirs() }; val f = File(d, "f.blend").apply { writeText("f") }; tasca.segni.segnaCompletato(f.path, true)
        chiedi(t, 2, "rinomina", "chiusa/f.blend", "nuovo" to "g"); d.setWritable(false); tasca.eseguiAzioni(); d.setWritable(true)
        assertTrue(f.isFile && File(t, "azioni/2.json").exists()); assertEquals(setOf("z.blend", "chiusa/f.blend"), Segni(r).completati)
    }

    /** Un caricamento che non si riesce a spostare arriva al giro dopo, col suo nome, e non ferma gli altri. */
    @Test fun ilCaricamentoCheInciampaArrivaDopo() {
        val box = cartella(); val r = File(box, "Projects").apply { mkdirs() }; val m = File(box, "Material"); val u = File(m, "Uploads").apply { mkdirs() }; val t = File(box, "tasca")
        fun carica(nome: String, file: String, vararg segni: String) = File(t, "caricati/$nome").apply { mkdirs(); (segni.toList() + file + ".pronto").forEach { File(this, it).writeText("") } }
        carica("Gita", "a.mp4", MATERIALE); carica("Isola", "Isola.jpg", DISEGNI, MATERIALE); carica("Vecchio", "v.mp4")
        val tasca = Tasca(r, t, m); u.setWritable(false)
        val primi = runCatching { tasca.portaCaricati() }; u.setWritable(true)
        assertEquals(listOf("Video/Vecchio"), primi.getOrThrow(), "gli altri arrivano")
        assertEquals(listOf("Material/Uploads/Gita", "Material/Uploads/Isola"), tasca.portaCaricati().sorted())
        assertEquals(setOf("a.mp4", NUOVO), File(u, "Gita").list()!!.toSet()); assertEquals(listOf("Isola.jpg"), File(u, "Isola/Photos").list()!!.toList())
        assertEquals(emptyList(), File(t, "caricati").list()!!.toList())
    }

    /** Un giro intero su una Box finta: ciò che non si legge non è vuoto, e il telefono tiene elenco e copie di prima. */
    @Test fun ilGiroCheNonLeggeNonToccaLaTasca() {
        val box = cartella(); val r = File(box, "Projects").apply { mkdirs() }; val t = File(box, "tasca").apply { mkdirs() }; val u = File(box, "Material/Uploads")
        val foto = File(u, "Isola/Photos/Isola.jpg").apply { parentFile.mkdirs(); writeText("f") }; File(u, "Isola/Isola - bw.png").writeText("x")
        clip(File(u, "Gita"), "a.mp4"); File(u, "Isola/mio.pcraft").writeText("x")
        val porta = File(cartellaConfig(), "porta.json").apply { writeText(JSONObject().put("cartella", r.path).put("tasca", t.path).toString()) }
        val vero = leggiCartella; val segni = File(r, ".151-editor.json").apply { writeText("{\"nascoste\":[\"Segreto\"]}") }
        fun indice() = File(t, "indice.json").readText()
        try {
            assertEquals(0, giroTasca()); assertEquals(setOf("Isola", "Gita", "mio"), t.voci().map { it.getString("nome") }.toSet())
            val copia = File(t, "copie/di-prima.png").apply { writeText("x") }; val prima = indice()
            for (muta in listOf(u, foto.parentFile, File(u, "Gita"))) {
                leggiCartella = { d -> if (d.path == muta.path) null else d.listFiles() }
                assertEquals(0, giroTasca(arrayOf("--subito"))); assertEquals(prima, indice(), "${muta.name} non risponde: l'indice resta"); assertTrue(copia.isFile, "e le copie")
            }
            leggiCartella = vero; segni.setReadable(false); giroTasca(arrayOf("--subito")); segni.setReadable(true)
            assertEquals(prima, indice(), "cartelle nascoste non lette: non si manda niente")
            File(r, "nuovo.blend").writeText("n"); giroTasca()   // senza --subito: il giro saltato doveva rileggere, e lo ricorda
            assertTrue(t.voci().any { it.getString("nome") == "nuovo" }); assertFalse(copia.exists())
            assertEquals("../Material/Uploads/Isola/mio.pcraft", t.voci().single { it.getString("nome") == "mio" }.getString("rel"), "il .pcraft accanto al disegno")
        } finally { leggiCartella = vero; segni.setReadable(true); porta.delete() }
    }

    /** #dr66 vale per ciò che non si può fare, non per un file che adesso non si legge (la Box caduta). */
    @Test fun conLaBoxCadutaAnteprimaECopiaSiRiprovano() {
        val box = cartella(); val r = File(box, "Projects"); val t = File(box, "tasca"); val f = File(r, "Prova.psd").apply { parentFile.mkdirs() }
        assertEquals(0, ProcessBuilder("magick", "-size", "40x30", "xc:red", f.path).start().waitFor())
        val v = voce(f); val tasca = Tasca(r, t); f.setReadable(false)
        val restano = tasca.aggiorna(listOf(v), { _, _ -> false }); f.setReadable(true)
        assertEquals(2, restano, "copia e anteprima restano da fare"); assertTrue(Anteprime.manca(v))
        assertEquals(0, tasca.aggiorna(listOf(v), { _, out -> out.writeText("x"); true }))
        assertFalse(t.voci().single().isNull("anteprima") || t.voci().single().isNull("copia"))
    }

    /** Un'anteprima tutta trasparente era una scheda grigia e vuota: conta come nessuna, e si vede l'icona del programma. */
    @Test fun unAnteprimaTrasparenteNonEUnAnteprima() {
        val d = cartella()
        fun psd(nome: String, vararg cosa: String) = File(d, nome).also { assertEquals(0, ProcessBuilder(listOf("magick", "-size", "40x30") + cosa + it.path).start().waitFor()) }
        val vuoto = voce(psd("vuoto.psd", "xc:none")); assertEquals(null, Anteprime.giaFatta(vuoto)); assertFalse(Anteprime.manca(vuoto), "e non si rifà a ogni giro")
        val punto = voce(psd("punto.psd", "xc:none", "-fill", "red", "-draw", "rectangle 5,5 9,9")); assertTrue(Anteprime.giaFatta(punto) != null, "un punto solo basta")
        // una fatta prima della cura, trasparente, già in cache: si guarda una volta e se ne va
        val v = voce(psd("vecchia.psd", "xc:red")); val png = Anteprime.giaFatta(v)!!
        assertEquals(0, ProcessBuilder("magick", "-size", "40x30", "xc:none", png.path).start().waitFor()); png.setLastModified(1_000_000L)
        assertEquals(null, Anteprime.giaFatta(v)); assertFalse(png.exists() || Anteprime.manca(v))
        // bianco tutto trasparente in un PNG grigio a 1 bit (come esce da un .psd vuoto): il lettore di Java lo vedeva pieno
        val bianco = File(d, "bianco.png"); assertEquals(0, ProcessBuilder("magick", "-size", "40x30", "xc:white", "-transparent", "white", bianco.path).start().waitFor())
        assertFalse(Anteprime.siVede(bianco), "tutta trasparente anche così")
        val pieno = File(d, "pieno.png"); assertEquals(0, ProcessBuilder("magick", "-size", "40x30", "xc:white", pieno.path).start().waitFor())
        assertTrue(Anteprime.siVede(pieno) && Anteprime.siVede(png(d, "mezzo.png")))
    }
    private fun png(d: File, nome: String) = File(d, nome).also { assertEquals(0, ProcessBuilder("magick", "-size", "40x30", "xc:none", "-fill", "black", "-draw", "point 3,3", it.path).start().waitFor()) }

    /** disegno.py gira come gli altri programmi pesanti: uno per volta, col tetto; il tempo massimo vale davvero e l'errore torna. */
    @Test fun disegnoPySottoIlTetto() {
        val d = cartella(); val rotta = File(d, "Photos/rotta.jpg").apply { parentFile.mkdirs(); writeText("no") }; val buona = File(d, "Photos/buona.png")
        assertEquals(0, ProcessBuilder("magick", "-size", "200x160", "xc:white", "-fill", "black", "-draw", "rectangle 50,50 90,60", buona.path).start().waitFor())
        val detto = disegnoPython(listOf(rotta, buona), d)
        assertTrue(detto.startsWith("disegno: rotta.jpg could not be read"), detto); assertTrue(File(d, "buona - sticker.png").isFile, "una rotta non ferma le altre")
        val secondi = java.util.concurrent.TimeUnit.SECONDS; val inizio = System.currentTimeMillis()
        assertTrue(Pesante.conErrori(listOf("sh", "-c", "echo male >&2; sleep 30"), 1, secondi).startsWith("male\nstopped"))
        assertTrue(System.currentTimeMillis() - inizio < 10_000, "il tempo massimo ferma davvero"); assertEquals("", Pesante.conErrori(listOf("true"), 5, secondi))
        assertTrue(Pesante.conErrori(listOf("python3", "-c", "b=bytearray(300<<20)\nimport time; time.sleep(30)"), 20, secondi, "100M").startsWith("stopped"), "oltre il tetto")
        assertTrue(Pesante.conErrori(listOf("/non/esiste"), 5, secondi).isNotEmpty())
    }
}
