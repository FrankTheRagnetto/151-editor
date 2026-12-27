package com.the151universe.art

import org.json.JSONObject

/**
 * La tasca (#ph18), parte pura: l'elenco dei progetti che il PC prepara in `tasca/indice.json` e le richieste che il
 * telefono gli lascia in `tasca/azioni/`. Il telefono non tocca mai Projects: guarda le copie e chiede al PC.
 */
object TascaDati {
    /** Le sei porte, nello stesso ordine del PC; icona = assets/tasca/<icona>.png. */
    class Porta(val programma: String, val stanza: String, val icona: String)
    val PORTE = listOf(
        Porta("FilmCraft", "Video", "filmcraft"), Porta("PhotoCraft", "Photo", "photocraft"),
        Porta("DesignCraft", "Design", "designcraft"), Porta("Aseprite", "Pixel", "aseprite"), Porta("Blender", "3D", "blender"),
        Porta("Godot", "Games", "godot"),
    )

    /** Cosa si può caricare (#up20, 20/12: «choose what app it's gonna be for»): per quale programma, come si chiama
     *  sullo schermo, cosa si sceglie nel selettore. Un tipo nuovo di materiale = una riga qui (e il PC sa già dove metterlo). */
    class Tipo(val programma: String, val titolo: String, val spiega: String, val pezzo: String, val pezzi: String, val disegni: Boolean)
    val TIPI = listOf(
        Tipo("PhotoCraft", "Drawings", "Photos of your paper drawings. The PC keeps an exact copy, every line.", "drawing", "drawings", disegni = true),
        Tipo("FilmCraft", "Videos", "Clips to edit together. They wait in FilmCraft as one project.", "video", "videos", disegni = false),
    )
    fun tipo(programma: String) = TIPI.firstOrNull { it.programma == programma }

    /** Stanze solo da guardare (#gd18, 18/12: «just a viewer thing»): immagine, nome, ✓; niente richieste al PC. */
    fun soloGuarda(programma: String) = programma == "Godot"

    /** Questa scheda si guarda e basta: un gioco, uno ancora in arrivo, o un file fuori da Projects e dai caricamenti (le
     *  «altre» cartelle del PC): lì il PC rifiuta ogni richiesta (Tasca.esegui), offrirla sarebbe una bugia (#n8h6). */
    fun soloGuarda(v: Voce) = soloGuarda(v.programma) || v.rel.isEmpty() || v.rel.startsWith("/") ||
        (v.rel.startsWith("../") && v.materiale == null && !v.rel.contains("/Uploads/"))

    /** Perché il tocco non apre niente: una frase vera prima e dopo l'arrivo sul PC (#n8h6: diceva «it opens here in a few
     *  minutes» anche per i video, che sul telefono non si aprono mai). */
    fun perche(v: Voce): String = when {
        v.programma == "FilmCraft" -> "Video projects open on the PC."
        v.rel.isEmpty() -> "On its way to the PC: it opens here in a few minutes."
        soloGuarda(v.programma) -> "Games open in Godot on the PC."
        else -> "There's no phone copy of this one: it opens on the PC."
    }

    /** «1 project», «3 projects». */
    fun quanti(n: Int) = "$n ${if (n == 1) "project" else "projects"}"

    /** L'ultimo elenco del PC: di oggi l'ora, di un altro giorno anche la data (PC spento da tre giorni ≠ oggi). */
    fun aggiornato(quando: Long, adesso: Long): String {
        fun f(come: String, t: Long) = java.text.SimpleDateFormat(come, java.util.Locale.ENGLISH).format(java.util.Date(t))
        return if (f("yyyyMMdd", quando) == f("yyyyMMdd", adesso)) "Updated by the PC at ${f("HH:mm", quando)}"
            else "Updated by the PC on ${f("d MMM, HH:mm", quando)}"
    }

    /** Una foto di disegno in un formato che il PC non apre (HEIC, HEIF, AVIF, GIF…): il telefono la gira in JPEG. jpg, png e
     *  webp mai: vanno byte per byte (scelta: copia fedele, ogni linea). Tipo e nome muti = com'è. */
    fun daConvertire(mime: String?, nome: String?): Boolean {
        val t = mime?.lowercase()?.substringBefore(';')?.trim()?.takeIf { it.startsWith("image/") && it != "image/*" }?.removePrefix("image/")
            ?: nome?.substringAfterLast('.', "")?.lowercase()?.ifEmpty { null } ?: return false
        return t !in setOf("jpeg", "jpg", "pjpeg", "png", "x-png", "webp")
    }

