plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "bar.verdantbloom.mesh"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "bar.verdantbloom.mesh"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0-m0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":feedback"))
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
    debugImplementation(platform(libs.compose.bom))
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(project(":conformance"))
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test)
    androidTestImplementation(libs.androidx.runner)
    androidTestImplementation(libs.androidx.junit)
}

abstract class CopyAssets : DefaultTask() {
    @get:Internal abstract val sources: MapProperty<String, File>
    @get:InputFiles abstract val inputFiles: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @TaskAction fun copy() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        sources.get().forEach { (target, source) ->
            require(source.exists()) { "Not found: $source (set POCKETCAD_MESH_FIXTURES to the shared fixtures/mesh folder)" }
            source.copyRecursively(File(out, target), overwrite = true)
        }
    }
}

// The licence notice shown in the app is the repository's own notice file.
val copyNotices = tasks.register<CopyAssets>("copyNotices") {
    sources.put("licences/THIRD-PARTY.md", rootProject.file("THIRD-PARTY.md"))
    sources.put("licences/LICENSE", rootProject.file("LICENSE"))
    inputFiles.from(rootProject.file("THIRD-PARTY.md"), rootProject.file("LICENSE"))
}
val sharedFixtures = System.getenv("POCKETCAD_MESH_FIXTURES")?.let(::File) ?: rootProject.file("../fixtures/mesh")
val copyFixtures = tasks.register<CopyAssets>("copyFixtures") {
    sources.put("fixtures", sharedFixtures)
    inputFiles.from(sharedFixtures)
}
androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(copyNotices, CopyAssets::outputDir)
        variant.androidTest?.sources?.assets?.addGeneratedSourceDirectory(copyFixtures, CopyAssets::outputDir)
    }
}
