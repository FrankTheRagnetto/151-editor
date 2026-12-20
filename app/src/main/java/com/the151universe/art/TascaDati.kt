package com.the151universe.art

import org.json.JSONObject

/**
 * La tasca, parte pura: l'elenco dei progetti che il PC prepara in `tasca/indice.json` e le richieste che il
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

    /** Stanze solo da guardare : immagine, nome, ✓; niente richieste al PC. */
    fun soloGuarda(programma: String) = programma == "Godot"

    class Voce(val id: String, val rel: String, val programma: String, val nome: String, val cartella: String,
               val completato: Boolean, val quando: Long, val copia: String?, val anteprima: String?) {
        fun con(nome: String = this.nome, completato: Boolean = this.completato) =
            Voce(id, rel, programma, nome, cartella, completato, quando, copia, anteprima)
    }

    /** Una richiesta già scritta per il PC e già vera sullo schermo («Move to Trash» deve togliere la scheda subito).
     *  Si applica a ogni indice che arriva, finché l'indice del PC non la mostra fatta: niente scheda che torna indietro. */
    class Attesa(val tipo: String, val rel: String, val nuovo: String = "", val si: Boolean = false)

    /** Il PC l'ha già fatta (o il file non c'è più): l'attesa si può dimenticare. */
    fun fatta(a: Attesa, i: Indice): Boolean {
        val v = i.voci.firstOrNull { it.rel == a.rel } ?: return true
        return a.tipo == "completato" && v.completato == a.si
    }

    /** L'indice come lo vede chi ha appena chiesto: cestinate via, rinominate col nome nuovo, completati girati. */
    fun conAttese(i: Indice, attese: List<Attesa>): Indice = if (attese.isEmpty()) i else Indice(i.aggiornato, i.voci.mapNotNull { v ->
        attese.fold<Attesa, Voce?>(v) { x, a ->
            if (x == null || x.rel != a.rel) x else when (a.tipo) {
                "cestina" -> null; "rinomina" -> x.con(nome = a.nuovo.trim()); "completato" -> x.con(completato = a.si); else -> x
            }
        }
    })

    class Indice(val aggiornato: Long, val voci: List<Voce>)

    fun leggi(testo: String): Indice {
        val j = JSONObject(testo)
        val a = j.getJSONArray("voci")
        fun JSONObject.forse(k: String) = if (isNull(k)) null else optString(k).ifEmpty { null }
        return Indice(j.optLong("aggiornato"), (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            Voce(o.getString("id"), o.getString("rel"), o.getString("programma"), o.getString("nome"), o.optString("cartella"),
                o.optBoolean("completato"), o.optLong("quando"), o.forse("copia"), o.forse("anteprima"))
        })
    }

    enum class Filtro(val nome: String) { DAFARE("To do"), COMPLETATI("Completed"), TUTTI("All") }

    fun libreria(i: Indice, programma: String, filtro: Filtro, cerca: String = ""): List<Voce> =
        i.voci.filter { it.programma == programma }
            .filter { filtro == Filtro.TUTTI || (filtro == Filtro.COMPLETATI) == it.completato }
            .filter { cerca.isBlank() || it.rel.contains(cerca.trim(), ignoreCase = true) }
            .sortedByDescending { it.quando }

    /** Che visore serve per la copia: «3d», «immagine», «pdf», o null (nessuna copia: solo il nome). */
    fun visore(v: Voce): String? = when (v.copia?.substringAfterLast('.')?.lowercase()) {
        "glb" -> "3d"; "gif", "png", "jpg", "webp" -> "immagine"; "pdf" -> "pdf"; else -> null
    }

    /**
     * La misura in cui l'anteprima si disegna nella scheda:
     * mai ingrandita col filtro. Pixel art (Aseprite) = il multiplo intero più grande che entra (pixel netti, tutti uguali);
     * il resto resta com'è e la scheda la rimpicciolisce soltanto (CENTER_INSIDE): è il PC a farla grande abbastanza.
     */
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

    /** Un nome di file da telefono reso sicuro per la Box (le clip hanno nomi della galleria). */
    fun nomeFile(n: String): String = n.replace(Regex("[\\u0000-\\u001f/\\\\]"), "_").trim().trimStart('.').ifEmpty { "clip" }.take(120)
}
