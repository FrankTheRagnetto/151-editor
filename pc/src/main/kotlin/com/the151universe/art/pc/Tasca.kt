package com.the151universe.art.pc

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.util.concurrent.TimeUnit

/**
 * La tasca del telefono (#ph18): il telefono non tocca mai Projects. Il PC gli prepara, nella cartella che la sua chiave
 * della Box vede (`tasca/`), l'elenco dei progetti e una copia leggibile di ognuno; e porta al loro posto quello che il
 * telefono chiede (rinomina, cestino, completato) e il materiale che carica.
 *
 *   tasca/indice.json                {aggiornato, voci:[{id, rel, programma, nome, cartella, completato, copia, anteprima}],
 *                                     esiti:[{file, esito, rel, nuovoRel?, quando}]}
 *                                    esiti = com'è finita ogni richiesta (file = il suo nome in azioni/) e ogni caricamento (file = la sua
 *                                    cartella in caricati/): [ESITO_FATTO] o perché no; 7 giorni, al massimo 200 (#n8h6)
 *   tasca/.esiti.json                gli stessi esiti, salvati appena nati
 *   tasca/copie/<id>.glb|gif|png|pdf  Blender in 3D con le animazioni, Aseprite animato, foto, InDesign in PDF
 *   tasca/copie/<id>-<stampo>.zip     un gioco Godot esportato per il web: il telefono ci gioca (#gd4p)
 *   tasca/anteprime/<id>-<chiave>.png
 *   tasca/azioni/<qualcosa>.json     {tipo: rinomina|cestina|completato, rel, nuovo?, si?}  (le scrive il telefono)
 *   tasca/caricati/<nome>-<unico>/…  il nome vero nel segno [NOME] (un telefono vecchio non lo mette: è quello della cartella);
 *                                    video, o foto di disegni ([DISEGNI]); `.pronto` quando ci sono tutti → Material/Uploads/<nome>/
 *                                    (un telefono vecchio non mette [MATERIALE]: Projects/Video o Projects/Art/Drawings)
 *
 * id = impronta di percorso+data+peso: un file cambiato ha un id nuovo, quindi una copia nuova (InDesign salvato = PDF nuovo).
 */
/** Quanto un giro del timer può spendere a fare copie nuove per il telefono (il timer gira ogni 5 minuti). */
const val GIRO_COPIE_MS = 3 * 60_000L

/** I segni del telefono in un caricamento, gli stessi nomi in TascaCarica.kt: foto di disegni (#r2zh); materiale, va in Material/Uploads (#up20). */
const val DISEGNI = ".151-editor-disegni"
const val MATERIALE = ".151-editor-materiale"
/** Dentro, il nome vero del caricamento: la cartella ne ha uno unico, così due con lo stesso nome non si toccano (#n8h6). */
const val NOME = ".151-editor-nome"
private const val PRONTO = ".pronto"

/** Com'è finita una richiesta del telefono: gli stessi codici in TascaDati.kt, che ne fa una frase (il muro di test.sh li confronta). */
const val ESITO_FATTO = "fatto"
const val ESITO_C_E_GIA = "c'è già"
const val ESITO_NOME = "nome non valido"
const val ESITO_SPARITO = "non c'è più"
const val ESITO_SOLO_GUARDA = "solo da guardare"
const val ESITO_ALTRO = "altro"
private const val ESITI_MS = 7 * 86_400_000L
private const val ESITI_MAX = 200

/** Una richiesta che non si potrà mai fare: [codice] per il telefono (ESITO_…), il messaggio per il registro. */
class Rifiutata(val codice: String, detto: String) : Exception(detto)

