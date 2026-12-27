package com.the151universe.art.pc

import java.io.File

/**
 * Le cartelle di clip arrivate dal telefono (#ph18, #up20, #fc18): finché non hanno un .fcproj sono un «To do» di FilmCraft, poi il
 * loro progetto. In Material/Uploads/<nome>, le prime in Projects/Video/<nome>. Come si aprono: [montaClip] (Porta.kt).
 */
const val NUOVO = ".151-editor-nuovo"   // il segno: questa cartella di video viene dal telefono
private val VIDEO = setOf("mp4", "mov", "m4v", "mkv", "webm", "avi", "3gp")

/** Le cartelle di video arrivate dal telefono (segno [NUOVO], ancora senza .fcproj): voci di FilmCraft da aprire con le clip dentro.
 *  In Projects/Video (i primi) e in Material/Uploads (#up20). */
fun daMontare(radice: File, materiale: File? = null): List<Voce> = clipEProgetti(radice, materiale).filter { it.cartella }

/** Come [daMontare], più i .fcproj delle cartelle già aperte in FilmCraft (#fc18): l'indice li trova solo al giro dopo, così la
 *  scheda non sparisce mai. Chi le unisce all'indice toglie i doppioni per percorso. Una cartella che non si legge lancia. */
fun clipEProgetti(radice: File, materiale: File? = null): List<Voce> =
    (listOf(File(radice, "Video")) + listOfNotNull(caricamenti(materiale))).flatMap(::figliDi)
        .filter { it.isDirectory && esiste(File(it, NUOVO)) }.flatMap { d ->
            figliDi(d).filter(::eProgettoFilmcraft).map { Voce(it.absolutePath, it.lastModified(), it.length()) }
                .ifEmpty { listOf(Voce(d.absolutePath, d.lastModified(), 0, cartella = true)) }
        }

private fun eProgettoFilmcraft(f: File) = f.isFile && !f.name.startsWith(".") && f.name.endsWith(".fcproj", true)

/** Il progetto FilmCraft di una cartella di clip: l'ultimo salvato, null se non c'è ancora. */
fun progettoDiClip(figli: Array<File>?): File? = (figli ?: emptyArray()).filter(::eProgettoFilmcraft).maxByOrNull { it.lastModified() }

/** Cosa va nel cestino con [f]: per il progetto di una cartella di clip (segno [NUOVO]) la cartella intera, o le clip tornerebbero «To do»;
 *  con altri .fcproj accanto solo il suo file, gli altri restano. Legge la Box solo per i .fcproj. */
fun daCestinare(f: File): File {
    if (!f.name.endsWith(".fcproj", true)) return f
    val figli = figliDi(f.absoluteFile.parentFile)
    return if (figli.any { it.name == NUOVO } && figli.count(::eProgettoFilmcraft) == 1) f.absoluteFile.parentFile else f
}

/** Per il menu ⋯: [daCestinare] fuori dal disegno, poi (cosa, è una cartella) per il dialogo, che così dice la verità.
 *  Box muta: si chiede del file solo, e a dire com'è andata pensa il cestino. */
fun chiediCestino(f: File, chiedi: (Pair<File, Boolean>) -> Unit): Thread =
    kotlin.concurrent.thread(isDaemon = true) { runCatching { daCestinare(f) }.getOrDefault(f).let { chiedi(it to (it != f)) } }

fun clipDi(d: File): List<String> = clipDi(d.listFiles() ?: emptyArray())
fun clipDi(figli: Array<File>): List<String> = figli.filter { it.isFile && it.extension.lowercase() in VIDEO }.sortedBy { it.name }.map { it.absolutePath }
