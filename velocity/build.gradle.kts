plugins {
    id("platform-conventions")
}

dependencies {
    compileOnly(libs.velocity)
    annotationProcessor(libs.velocity)
    compileOnly(libs.packetevents.api)
    compileOnly(libs.configura)
    implementation(libs.faststats.velocity)

    testImplementation(libs.velocity)
    testImplementation(libs.configura)
}

// the plugin version comes from the Gradle project version (see src/main/templates)
val generateBuildConstants = tasks.register<Copy>("generateBuildConstants") {
    description = "Expands the plugin templates with the project version."
    val properties = mapOf("version" to project.version.toString())
    inputs.properties(properties)
    from("src/main/templates")
    into(layout.buildDirectory.dir("generated/sources/buildConstants"))
    expand(properties)
}

extensions.configure<JavaPluginExtension> {
    sourceSets["main"].java.srcDir(generateBuildConstants.map { it.destinationDir })
}

tasks.shadowJar {
    archiveClassifier.set("")
    archiveFileName.set("Identica-CommandBlocker-Velocity-${project.version}.jar")
}