/** [rel]: il progetto com'era quando la richiesta è stata fatta; [nuovoRel]: dove l'ha portato una rinomina. */
private class Esito(val file: String, val esito: String, val rel: String, val nuovoRel: String? = null, val quando: Long = System.currentTimeMillis()) {
    constructor(o: JSONObject) : this(o.getString("file"), o.getString("esito"), o.optString("rel"), o.optString("nuovoRel").ifEmpty { null }, o.optLong("quando"))
    fun json(): JSONObject = JSONObject().put("file", file).put("esito", esito).put("rel", rel).put("quando", quando).apply { nuovoRel?.let { put("nuovoRel", it) } }

    /** Dove questa rinomina ha portato [r]: il progetto stesso, ciò che sta nella cartella rinominata, o accanto a un disegno
     *  che ha cambiato nome con la sua cartella (`<nome>/Photos/<nome>.jpg`). Null = non l'ha toccato. */
    fun sposta(r: String): String? {
        val a = nuovoRel ?: return null
        if (r == rel) return a
        if (r.startsWith("$rel/")) return a + r.removePrefix(rel)
        val c = rel.substringBeforeLast("/Photos/", ""); val n = a.substringBeforeLast("/Photos/", "")
        return if (c.isNotEmpty() && c != n && r.startsWith("$c/")) n + r.removePrefix(c) else null
    }
}

fun Voce.id() = hash("$percorso|$modificato|$dimensione")

/** [n] può essere il nome di un file? 255 byte è il massimo di un nome sul disco: oltre fallirebbe a ogni giro. */
fun nomeBuono(n: String) = n.isNotEmpty() && '/' !in n && '\u0000' !in n && !n.startsWith(".") && n.toByteArray().size <= 255

/** [materiale]: la cartella Material della Box (Impostazioni.materiale): i caricamenti del telefono vanno in Material/Uploads (#up20). */
class Tasca(private val radice: File, private val dir: File, private val materiale: File? = null) {
    private val copie = File(dir, "copie"); private val anteprime = File(dir, "anteprime")
    private val azioni = File(dir, "azioni"); private val caricati = File(dir, "caricati")
    val segni = Segni(radice)

    private val fileEsiti = File(dir, ".esiti.json")
    /** Com'è finita ogni richiesta e ogni caricamento, dal più vecchio. Un file loro accanto all'indice: un giro che salta l'indice
     *  (la Box non si legge) non li perde. Illeggibile adesso = lancia e si riprova; rotto = si ricomincia. */
    private val esiti: ArrayList<Esito> by lazy {
        val testo = try { Files.readString(fileEsiti.toPath()) } catch (e: java.nio.file.NoSuchFileException) { "[]" }
        ArrayList(runCatching { JSONArray(testo).let { a -> (0 until a.length()).map { Esito(a.getJSONObject(it)) } } }.getOrDefault(emptyList()))
    }
    /** Lancia se gli esiti adesso non si leggono: un indice senza farebbe aspettare il telefono per niente. */
    fun leggiEsiti(): Int = esiti.size

    private fun recenti() = JSONArray(esiti.filter { it.quando > System.currentTimeMillis() - ESITI_MS }.takeLast(ESITI_MAX).map { it.json() })

    /** Falso se la Box non l'ha preso: resta in memoria, e l'indice di questo giro lo porta lo stesso. */
    private fun segna(e: Esito): Boolean {
        esiti += e
        return runCatching { scriviAtomico(fileEsiti, recenti().toString()) }.onFailure { println("${e.file}: esito non salvato: ${it.message}") }.isSuccess
    }

    /** Il percorso di oggi di [rel]: se non c'è più perché una rinomina l'ha spostato (anche più d'una), quello nuovo. Il telefono
     *  chiede col nome che vede, e fra la rinomina e l'indice nuovo vede quello di prima (#n8h6). Un file che c'è vince sempre. */
    private fun diOggi(rel: String): String {
        var i = esiti.indexOfLast { it.sposta(rel) != null }
        if (i < 0 || esiste(File(radice, rel))) return rel
        var r = rel
        while (i >= 0) { r = esiti[i].sposta(r)!!; i = (i + 1 until esiti.size).firstOrNull { esiti[it].sposta(r) != null } ?: -1 }
        return r
    }

