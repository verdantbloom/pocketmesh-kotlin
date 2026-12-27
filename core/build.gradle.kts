plugins { alias(libs.plugins.kotlin.jvm) }

dependencies {
    api(libs.serialization.json)
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.junit)
}
