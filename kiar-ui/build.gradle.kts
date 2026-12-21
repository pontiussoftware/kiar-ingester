plugins {
    id("com.github.node-gradle.node") version "7.1.0"
}

configurations {
    create("frontendFiles") {
        isCanBeConsumed = true
        isCanBeResolved = false
    }
}


val includeConfig: Boolean by lazy { project.hasProperty("includeConfig") }

node {
    this.version.value("26.9.0")
    this.download.value(true)
    this.workDir.dir("${project.projectDir}/.gradle/nodejs")
    this.yarnWorkDir.dir("${project.projectDir}/.gradle/nodejs")
    this.nodeProjectDir.dir("${project.projectDir}")
}

/**
 * Builds the front-end with the product version derived from git (ADR-0020), passed to `ng build` as the define
 * KIAR_VERSION (read in src/environments/build-version.ts).
 *
 * The Angular CLI declared in package.json is run through node directly rather than through an npm script, because
 * npm hands script arguments to a shell, which strips the quotes of the string literal on Linux but not on Windows.
 */
val buildFrontend = tasks.register<com.github.gradle.node.task.NodeTask>("buildFrontend") {
    dependsOn(tasks.npmInstall)
    val version = project.version.toString()
    inputs.property("kiarVersion", version)
    script.set(file("node_modules/@angular/cli/bin/ng.js"))
    args.set(listOf("build", "--configuration=production", "--output-path=build/dist", "--define", "KIAR_VERSION='$version'"))
}

/**
 * New task to package front-end.
 */
val packageFrontend = tasks.register<Zip>("packageFrontend") {
    dependsOn(buildFrontend)
    archiveFileName.set("kiar-ui.jar")
    destinationDirectory.set(project.layout.buildDirectory.dir("libs").get())
    from(project.layout.buildDirectory.dir("dist").get()) {
        into("html")
    }
}

artifacts {
    add("frontendFiles", packageFrontend) {
        builtBy(packageFrontend)
        type = "jar"
    }
}