    /** Le richieste del telefono, nell'ordine in cui sono arrivate; ognuna tolta solo dopo essere stata fatta (o rifiutata), e il
     *  suo esito va al telefono con l'indice. Se la Box inciampa la richiesta resta per il giro dopo, senza esito, con quelle venute
     *  dopo sullo stesso progetto (l'ultima parola deve restare l'ultima); le altre vanno avanti. Torna cosa dire di quelle finite. */
    fun eseguiAzioni(): List<String> {
        val dette = ArrayList<String>(); val aspettano = HashSet<String>()
        for (f in figliDi(azioni).filter { it.name.endsWith(".json") }.sortedBy { it.name }) {
            if (esiti.any { it.file == f.name }) { f.delete(); continue }   // già finita: era rimasto solo il file
            var chiesto = ""; var rel = ""; var nuovoRel: String? = null; var codice = ESITO_FATTO; var detto = "fatto"
            try {
                val testo = f.readText()
                val j = runCatching { JSONObject(testo) }.getOrNull() ?: throw Rifiutata(ESITO_ALTRO, "illeggibile")
                chiesto = j.optString("rel"); rel = chiesto; rel = diOggi(chiesto)
                if (chiesto in aspettano || rel in aspettano) throw IOException("waits for the one before it")
                nuovoRel = esegui(j, rel)
            } catch (e: Rifiutata) { codice = e.codice; detto = e.message!! }   // riprovare non cambierebbe niente
            catch (e: InvalidPathException) { codice = ESITO_ALTRO; detto = "rifiutata: ${e.message}" }
            catch (e: FileAlreadyExistsException) { codice = ESITO_C_E_GIA; detto = "rifiutata: «${e.message}» c'è già" }
            catch (e: Exception) { aspettano += listOf(chiesto, rel).filter { it.isNotEmpty() }; println("${f.name}: resta per il prossimo giro: ${e.message}"); continue }
            dette += "${f.name}: $detto"
            // un rifiuto non salvato si può ridare al giro dopo; una cosa fatta non si rifà
            if (segna(Esito(f.name, codice, rel, nuovoRel)) || codice == ESITO_FATTO) f.delete()
        }
        return dette
    }

    /** Fa la richiesta su [rel] e torna il suo percorso nuovo se l'ha spostato (rinomina). Lancia [Rifiutata] se non si potrà mai
     *  fare; ogni altra eccezione vuol dire che adesso non si può, e va riprovata. */
    private fun esegui(j: JSONObject, rel: String): String? {
        if (rel.isBlank() || rel.startsWith("/")) throw Rifiutata(ESITO_ALTRO, "rifiutata: $rel")
        val f0 = File(radice, rel); f0.toPath()   // un nome impossibile lancia qui InvalidPathException
        // mai fuori da Projects o dai caricamenti in Material (#up20): «..» solo se finisce lì dentro. Da qui il percorso vero:
        // «Projects/../Material/…» non combacerebbe con le cartelle dei disegni
        val f = f0.canonicalFile
        if (!sotto(f, cartelleNostre(radice, materiale).map { it.canonicalFile })) throw Rifiutata(ESITO_ALTRO, "rifiutata: $rel")
        if (!esiste(f)) { if (!radice.isDirectory) throw IOException("the Box is not connected"); throw Rifiutata(ESITO_SPARITO, "rifiutata: $rel") }
        // i giochi Godot dal telefono si guardano soltanto (#gd18): rinominare project.godot romperebbe il gioco
        if (programmaDi(rel)?.file != null) throw Rifiutata(ESITO_SOLO_GUARDA, "rifiutata: solo da guardare")
        val disegno = eDisegno(f, radice, materiale)   // foto e copie si muovono insieme (#dnh8)
        when (j.optString("tipo")) {
            "completato" -> segni.segnaCompletato(f.path, j.optBoolean("si", true))
            "cestina" -> (if (disegno) cestinaDisegno(f, radice) else cestina(daCestinare(f), radice))?.let { throw IOException(it) }
            "rinomina" -> {
                val a = j.optString("nuovo").trim().let { if (disegno) rinominaDisegno(f, it, ::spostaColSegno) else rinomina(f, it) }
                // scritto come lo scrive l'indice, a partire da [rel]: il percorso vero può passare da un'altra parte (link)
                if (a != f) return File(File(rel).parentFile, a.relativeTo(f.parentFile).path).normalize().path
            }
            else -> throw Rifiutata(ESITO_ALTRO, "rifiutata: tipo")
        }
        return null
    }

