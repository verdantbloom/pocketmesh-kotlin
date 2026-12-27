plugins { alias(libs.plugins.kotlin.jvm) }

dependencies {
    api(project(":core"))
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.junit)
}

val sharedFixtures = System.getenv("POCKETCAD_MESH_FIXTURES")?.let(::File) ?: rootProject.file("../fixtures/mesh")

tasks.test {
    inputs.dir(sharedFixtures).optional()
    systemProperty("pocketmesh.fixtures", sharedFixtures.path)
}

// ./gradlew -q :conformance:tool --args="measure part.pmesh"
// ./gradlew -q :conformance:tool --args="export part.pmesh part.glb"
tasks.register<JavaExec>("tool") {
    description = "Measures a document or exports it as GLB on this machine."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("bar.verdantbloom.mesh.conformance.ToolKt")
    workingDir = rootProject.projectDir
}
