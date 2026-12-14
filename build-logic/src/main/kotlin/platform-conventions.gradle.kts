plugins {
    id("java-conventions")
    id("com.gradleup.shadow")
}

dependencies {
    implementation(project(":common"))
}

/**
 * FastStats reads its project token from `META-INF/faststats/<id>.token`, so the token is injected while
 * processing resources instead of being committed: CI passes it in `FASTSTATS_TOKEN` and a local build can
 * keep it in a git-ignored `faststats.token` file in the repository root. Without a token the resource stays
 * empty and FastStats disables itself, so the plugin keeps working.
 */
val faststatsToken = providers.environmentVariable("FASTSTATS_TOKEN")
    .orElse(providers.gradleProperty("faststats.token"))
    .orElse(
        providers.fileContents(rootProject.layout.projectDirectory.file("faststats.token"))
            .asText.map { it.trim() }
    )
    .orElse("")

tasks.withType<org.gradle.language.jvm.tasks.ProcessResources>().configureEach {
    inputs.property("faststatsToken", faststatsToken)
    filesMatching("META-INF/faststats/*.token") { expand("faststatsToken" to faststatsToken.get()) }
}

tasks.shadowJar {
    minimize()
}