    /** [materiale]: il caricamento a cui appartiene (Material/Uploads/<nome>, #up20), [pezzi]: quanti file vi porta. */
    class Voce(val id: String, val rel: String, val programma: String, val nome: String, val cartella: String,
               val completato: Boolean, val quando: Long, val copia: String?, val anteprima: String?,
               val materiale: String? = null, val pezzi: Int = 0) {
        fun con(nome: String = this.nome, completato: Boolean = this.completato) =
            Voce(id, rel, programma, nome, cartella, completato, quando, copia, anteprima, materiale, pezzi)
    }

    /** Una richiesta già scritta per il PC e già vera sullo schermo (#ap18: «Move to Trash» deve togliere la scheda subito).
     *  Si applica a ogni indice che arriva, finché il PC non dice com'è finita ([finita]): niente scheda che torna indietro.
     *  [nome]: come si chiamava la scheda, per dire un rifiuto. [file]: il nome del file in tasca/azioni/, la chiave del suo esito.
     *  [scritta]: è arrivata sulla Box; solo queste si salvano ([jsonAttese]). */
    class Attesa(val tipo: String, val rel: String, val nuovo: String = "", val si: Boolean = false, val nome: String = "",
                 val file: String = "", var scritta: Boolean = false) {
        /** Quando è stata chiesta (ms), dal nome del file ([nomeAzione]). */
        val quando: Long? get() = file.substringBefore('-').toLongOrNull()
    }

    /** Come è finita una richiesta, o un caricamento ([file] = la sua cartella): lo dice il PC in indice.json (Tasca.kt). */
    class Esito(val file: String, val esito: String, val rel: String = "", val nuovoRel: String? = null)

    /** I codici degli esiti, uguali in Tasca.kt del PC (il muro di test.sh li confronta). */
    const val ESITO_FATTO = "fatto"
    const val ESITO_C_E_GIA = "c'è già"
    const val ESITO_NOME = "nome non valido"
    const val ESITO_SPARITO = "non c'è più"
    const val ESITO_SOLO_GUARDA = "solo da guardare"
    const val ESITO_ALTRO = "altro"

    /** Oltre, non si aspetta più: è quanto il PC tiene gli esiti. */
    const val SETTE_GIORNI = 7 * 86_400_000L

    /** L'attesa si può dimenticare: il PC ha dato il SUO esito. Così fra due richieste sullo stesso progetto vale sempre l'ultima
     *  (Complete, poi To do: un indice arrivato in mezzo dice già «To do», ma il PC deve ancora fare Complete). */
    fun finita(a: Attesa, i: Indice, adesso: Long): Boolean = adesso - (a.quando ?: adesso) > SETTE_GIORNI ||
        (i.esiti?.any { it.file == a.file } ?: fatta(a, i))

    /** La regola per un PC che non manda ancora gli esiti: l'ha già fatta, o il file non c'è più. */
    fun fatta(a: Attesa, i: Indice): Boolean {
        val v = i.voci.firstOrNull { it.rel == a.rel } ?: return true
        return a.tipo == "completato" && v.completato == a.si
    }

    /** Cosa dire se il PC l'ha rifiutata; null = fatta, o non si sa. */
    fun rifiuto(a: Attesa, i: Indice): String? {
        val e = i.esiti?.firstOrNull { it.file == a.file }?.esito?.takeIf { it != ESITO_FATTO } ?: return null
        val cosa = when (a.tipo) {
            "rinomina" -> "rename “${a.nome}”"; "cestina" -> "move “${a.nome}” to the Trash"
            else -> "mark “${a.nome}” as ${if (a.si) "completed" else "to do"}"
        }
        return "Couldn't $cosa: " + when (e) {
            ESITO_C_E_GIA -> "there's already a project with that name."; ESITO_NOME -> "that name can't be used."
            ESITO_SPARITO -> "it isn't there anymore."; ESITO_SOLO_GUARDA -> "on the phone you can only look at it."
            else -> "the PC couldn't do it."
        }
    }

    /** Il percorso di oggi del progetto di [a]: se una rinomina prima di lei è già fatta, quello nuovo (come fa il PC). */
    private fun relDi(a: Attesa, i: Indice): String = if (i.esiti.isNullOrEmpty() || i.voci.any { it.rel == a.rel }) a.rel
        else i.esiti.fold(a.rel) { r, e -> if (e.rel == r && e.nuovoRel != null) e.nuovoRel else r }

