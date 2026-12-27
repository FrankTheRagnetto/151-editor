import java.time.Duration
// 151 Editor per PC = la porta ai programmi veri (#8ahp, piano ~/work/151-editor-porta.md).
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin { jvmToolchain(21) }

// i colori del telefono (un file solo, colors.xml): letti anche qui
sourceSets.main {
    resources.srcDir("../app/src/main/res/values")
    resources.include("colors.xml", "icona.png", "colori-3d.py", "anteprima-3d.py", "apri-3d.py", "disegno.py", "esporta-gioco.py")
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.json:json:20231013")
    testImplementation(kotlin("test"))
}

compose.desktop {
    application {
        mainClass = "com.the151universe.art.pc.MainKt"
    }
}

// Due variabili che Java e glibc leggono solo all'avvio del processo, in un posto solo: `bin/pc` è uno script che le mette e poi
// diventa il programma vero (stesso PID). Così valgono comunque lo si apra: menu, foto, misure, timer. (#n8h6)
// - _JAVA_AWT_WM_NONREPARENTING: KWin 6.8 non riparenta più le finestre X; Java aspetta quel segnale e intanto ignora ogni
//   ridimensionamento: striscia chiara a destra, pagina tagliata in una finestra più piccola.
// - MALLOC_MMAP_THRESHOLD_: le anteprime uscite dal tetto (Main.kt, Immagini) tornano al PC invece di restare a glibc
//   (scorsa la stanza più piena: circa 900 → 525 MB).
tasks.matching { it.name == "createDistributable" }.configureEach {
    val casa = layout.buildDirectory.dir("compose/binaries/main/app/pc").get().asFile
    doLast {
        val porta = File(casa, "bin/pc"); val vero = File(casa, "bin/pc-java")
        check(porta.renameTo(vero) && File(casa, "lib/app/pc.cfg").renameTo(File(casa, "lib/app/pc-java.cfg"))) { "il lanciatore di jpackage non è dove lo si aspetta" }
        porta.writeText("""#!/bin/sh
            |export _JAVA_AWT_WM_NONREPARENTING=1 MALLOC_MMAP_THRESHOLD_=131072
            |exec "${'$'}(dirname "${'$'}(readlink -f "${'$'}0")")/pc-java" "${'$'}@"
            |""".trimMargin())
        porta.setExecutable(true)
    }
}

// prove in una casa ermetica: mai le bozze vere del PC
tasks.withType<Test>().configureEach {
    val casa = layout.buildDirectory.dir("casa-prove").get().asFile
    doFirst { casa.deleteRecursively(); casa.mkdirs() }
    environment("XDG_DATA_HOME", "${casa}/data")
    environment("HOME", "${casa}/home")
    environment("XDG_CONFIG_HOME", "${casa}/config")
    environment("XDG_CACHE_HOME", "${casa}/cache")
    // una prova dello schermo può fermarsi per sempre (stallo dentro Compose fra il filo della prova e un `delay`, visto il 24/12:
    // un'ora col lucchetto delle build in mano): oltre 10 minuti è rossa, non appesa (#n8h6)
    timeout.set(Duration.ofMinutes(10))
    environment("MALLOC_MMAP_THRESHOLD_", "131072")   // come bin/pc: le prove vedono se un programma lanciato la eredita
}