    /** Torna dov'è adesso; lo stesso nome di prima = niente da fare. */
    private fun rinomina(f: File, nuovo: String): File {
        val est = if (f.isFile && f.name.contains('.')) "." + f.name.substringAfterLast('.') else ""
        val dest = File(f.parentFile, if (est.isNotEmpty() && !nuovo.endsWith(est, true)) nuovo + est else nuovo)
        if (!nomeBuono(nuovo) || !nomeBuono(dest.name)) throw Rifiutata(ESITO_NOME, "rifiutata: nome «$nuovo»")
        if (dest == f) return f
        if (dest.exists()) throw Rifiutata(ESITO_C_E_GIA, "rifiutata: «${dest.name}» c'è già")
        spostaColSegno(f, dest) { Files.move(f.toPath(), dest.toPath()) }
        return dest
    }

    /** Il ✓ passa prima, poi [muovi]: se la Box cade in mezzo il file ha ancora il nome vecchio, e la richiesta rifatta al giro
     *  dopo finisce il lavoro (al contrario il ✓ resterebbe per sempre su un nome che non c'è più). */
    private fun spostaColSegno(da: File, a: File, muovi: () -> Unit) {
        segni.passa(da.path, a.path)
        try { muovi() } catch (e: Exception) { runCatching { segni.passa(a.path, da.path) }; throw e }
    }

    /** I caricamenti arrivati per intero ([PRONTO]). Col segno [MATERIALE] (#up20) vanno in Material/Uploads/<nome>/:
     *  disegni in Photos/ (poi [disegna]), video accanto col segno [NUOVO] (FilmCraft, «To do»). Senza (telefono vecchio):
     *  video in Projects/Video/<nome>/, disegni ([DISEGNI]) in Projects/Art/Drawings/<nome>/Photos/. Il telefono sa che è
     *  arrivato dall'esito della sua cartella.
     *  Uno che non si riesce a spostare resta com'era per il giro dopo, e non ferma gli altri.
     *  Nell'ordine in cui il telefono li ha finiti ([PRONTO]): fra due con lo stesso nome il «2» va al secondo, non a caso (#n8h6). */
    fun portaCaricati(): List<String> = figliDi(caricati).sortedWith(compareBy({ File(it, PRONTO).lastModified() }, { it.name })).mapNotNull { d ->
        try { porta(d) } catch (e: Exception) { println("caricamento «${d.name}»: resta per il prossimo giro: ${e.message}"); null }
    }

