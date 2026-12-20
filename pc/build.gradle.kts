// 151 Editor per PC = la porta ai programmi veri.
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin { jvmToolchain(21) }

// i colori del telefono (un file solo, colors.xml): letti anche qui
sourceSets.main {
    resources.srcDir("../app/src/main/res/values")
    resources.include("colors.xml", "icona.png", "colori-3d.py", "anteprima-3d.py")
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

// prove in una casa ermetica: mai le bozze vere del PC
tasks.withType<Test>().configureEach {
    val casa = layout.buildDirectory.dir("casa-prove").get().asFile
    doFirst { casa.deleteRecursively(); casa.mkdirs() }
    environment("XDG_DATA_HOME", "${casa}/data")
    environment("HOME", "${casa}/home")
    environment("XDG_CONFIG_HOME", "${casa}/config")
    environment("XDG_CACHE_HOME", "${casa}/cache")
}
