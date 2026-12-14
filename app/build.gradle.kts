import org.gradle.api.tasks.bundling.Zip

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val espeakDataOutput = layout.buildDirectory.dir("generated/espeak-ng-data")
val espeakAssetsOutput = layout.buildDirectory.dir("generated/espeak-assets")

android {
    namespace = "id.suarakita.personaltts"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.suarakita.personaltts"
        minSdk = 26
        targetSdk = 35
        versionCode = 7
        versionName = "0.5.0"

        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DESPEAK_DATA_OUTPUT=${espeakDataOutput.get().asFile.absolutePath}")
                targets += listOf("suara_espeak")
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

    sourceSets.getByName("main").assets.srcDir(espeakAssetsOutput)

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
    debugImplementation("androidx.compose.ui:ui-tooling")
}


// Build eSpeak NG's offline data with the host compiler during the Android build,
// then package it as an app asset. Runtime never downloads voice data.
val packageEspeakNgData = tasks.register<Zip>("packageEspeakNgData") {
    dependsOn("externalNativeBuildDebug")
    from(espeakDataOutput) { into("espeak-ng-data") }
    from("src/main/cpp/third_party/espeak-ng/COPYING") {
        into("licenses")
        rename { "eSpeak-NG-GPL-3.0.txt" }
    }
    archiveFileName.set("espeak-ng-data.zip")
    destinationDirectory.set(espeakAssetsOutput)
}

// The generated asset directory is consumed by AGP's asset merge task.
// Declare the dependency explicitly to satisfy Gradle 8.11 task validation.
tasks.named("mergeDebugAssets") {
    dependsOn(packageEspeakNgData)
}

// Keep source-set path discovery ordered after the generated asset archive
// is prepared, so AGP sees the generated asset directory consistently.
tasks.named("mapDebugSourceSetPaths") {
    dependsOn(packageEspeakNgData)
}
