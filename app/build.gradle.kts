import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val espeakDataOutput = layout.buildDirectory.dir("generated/espeak-ng-data")

/** Zips the CONTENTS of espeak-ng-data (plus the GPL text) into one APK asset. */
abstract class PackageEspeakData : DefaultTask() {
    @get:InputDirectory
    abstract val dataDir: DirectoryProperty

    @get:InputFile
    abstract val license: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun pack() {
        val root = dataDir.get().asFile
        val missing = listOf("phondata", "phonindex", "phontab", "intonations", "id_dict")
            .filterNot { root.resolve(it).isFile }
        check(missing.isEmpty()) { "Data eSpeak NG belum lengkap di $root: $missing" }

        val archive = outputDir.get().asFile.resolve("espeak-ng-data.zip")
        ZipOutputStream(archive.outputStream().buffered()).use { zip ->
            fun add(name: String, file: File) {
                zip.putNextEntry(ZipEntry(name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            root.walkTopDown().filter { it.isFile }.forEach { add(it.relativeTo(root).invariantSeparatorsPath, it) }
            add("licenses/eSpeak-NG-GPL-3.0.txt", license.get().asFile)
        }
    }
}

// Official AGP API: the generated folder is registered as an asset source of each
// variant, so the zip is guaranteed to be built and merged into the APK.
androidComponents {
    onVariants { variant ->
        val suffix = variant.name.replaceFirstChar { it.uppercase() }
        val pack = tasks.register<PackageEspeakData>("package${suffix}EspeakData") {
            dependsOn("externalNativeBuild$suffix")
            dataDir.set(espeakDataOutput.map { it.dir("espeak-ng-data") })
            license.set(layout.projectDirectory.file("src/main/cpp/third_party/espeak-ng/COPYING"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(pack, PackageEspeakData::outputDir)
    }
}

android {
    namespace = "id.suarakita.personaltts"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.suarakita.personaltts"
        minSdk = 26
        targetSdk = 35
        versionCode = 12
        versionName = "0.10.0"

        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DESPEAK_DATA_OUTPUT=${espeakDataOutput.get().asFile.absolutePath}")
                targets += listOf("suara_espeak")
            }
        }
    }

    // Fixed signing key from CI secrets, so a new APK installs over the old one.
    signingConfigs {
        getByName("debug") {
            System.getenv("SUARAKITA_KEYSTORE")?.let { path ->
                storeFile = file(path)
                storePassword = System.getenv("SUARAKITA_KEYSTORE_PASSWORD")
                keyAlias = "suarakita"
                keyPassword = System.getenv("SUARAKITA_KEYSTORE_PASSWORD")
            }
        }
    }

    buildFeatures { compose = true }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
    testImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