    private fun porta(d: File): String? {
        if (!d.isDirectory) return null
        val segnati = figliDi(d).map { it.name }   // una lettura sola: un segno «non risponde» preso per «non c'è» manderebbe i disegni fra i video
        if (PRONTO !in segnati) return null
        val disegni = DISEGNI in segnati
        val base = when {
            MATERIALE in segnati && materiale != null -> caricamenti(materiale)!!
            disegni -> File(radice, CARTELLA_DISEGNI)
            else -> File(radice, "Video")
        }
        leggiEsiti()   // prima di spostare: se adesso non si leggono, tutto al giro dopo
        val nome = (if (NOME in segnati) File(d, NOME).readText().trim() else "").takeIf(::nomeBuono) ?: d.name.trim().ifEmpty { "New upload" }
        var dest = File(base, nome); var n = 2
        while (esiste(dest)) dest = File(base, "$nome ${n++}")
        val dentro = if (disegni) File(dest, "Photos") else dest
        // prima si sposta, i segni del telefono si tolgono per ultimi; NUOVO viaggia già dentro: a metà non si perde niente
        if (!disegni) File(d, NUOVO).writeText("")
        dentro.parentFile.mkdirs()
        try { Files.move(d.toPath(), dentro.toPath()) } catch (e: Exception) { if (disegni) dest.delete(); throw e }   // delete: solo se è vuota, o il giro dopo la chiamerebbe «Nome 2»
        for (s in listOf(PRONTO, DISEGNI, MATERIALE, NOME)) File(dentro, s).delete()
        // «Isola 2» porta dentro foto che si chiamano ancora «Isola.jpg»: in PhotoCraft due schede con lo stesso nome (#n8h6).
        // Le foto prendono il nome della cartella; una che non si rinomina resta com'è, il caricamento è arrivato lo stesso
        if (disegni && dest.name != nome) for (f in runCatching { figliDi(dentro) }.getOrDefault(emptyList())) {
            val coda = f.name.removePrefix(nome); if (coda == f.name || !Regex("""( \d+)?\.\w+""").matches(coda)) continue
            File(dentro, dest.name + coda).takeIf { !it.exists() }?.let { a -> runCatching { Files.move(f.toPath(), a.toPath()) } }
        }
        return dove(File(dest, "x"), radice).also { segna(Esito(d.name, ESITO_FATTO, it)) }
    }

    /** Copie, anteprime e indice per le voci visibili; le copie che non servono più si tolgono.
     *  [fino]: ora (ms) dopo cui non si fanno più copie né anteprime nuove: le voci restano nell'indice senza, e le fa il
     *  giro dopo. Torna quante ne restano da fare (20/12: 560 .psd arrivati insieme tenevano il giro fermo per ore, e con
     *  lui i disegni caricati dal telefono: «tasca: niente di nuovo» non arrivava mai, l'indice restava quello delle 13:34). */
    fun aggiorna(voci: List<Voce>, convertitore: (Voce, File) -> Boolean = ::converti, fino: Long = Long.MAX_VALUE): Int {
        copie.mkdirs(); anteprime.mkdirs()
        val out = JSONArray(); val tenute = HashSet<String>(); var restano = 0
        for (v in voci) {
            val p = stanzaDi(v) ?: continue
            val id = v.id(); val f = if (v.disegno) File(v.percorso).absoluteFile.parentFile else progettoDi(v)   // Godot: la cartella del gioco (#gd18); disegno: Photos/, la scheda dice <cartella>/<nome>
            val ext = estensioneCopia(v)
            var copia: String? = null
            if (ext != null) {
                // un gioco cambia senza che cambi project.godot: il nome della copia porta lo stampo della cartella (#gd4p)
                val c = File(copie, "$id${RICETTA[ext] ?: ""}${if (ext == "zip") "-" + stampoGioco(f) else ""}.$ext")
                val fallita = File(copie, ".${c.name}.non-riuscita")   // copia fallita (o uccisa dalla memoria): non si riprova ogni 5 min; file cambiato = id nuovo = si riprova (#oom20)
                when {
                    fallita.isFile -> tenute += fallita.name
                    c.isFile -> { copia = c.name; tenute += c.name }
                    System.currentTimeMillis() >= fino -> restano++
                    convertitore(v, c) -> { copia = c.name; tenute += c.name }
                    siLegge(v) -> { runCatching { fallita.writeText(v.percorso + "\n") }; tenute += fallita.name }
                    else -> { fallita.delete(); restano++ }   // il file adesso non si legge (Box caduta): non è «non si può fare»
                }
            }
            // il nome porta la chiave dell'anteprima: file cambiato o ricetta nuova = nome nuovo, e il telefono la riscarica
            // (prima restava «$id.png» per sempre e il telefono teneva la vecchia, #vw18)
            var anteprima: String? = null
            Anteprime.giaFatta(v, prepara = System.currentTimeMillis() < fino)?.let { a ->
                val dst = File(anteprime, "$id-${a.nameWithoutExtension.take(10)}.png")
                // anche quando è cambiata sul PC (rimpicciolita da `Anteprime.stringi`): sulla Box restava la gigante, col suo stesso nome (#n8h6)
                if (!dst.isFile || dst.length() != a.length()) runCatching { val t = File(anteprime, ".${dst.name}.part"); a.copyTo(t, overwrite = true); t.renameTo(dst) }
                if (dst.isFile) { tenute += dst.name; anteprima = dst.name }
            }
            if (anteprima == null && Anteprime.manca(v)) restano++
            out.put(JSONObject().put("id", id).put("rel", File(v.percorso).relativeTo(radice).path).put("programma", p.nome).put("stanza", p.stanza)
                .put("nome", nomeDi(v)).put("cartella", dove(f, radice))
                .put("completato", segni.completato(v.percorso)).put("quando", v.modificato)
                .put("copia", copia ?: JSONObject.NULL).put("anteprima", anteprima ?: JSONObject.NULL)
                .apply { caricamentoDi(v)?.let { c -> put("materiale", dove(File(c, "x"), radice)).put("pezzi", if (v.disegno) 1 else clipDi(c).size) } })
        }
        scriviAtomico(File(dir, "indice.json"), JSONObject().put("aggiornato", System.currentTimeMillis()).put("voci", out).put("esiti", recenti()).toString())
        // le copie di voci ancora nell'indice ma senza copia (rimandata) non ci sono: si tolgono solo quelle di voci sparite
        for (d in listOf(copie, anteprime)) for (x in d.listFiles() ?: emptyArray()) if (x.name !in tenute) x.delete()
        return restano
    }

