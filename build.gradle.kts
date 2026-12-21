import de.undercouch.gradle.tasks.download.Download
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.time.Instant
import java.time.OffsetDateTime

plugins {
    /* Kotlin JVM version. */
    kotlin("jvm") version "2.5.0"

    /* Kotlinx serialization plugin. */
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0"

    /* OpenAPI Generator for Frontend internal API generation. */
    id ("org.openapi.generator") version "7.28.0"

    /* Download plugin to load OAS. */
    id ("de.undercouch.download") version "5.7.0"

    idea
}

/*
 * The product version, derived from git (ADR-0020). The tag `vX.Y.Z` is the only place a release version is set: a
 * tagged, clean commit builds as `X.Y.Z`, any other commit in the `git describe` form `X.Y.Z-<n>-g<commit>`, with
 * `-dirty` for uncommitted changes. Without a reachable tag the base is `0.0.0`, and without git at all (a source
 * archive, the Docker build context) the build falls back to `0.0.0-unknown` instead of failing.
 *
 * -PkiarVersion, -PkiarCommit and -PkiarCommittedAt override the derived values (used by the Docker build, which has
 * no git metadata). The commit time is recorded instead of the build time, so builds stay reproducible.
 */
fun git(vararg args: String): String? = runCatching {
    val output = providers.exec {
        commandLine("git", *args)
        workingDir = rootDir
        isIgnoreExitValue = true
    }
    output.standardOutput.asText.get().trim().takeIf { output.result.get().exitValue == 0 && it.isNotEmpty() }
}.getOrNull()

/** Returns the value of the Gradle property [name], or null if it is missing or blank. */
fun override(name: String): String? = providers.gradleProperty(name).orNull?.takeIf { it.isNotBlank() }

val kiarVersion: String = override("kiarVersion") ?: run {
    val description = git("describe", "--tags", "--match", "v[0-9]*", "--dirty", "--always", "--abbrev=8")
    when {
        description == null -> "0.0.0-unknown"
        description.matches(Regex("v[0-9].*")) -> description.removePrefix("v")
        else -> "0.0.0-g$description" /* --always: no tag reachable, only the abbreviated commit. */
    }
}
val kiarCommit: String = override("kiarCommit") ?: git("rev-parse", "HEAD") ?: "unknown"
/* Reported as UTC instant, also when the override carries an offset (e.g. straight from `git log --format=%cI`). */
val kiarCommittedAt: String = (override("kiarCommittedAt") ?: git("log", "-1", "--format=%cI"))
    ?.let { OffsetDateTime.parse(it).toInstant().toString() }
    ?: Instant.EPOCH.toString()

/**
 * Prints the product version and nothing else, so that CI reuses it (`./gradlew -q printVersion`) instead of deriving
 * a second one.
 */
tasks.register("printVersion") {
    description = "Prints the product version derived from git."
    group = "help"
    val printed = kiarVersion
    doLast { println(printed) }
}

allprojects {
    /* Repositories for build script. */
    buildscript {
        repositories {
            mavenCentral()
        }
    }

    /* Project repositories for build script. */
    repositories {
        mavenCentral()
    }

}

subprojects {
    /* All subprojects are Kotlin projects. */
    apply {
        plugin("kotlin")
        plugin("application")
        plugin("idea")
        plugin("org.jetbrains.kotlin.plugin.serialization")
    }

    /* Group name of our artifacts */
    group = "ch.pontius.kiar"

    /* The product version derived from git (see above), the same for every module. */
    version = kiarVersion
    extra["kiarCommit"] = kiarCommit
    extra["kiarCommittedAt"] = kiarCommittedAt

    tasks {
        compileKotlin {
            compilerOptions {
                compilerOptions.jvmTarget = JvmTarget.JVM_21
            }
        }

        compileTestKotlin {
            compilerOptions {
                compilerOptions.jvmTarget = JvmTarget.JVM_21
            }
        }

        test {
            useJUnitPlatform()
        }
    }
}


val fullOAS = "http://localhost:7070/swagger-docs"
val oasFile = project.file("doc/oas.json").absolutePath.replace('\\', '/')

openApiGenerate {
    generatorName.set("typescript-angular")
    inputSpec.set(oasFile)
    outputDir.set("${project.projectDir}/kiar-ui/openapi")
    configOptions.set(mapOf(
        "npmName" to "@kiar-openapi/api",
        "ngVersion" to "21.2.23",
        "snapshot" to "false",
        "enumPropertyNaming" to "original"
    ))
}

/**
 * Task to generate OAS. Requires running tool.
 *
 * The served document carries the server's version and commit (ADR-0020). They are replaced by the placeholders
 * `0.0.0` and `unknown` before the file is kept, so that doc/oas.json changes only when the API contract does. The
 * replacement is textual, so the formatting the server produced stays as it is.
 */
tasks.register<Download>("generateOAS") {
    val f = project.file(oasFile)
    src(fullOAS)
    dest(f)
    doLast {
        val text = f.readText(Charsets.UTF_8)
        val info = text.indexOf("\"info\"")
        check(info >= 0) { "No info block in $f." }
        val version = Regex("\"version\"\\s*:\\s*\"[^\"]*\"").find(text, info)
            ?: throw GradleException("No info.version in $f.")
        val withVersion = text.replaceRange(version.range, "\"version\": \"0.0.0\"")
        val commit = Regex("\"x-commit\"\\s*:\\s*\"[^\"]*\"")
        check(commit.findAll(withVersion).count() == 1) { "Expected exactly one x-commit in $f." }
        f.writeText(withVersion.replace(commit, "\"x-commit\": \"unknown\""), Charsets.UTF_8)
    }
}
