// Windows-programma van NVict Auth (Compose Desktop). De uitgave wordt op de pc gebouwd via _nvict_build
// (build.py → tools/build_windows.py → :desktop:createDistributable); GitHub compileert alleen ter controle.
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Versie van het Windows-programma: version.py in de hoofdmap (zoals de andere NVict-programma's); _nvict_build geeft
// hem mee in NVICT_APP_VERSION.
val appVersion: String = System.getenv("NVICT_APP_VERSION")?.takeIf { it.isNotBlank() }
    ?: Regex("""APP_VERSION\s*=\s*"([0-9.]+)"""").find(rootProject.file("version.py").readText())?.groupValues?.get(1)
    ?: "1.0.0"

// Versienummer in het programma beschikbaar maken (Instellingen, onderaan)
tasks.withType<ProcessResources> {
    inputs.property("version", appVersion)
    filesMatching("version.properties") {
        filter { it.replace("@version@", appVersion) }
    }
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        optIn.addAll(
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.foundation.ExperimentalFoundationApi",
            "androidx.compose.ui.ExperimentalComposeUiApi"
        )
    }
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    // Windows: Hello, versleuteling per Windows-account (DPAPI), donkere titelbalk
    implementation("net.java.dev.jna:jna:5.14.0")
    implementation("net.java.dev.jna:jna-platform:5.14.0")
    // QR-codes lezen en tonen, in het programma zelf
    implementation("com.google.zxing:core:3.5.3")

    testImplementation("junit:junit:4.13.2")
}

// Schermafbeeldingen voor de winkels: gradlew :desktop:test -PshotDir=<map> -PshotLang=nl (zie ScreenshotTest)
tasks.withType<Test> {
    systemProperty("nvict.shotDir", (project.findProperty("shotDir") as String?).orEmpty())
    systemProperty("nvict.shotLang", (project.findProperty("shotLang") as String?) ?: "nl")
    systemProperty("java.awt.headless", "true")
}

compose.desktop {
    application {
        mainClass = "nl.nvict.auth.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "NVict Auth"
            packageVersion = appVersion
            description = "NVict Auth: codes voor tweestapsverificatie"
            vendor = "NVict Service"
            copyright = "NVict Service"
            // jdk.httpserver: lokale koppeling met IDP lite (alleen 127.0.0.1); jdk.unsupported: nodig voor de tekenlaag
            // jdk.crypto.ec: nodig voor https naar www.nvict.nl (zoeken naar een nieuwe versie)
            modules("java.logging", "java.management", "java.naming", "jdk.unsupported", "jdk.httpserver", "jdk.crypto.ec")
            windows {
                menuGroup = "NVict"
                dirChooser = true
                perUserInstall = true
                shortcut = true
                upgradeUuid = "476880BA-1831-412D-8299-02106D6AEA8E"
                iconFile.set(project.file("icon.ico"))
            }
        }
    }
}