    companion object {
        /** Ricetta della copia: cambia quando cambia come si fa la copia, così le vecchie si rifanno (glb: colori come in Blender, #tv18). */
        val RICETTA = mapOf("glb" to "-c7")

        fun estensioneCopia(v: Voce): String? {
            if (v.disegno) return "png"   // la copia pulita, grande abbastanza per guardarla al telefono (#dnh8)
            if (File(v.percorso).isDirectory) return null
            return when (programmaDi(v.percorso)?.nome) {
                "Blender" -> "glb"; "Aseprite" -> "gif"; "PhotoCraft" -> "png"; "DesignCraft" -> "pdf"; "Godot" -> "zip"; else -> null
            }
        }

        /** Cartelle che non sono il gioco: la storia, la cache di Godot, le esportazioni. Le stesse di esporta-gioco.py. */
        val FUORI_DAL_GIOCO = setOf(".git", ".godot", "build", "export", "exports", "dist", "node_modules", "__pycache__")

        /** Lo stampo di un gioco: quanti file ha e quando è cambiato l'ultimo (date e nomi, mai il contenuto). Cambia = copia nuova. */
        fun stampoGioco(gioco: File): String {
            var quanti = 0; var ultimo = 0L
            fun giro(d: File) { for (x in d.listFiles() ?: return) if (x.isDirectory) { if (x.name !in FUORI_DAL_GIOCO) giro(x) } else { quanti++; ultimo = maxOf(ultimo, x.lastModified()) } }
            giro(gioco)
            return hash("$quanti|$ultimo").take(8)
        }

        /** La copia leggibile dal telefono, fatta coi programmi veri; .part finché non è intera (un troncato non prende il nome). */
        fun converti(v: Voce, out: File): Boolean {
            val part = File(out.parentFile, ".${out.name}.part.${out.extension}")
            if (!v.disegno && Pesante.troppoGrande(v.percorso)) return false   // oltre il tetto: niente copia, si segna fallita (#dr66)
            val cmd = when (out.extension) {
                "glb" -> listOf("blender", "-b", "--python", scriptColori().path, "--", v.percorso, part.path)
                "gif" -> listOf("aseprite", "-b", v.percorso, "--save-as", part.path)
                "png" -> listOf("magick", sorgente(v) + "[0]") + (if (v.disegno) listOf("-auto-orient") else emptyList()) + listOf("-resize", "2048x2048>", part.path)
                "pdf" -> designcraftCli(v.percorso, part)
                // il gioco esportato per il web da una copia, con Godot (#gd4p): la cartella vera non si tocca
                "zip" -> listOf("python3", Anteprime.risorsa("esporta-gioco.py").path, v.percorso, part.path)
                else -> return false
            }
            // uno per volta, RAM a tetto duro; il testimone «non-riuscita» resta se il giro muore a metà (#dr66)
            return Pesante.esegui(cmd, part, out, 10, TimeUnit.MINUTES, testimone = File(out.parentFile, ".${out.name}.non-riuscita"))
        }

        /** colori-3d.py (risorsa): ogni superficie col colore che ha in Blender, poi l'export glTF. */
        fun scriptColori(): File = Anteprime.risorsa("colori-3d.py").also { Anteprime.risorsa("apri-3d.py") }   // lo esegue, da accanto
    }
}

