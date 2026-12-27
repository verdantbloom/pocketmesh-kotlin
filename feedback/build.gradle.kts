plugins { alias(libs.plugins.kotlin.jvm) }

dependencies {
    api(libs.serialization.json)
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.junit)
}

// Desktop Java refuses to set the Origin header unless asked; Android sets it without this.
tasks.test { systemProperty("sun.net.http.allowRestrictedHeaders", "true") }