    /** L'indice come lo vede chi ha appena chiesto: cestinate via, rinominate col nome nuovo, completati girati. */
    fun conAttese(i: Indice, attese: List<Attesa>): Indice = if (attese.isEmpty()) i else attese.map { it to relDi(it, i) }.let { con ->
        Indice(i.aggiornato, i.voci.mapNotNull { v ->
            con.fold<Pair<Attesa, String>, Voce?>(v) { x, (a, rel) ->
                if (x == null || x.rel != rel) x else when (a.tipo) {
                    "cestina" -> null; "rinomina" -> x.con(nome = a.nuovo.trim()); "completato" -> x.con(completato = a.si); else -> x
                }
            }
        }, i.esiti)
    }

    /** Le attese sul disco del telefono: chiusa l'app, la scheda non torna indietro e un rifiuto si dice lo stesso. */
    fun jsonAttese(lista: List<Attesa>): String = org.json.JSONArray(lista.filter { it.scritta }.map { a ->
        JSONObject().put("tipo", a.tipo).put("rel", a.rel).put("nuovo", a.nuovo).put("si", a.si).put("nome", a.nome).put("file", a.file)
    }).toString()

    fun leggiAttese(testo: String): List<Attesa> = org.json.JSONArray(testo).let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            Attesa(o.getString("tipo"), o.getString("rel"), o.optString("nuovo"), o.optBoolean("si"), o.optString("nome"), o.getString("file"), scritta = true)
        }
    }

    /** [esiti]: null = un PC che non li manda ancora. */
    class Indice(val aggiornato: Long, val voci: List<Voce>, val esiti: List<Esito>? = null)

    /**
     * Materiale appena caricato che il PC non ha ancora messo nell'indice (#dnh8, #up20): sullo schermo SUBITO, fra i
     * caricamenti, con la prima foto (o un fotogramma) del telefono come anteprima ([anteprima] = file in cache). Esce quando
     * il PC dà l'esito della sua [cartella] in tasca/caricati/ (unica: due «Isola» di fila escono ognuna col suo), o dopo 7
     * giorni. Senza esiti (PC vecchio) o senza cartella (caricato prima della 0.69): quando l'indice ha un caricamento con
     * quel nome arrivato dopo [inizio] (il PC chiama «Nome 2» un nome già preso: vale anche quello).
     */
    class InArrivo(val nome: String, val inizio: Long, val quante: Int, val anteprima: String?, val programma: String = "PhotoCraft",
                   val cartella: String = "")

    private fun suo(materiale: String?, nome: String) = materiale != null &&
        (materiale.endsWith("/$nome") || materiale.substringAfterLast('/').let { it.startsWith("$nome ") && it.removePrefix("$nome ").all(Char::isDigit) })

    fun arrivato(a: InArrivo, i: Indice, adesso: Long): Boolean = adesso - a.inizio > SETTE_GIORNI ||
        if (i.esiti != null && a.cartella.isNotEmpty()) i.esiti.any { it.file == a.cartella }
        else i.voci.any { it.rel.isNotEmpty() && (suo(it.materiale, a.nome) || suo(it.materiale, a.cartella)) && it.quando >= a.inizio - 120_000L }

    /** La scheda di un caricamento in arrivo: niente rel (non si sceglie, non si chiede niente al PC), niente copia. */
    fun voceInArrivo(a: InArrivo) = Voce("arrivo-${a.inizio}", "", a.programma, a.nome, "on its way to the PC",
        false, a.inizio, null, a.anteprima, materiale = "arrivo/${a.inizio}/${a.nome}", pezzi = a.quante)

    fun conInArrivo(i: Indice, lista: List<InArrivo>): Indice = if (lista.isEmpty()) i else Indice(i.aggiornato, i.voci + lista.map(::voceInArrivo), i.esiti)

    /** Un caricamento sullo schermo «Upload material»: le voci di una cartella di Material/Uploads, messe insieme. */
    class Caricamento(val cartella: String, val nome: String, val programma: String, val pezzi: Int, val quando: Long,
                      val anteprima: String?, val inArrivo: Boolean)

    /** I caricamenti, il più nuovo per primo: le voci dell'indice con [Voce.materiale], una scheda per cartella. */
    fun caricamenti(i: Indice): List<Caricamento> = i.voci.filter { it.materiale != null }.groupBy { it.materiale!! }.map { (c, vv) ->
        val arrivo = vv.any { it.rel.isEmpty() }
        Caricamento(c, if (arrivo) vv[0].nome else c.substringAfterLast('/'), vv[0].programma, vv.sumOf { maxOf(it.pezzi, 1) },
            vv.maxOf { it.quando }, vv.firstNotNullOfOrNull { it.anteprima }, arrivo)
    }.sortedByDescending { it.quando }

    /** «PhotoCraft · 1 drawing», «FilmCraft · 3 videos». */
    fun riga(c: Caricamento): String {
        val t = tipo(c.programma)
        return c.programma + (if (t == null) "" else " · ${c.pezzi} ${if (c.pezzi == 1) t.pezzo else t.pezzi}")
    }

    fun jsonInArrivo(lista: List<InArrivo>): String = org.json.JSONArray(lista.map { a ->
        JSONObject().put("nome", a.nome).put("inizio", a.inizio).put("quante", a.quante).put("anteprima", a.anteprima ?: JSONObject.NULL).put("programma", a.programma).put("cartella", a.cartella)
    }).toString()

    fun leggiInArrivo(testo: String): List<InArrivo> = org.json.JSONArray(testo).let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            InArrivo(o.getString("nome"), o.getLong("inizio"), o.optInt("quante", 1), if (o.isNull("anteprima")) null else o.optString("anteprima").ifEmpty { null },
                o.optString("programma").ifEmpty { "PhotoCraft" }, o.optString("cartella"))
        }
    }

    fun leggi(testo: String): Indice {
        val j = JSONObject(testo)
        val a = j.getJSONArray("voci")
        fun JSONObject.forse(k: String) = if (isNull(k)) null else optString(k).ifEmpty { null }
        return Indice(j.optLong("aggiornato"), (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            Voce(o.getString("id"), o.getString("rel"), o.getString("programma"), o.getString("nome"), o.optString("cartella"),
                o.optBoolean("completato"), o.optLong("quando"), o.forse("copia"), o.forse("anteprima"), o.forse("materiale"), o.optInt("pezzi"))
        }, j.optJSONArray("esiti")?.let { e -> (0 until e.length()).map { e.getJSONObject(it) }.map { o ->
            Esito(o.getString("file"), o.optString("esito"), o.optString("rel"), o.forse("nuovoRel")) } })
    }

    enum class Filtro(val nome: String) { DAFARE("To do"), COMPLETATI("Completed"), TUTTI("All") }

    /** Le schede di una stanza; la ricerca guarda il percorso e il nome sulla scheda, come il PC (Stanza.kt, #n8h6). */
    fun libreria(i: Indice, programma: String, filtro: Filtro, cerca: String = ""): List<Voce> =
        i.voci.filter { it.programma == programma }
            .filter { filtro == Filtro.TUTTI || (filtro == Filtro.COMPLETATI) == it.completato }
            .filter { cerca.isBlank() || cerca.trim().let { q -> it.rel.contains(q, ignoreCase = true) || it.nome.contains(q, ignoreCase = true) } }
            .sortedByDescending { it.quando }

    /** Filtro o ricerca non lasciano schede: una ricerca senza risultati lo dice; se quel che si cerca c'è sotto l'altro filtro
     *  ([altrove] quanti) lo dice, come il PC (Stanza.kt `fraseNiente`, #n8h6). */
    fun niente(cerca: String, filtro: Filtro = Filtro.TUTTI, altrove: Int = 0): String {
        if (cerca.isBlank()) return "Nothing here."
        val q = cerca.trim()
        if (altrove == 0 || filtro == Filtro.TUTTI) return "No project matches “$q”."
        val altro = if (filtro == Filtro.DAFARE) Filtro.COMPLETATI else Filtro.DAFARE
        return "No project matches “$q” in ${filtro.nome}: $altrove in ${altro.nome}."
    }

    /** Che visore serve per la copia: «3d», «immagine», «pdf», o null (nessuna copia: solo il nome). */
    fun visore(v: Voce): String? = when (v.copia?.substringAfterLast('.')?.lowercase()) {
        "glb" -> "3d"; "gif", "png", "jpg", "webp" -> "immagine"; "pdf" -> "pdf"; "zip" -> "gioco"; else -> null
    }

    /** Un file del gioco si chiede per nome semplice (index.js, index.wasm…): mai una cartella, mai «..» (#gd4p). */
    fun nomeDiGioco(nome: String) = nome.isNotEmpty() && !nome.startsWith(".") && nome.all { it.isLetterOrDigit() || it in "._-" }

    /** Il tipo con cui il visore lo dà al gioco: il .wasm col suo, o il motore non parte. */
    fun tipoDiGioco(nome: String) = when (nome.substringAfterLast('.').lowercase()) {
        "html" -> "text/html"; "js" -> "text/javascript"; "wasm" -> "application/wasm"; "png" -> "image/png"; "json" -> "application/json"
        else -> "application/octet-stream"
    }

    /** La misura che il gioco dichiara (`tasca.json` nello zip: {"largo":1280,"alto":720}); illeggibile = largo, come quasi tutti. */
    fun misuraGioco(testo: String?): Pair<Int, Int> = runCatching { JSONObject(testo ?: "").let { it.getInt("largo") to it.getInt("alto") } }
        .getOrNull()?.takeIf { it.first > 0 && it.second > 0 } ?: (16 to 9)

    /** Lo zip del gioco in [dir]: solo file dal nome semplice (uno zip non scrive mai fuori dalla sua cartella); intero o niente:
     *  prima in una cartella provvisoria, poi il nome vero. Falso = zip rotto o senza index.html. */
    fun apriZip(zip: java.io.File, dir: java.io.File): Boolean = runCatching {
        val tmp = java.io.File(dir.parentFile, ".${dir.name}.part"); tmp.deleteRecursively(); tmp.mkdirs()
        java.util.zip.ZipInputStream(zip.inputStream().buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory || !nomeDiGioco(e.name)) continue
                java.io.File(tmp, e.name).outputStream().use { z.copyTo(it) }
            }
        }
        dir.deleteRecursively()
        (java.io.File(tmp, "index.html").isFile && tmp.renameTo(dir)).also { if (!it) tmp.deleteRecursively() }
    }.getOrDefault(false)

    /**
     * La misura in cui l'anteprima si disegna nella scheda (#vw18, S24 18/12: «some previews are blurry… very small pictures»):
     * mai ingrandita col filtro. Pixel art (Aseprite) = il multiplo intero più grande che entra (pixel netti, tutti uguali);
     * il resto resta com'è e la scheda la rimpicciolisce soltanto (CENTER_INSIDE): è il PC a farla grande abbastanza.
     */
    /** Un'anteprima più grande di [LATO_ANTEPRIMA] px per lato si legge un punto ogni N (potenza di 2, come vuole Android): intera
     *  occuperebbe più memoria di quanta Android ne dà a un'immagine e l'app si chiudeva (DesignCraft, uno striscione, #n8h6).
     *  Fino al tetto resta 1: la pixel art non perde un punto. */
    fun unoOgni(w: Int, h: Int): Int { var n = 1; while (w / n > LATO_ANTEPRIMA || h / n > LATO_ANTEPRIMA) n *= 2; return n }
    const val LATO_ANTEPRIMA = 2048

    fun misuraAnteprima(w: Int, h: Int, boxW: Int, boxH: Int, programma: String): Pair<Int, Int> {
        if (programma != "Aseprite" || w <= 0 || h <= 0) return w to h
        val k = minOf(boxW / w, boxH / h).coerceAtLeast(1)
        return w * k to h * k
    }

    /** Un nome nuovo accettabile: niente barre, niente punto iniziale, non vuoto. */
    fun nomeBuono(n: String) = n.trim().let { it.isNotEmpty() && !it.contains('/') && !it.startsWith(".") && it.length <= 120 }

    /** Il JSON che il PC legge in tasca/azioni/ (Tasca.esegui). */
    fun json(a: Attesa): String = JSONObject().put("tipo", a.tipo).put("rel", a.rel).apply {
        if (a.tipo == "rinomina") put("nuovo", a.nuovo.trim())
        if (a.tipo == "completato") put("si", a.si)
    }.toString()

    /** Il nome del file della richiesta: in ordine di tempo (il PC le fa in ordine di nome). */
    fun nomeAzione(adesso: Long, caso: String) = "%013d-%s.json".format(adesso, caso)

    /** Un nome di file da telefono reso sicuro per la Box (le clip hanno nomi della galleria): «?» e «*» per jsch sono jolly
     *  e il caricamento si fermava; troppo lungo si accorcia il nome, mai l'estensione (senza, il PC ignora il file). La Box
     *  vuole ≤255 byte, e intorno ci vanno «.», «.part» e un numero. */
    fun nomeFile(n: String): String {
        val s = n.replace(Regex("[\\u0000-\\u001f/\\\\?*]"), "_").trim().trimStart('.').ifEmpty { "clip" }
        val est = Regex("\\.[A-Za-z0-9]{1,5}$").find(s)?.value ?: ""
        var corpo = s.dropLast(est.length).take(120 - est.length)
        while ((corpo + est).toByteArray().size > 200) corpo = corpo.dropLast(1)
        if (corpo.isNotEmpty() && corpo.last().isHighSurrogate()) corpo = corpo.dropLast(1)   // mai mezza emoji
        return corpo.trimEnd() + est
    }
}