/** Dove sta un progetto, per la scheda del telefono: la cartella dentro Projects, dentro la Box (Material/…, #up20),
 *  o «PC: ~/…» per un gioco che vive sul PC (#gd18). */
fun dove(f: File, radice: File): String {
    val box = radice.absoluteFile.parentFile
    return when {
        f.path.startsWith(radice.absolutePath + "/") -> f.parentFile.relativeTo(radice).path
        box != null && f.absolutePath.startsWith(box.path + "/") -> f.absoluteFile.parentFile.relativeTo(box).path
        else -> "PC: " + f.parent.replaceFirst(System.getProperty("user.home"), "~")
    }
}

/** Il caricamento dal telefono a cui appartiene una voce (#up20): la cartella del disegno, o quella dei video in Material/Uploads. */
fun caricamentoDi(v: Voce): File? = when {
    v.disegno -> cartellaDisegno(File(v.percorso))
    v.cartella && File(v.percorso).parentFile?.name == CARICAMENTI -> File(v.percorso)
    // aperto in FilmCraft (#fc18): il suo progetto; con più .fcproj solo l'ultimo, o il telefono conterebbe le clip due volte
    v.percorso.endsWith(".fcproj", true) -> File(v.percorso).parentFile?.takeIf { it.parentFile?.name == CARICAMENTI && progettoDiClip(it.listFiles())?.path == v.percorso }
    else -> null
}

/** In `.copie-da-fare`: il giro interrotto doveva rileggere Projects, non solo finire le copie. */
private const val RILEGGI = "rileggi"

