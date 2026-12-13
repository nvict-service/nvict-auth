// Windows-programma van NVict Auth (Compose Desktop). Levert een installatiebestand (MSI) via GitHub Actions.
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

val buildNumber = System.getenv("BUILD_NUMBER")?.toIntOrNull() ?: 1
val appVersion = "1.0.$buildNumber"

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
