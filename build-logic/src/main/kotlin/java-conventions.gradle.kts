plugins {
    `java-library`
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun library(alias: String) = libs.findLibrary(alias).get()

dependencies {
    listOf("identica-api", "keystone", "guice", "adventure", "annotations").forEach {
        compileOnly(library(it))
        testImplementation(library(it))
    }

    val lombok = library("lombok")
    compileOnly(lombok)
    annotationProcessor(lombok)
    testCompileOnly(lombok)
    testAnnotationProcessor(lombok)

    listOf("junit-jupiter", "junit-platform", "mockito-core", "mockito-junit").forEach {
        testImplementation(library(it))
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}