/** Un giro senza finestra (timer): rilegge Projects, fa ciò che il telefono ha chiesto, porta i video, aggiorna la tasca. */
fun giroTasca(argomenti: Array<String> = emptyArray()): Int {
    val r = Impostazioni.cartella() ?: run { System.err.println("nessuna cartella dei progetti scelta"); return 2 }
    val dir = Impostazioni.tasca() ?: run { System.err.println("nessuna tasca nelle impostazioni"); return 2 }
    val lock = File(cartellaCache(), "tasca.lock")
    java.io.RandomAccessFile(lock, "rw").channel.use { ch ->
        val l = ch.tryLock() ?: run { println("un altro giro è in corso"); return 0 }
        try {
            val m = Impostazioni.materiale(r)
            val t = Tasca(r, dir, m)
            // ogni passo per sé: se uno inciampa sulla Box lo dice, e gli altri vanno avanti
            fun passo(cosa: String, fai: () -> List<String>): List<String> =
                try { fai() } catch (e: Exception) { println("tasca: $cosa al prossimo giro: ${e.message}"); emptyList() }
            val fatte = passo("richieste", t::eseguiAzioni).onEach(::println)
            val arrivati = passo("caricamenti", t::portaCaricati).onEach { println("arrivato: $it") }
            val disegnati = passo("disegni") { disegna(r, m) }.onEach { println("disegno: $it") }
            val rimaste = File(dir, ".copie-da-fare")   // il giro prima ha lasciato qualcosa da fare: si continua, senza aspettare la mezz'ora
            // ogni 5 minuti costa poco: si rilegge Projects (un minuto di Box) solo se qualcosa è cambiato o ogni mezz'ora
            val i = Indice(r)
            // conta anche l'età dell'elenco: indice.json si riscrive pure senza rileggere (copie rimaste, caricamenti), e con le copie
            // in coda per ore la mezz'ora non scadeva mai (#gz18: i giochi restavano senza versione)
            val fresco = System.currentTimeMillis() - minOf(File(dir, "indice.json").lastModified(), i.quando()) < 30 * 60_000L
            // solo caricamenti, disegni o copie da finire: Projects non è cambiata, si tiene l'elenco letto da poco (minuti di Box
            // risparmiati: con 1476 progetti la rilettura teneva il caricamento fuori dall'indice 8 minuti, #up20); ogni mezz'ora,
            // o dopo una richiesta del telefono (rinomina, cestino), si rilegge tutto
            val rilegge = fatte.isNotEmpty() || !fresco || "--subito" in argomenti || runCatching { rimaste.readText() }.getOrNull() == RILEGGI
            if (!rilegge && arrivati.isEmpty() && disegnati.isEmpty() && !rimaste.isFile) { println("tasca: niente di nuovo"); return 0 }
            rimaste.writeText(if (rilegge) RILEGGI else "0")   // da subito: un giro interrotto da qui in poi lo riprende il prossimo
            // ciò che non si legge non è vuoto: l'indice e le copie del telefono restano quelli di prima
            val tutte = try {
                t.segni.leggi()   // non letti = le cartelle nascoste arriverebbero al telefono
                t.leggiEsiti()
                val carta = disegni(r, m); val clip = clipEProgetti(r, m)
                val voci = (if (rilegge) null else i.salvato()) ?: i.rileggi(t.segni.nascoste, altre = Impostazioni.altre(), materiale = m) ?: return 1
                if (!r.isDirectory) throw IOException("${r.path} is not connected")   // smontata a metà: le cartelle «non ci sono» più
                // copie nell'ordine in cui servono: i disegni (li si aspetta col telefono in mano), poi dal più nuovo
                (carta + (clip + voci).distinctBy { it.percorso }.sortedByDescending { it.modificato }).filter { !t.segni.nascosto(it.percorso) }
            } catch (e: Exception) { println("tasca: giro saltato, il telefono tiene l'elenco di prima: ${e.message}"); return 0 }
            // prima l'indice con ciò che è già pronto (il telefono vede subito disegni, nomi, cestinate), poi le copie nuove
            // per al massimo 3 minuti; il resto al giro dopo (5 min): mai più un giro di ore
            rimaste.writeText("${t.aggiorna(tutte, convertitore = { _, _ -> false }, fino = 0L)}")
            val restano = t.aggiorna(tutte, fino = System.currentTimeMillis() + GIRO_COPIE_MS)
            if (restano > 0) rimaste.writeText("$restano") else rimaste.delete()
            println("tasca: ${tutte.size} progetti" + if (restano > 0) ", $restano copie al prossimo giro" else "")
        } finally { l.release() }
    }
    return 0
}
