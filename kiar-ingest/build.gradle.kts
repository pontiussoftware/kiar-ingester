val bcryptVersion = project.property("bcryptVersion") as String
val caffeineVersion = project.property("caffeineVersion") as String
val commonsImagingVersion = project.property("commonsImagingVersion") as String
val exposedVersion = project.property("exposedVersion") as String
val gsonVersion = project.property("gsonVersion") as String
val ktorVersion = project.property("ktorVersion") as String
val jsonPathVersion = project.property("jsonPathVersion") as String
val kotlinCoroutines = project.property("kotlinCoroutines") as String
val kotlinLoggingVersion = project.property("kotlinLoggingVersion") as String
val kotlinSerialization = project.property("kotlinSerialization") as String
val log4jVersion = project.property("log4jVersion") as String
val poiVersion = project.property("poiVersion") as String
val scrimageVersion = project.property("scrimageVersion") as String
val slf4jVersion = project.property("slf4jVersion") as String
val jettyVersion = project.property("jettyVersion") as String
val solrjVersion = project.property("solrjVersion") as String
val sqliteVersion = project.property("sqliteVersion") as String
val junitVersion = project.property("junitVersion") as String


configurations {
    create("frontendClasspath") {
        isCanBeConsumed = false
        isCanBeResolved = true
    }
}

application {
    applicationName = "kiar-ingest"
    mainClass.set("ch.pontius.kiar.ApplicationKt")
    applicationDefaultJvmArgs = listOf("-Xms512M", "-Xmx4G")
}

/*
 * Build information (ADR-0020): version, commit and commit time derived in the root build, written to
 * kiar-build.properties on the classpath. The server, the tests and the distribution read the same file.
 */
val kiarVersion = project.version.toString()
val kiarCommit = project.extra["kiarCommit"] as String
val kiarCommittedAt = project.extra["kiarCommittedAt"] as String
val buildInfoDir = layout.buildDirectory.dir("generated/resources/buildinfo")
val generateBuildInfo = tasks.register("generateBuildInfo") {
    description = "Writes kiar-build.properties with the product version, commit and commit time."
    inputs.property("version", kiarVersion)
    inputs.property("commit", kiarCommit)
    inputs.property("committedAt", kiarCommittedAt)
    outputs.dir(buildInfoDir)
    doLast {
        val file = buildInfoDir.get().file("kiar-build.properties").asFile
        file.parentFile.mkdirs()
        file.writeText("version=$kiarVersion\ncommit=$kiarCommit\ncommittedAt=$kiarCommittedAt\n", Charsets.UTF_8)
    }
}
sourceSets.main {
    resources.srcDir(generateBuildInfo)
}

tasks.jar {
    manifest {
        attributes("Implementation-Title" to "kiar-ingest", "Implementation-Version" to kiarVersion)
    }
}

tasks.test {
    /* BuildInfoTest compares what the server reads with what the build derived. */
    systemProperty("kiar.expected.version", kiarVersion)
    systemProperty("kiar.expected.commit", kiarCommit)
    systemProperty("kiar.expected.committedAt", kiarCommittedAt)
}

/* Adjust names for archives. */
tasks.distZip {
    archiveFileName = "kiar-ingest-bin.zip"
}
tasks.distTar {
    archiveFileName = "kiar-ingest-bin.tar"
}

dependencies {
    /** Frontend. */
    implementation(project(":kiar-ui", "frontendFiles"))

    /** Caffeine cache.*/
    implementation("com.github.ben-manes.caffeine:caffeine:$caffeineVersion")

    /** SolrJ. */
    implementation("org.apache.solr:solr-solrj:$solrjVersion")
    implementation("org.apache.solr:solr-solrj-jetty:${solrjVersion}")

    /** Jetty HTTP client (image downloads). The version is the one SolrJ brings along; keep them in step. */
    implementation("org.eclipse.jetty:jetty-client:$jettyVersion")
    /** Bcrypt */
    implementation("org.mindrot:jbcrypt:$bcryptVersion")

    /** Apache POI. */
    implementation("org.apache.poi:poi:$poiVersion")
    implementation("org.apache.poi:poi-ooxml:$poiVersion")

    /** Log4j2 & SLF4j */
    implementation("org.apache.logging.log4j:log4j-api:$log4jVersion")
    implementation("org.apache.logging.log4j:log4j-core:$log4jVersion")
    implementation("org.apache.logging.log4j:log4j-slf4j2-impl:$log4jVersion")
    implementation("org.slf4j:slf4j-api:$slf4jVersion")
    implementation("io.github.oshai:kotlin-logging-jvm:${kotlinLoggingVersion}")

    /** JSON path. */
    implementation("com.jayway.jsonpath:json-path:$jsonPathVersion")

    /** Gson (used by the JSON ingest parsers). */
    implementation("com.google.code.gson:gson:$gsonVersion")

    /** Kotlinx. */
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:$kotlinSerialization")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:$kotlinCoroutines")

    /** Scrimage for image processing. */
    implementation("com.sksamuel.scrimage:scrimage-core:$scrimageVersion")
    implementation("com.sksamuel.scrimage:scrimage-formats-extra:$scrimageVersion")

    /** Apache Commons imaging for metadata processing. */
    implementation("org.apache.commons:commons-imaging:$commonsImagingVersion")

    /** Ktor server + OpenAPI. */
    implementation(platform("io.ktor:ktor-bom:$ktorVersion"))
    implementation("io.ktor:ktor-server-core")
    implementation("io.ktor:ktor-server-netty")
    implementation("io.ktor:ktor-server-content-negotiation")
    implementation("io.ktor:ktor-serialization-kotlinx-json")
    implementation("io.ktor:ktor-server-sessions")
    implementation("io.ktor:ktor-server-rate-limit")
    implementation("io.ktor:ktor-server-status-pages")
    implementation("io.ktor:ktor-server-cors")
    implementation("io.ktor:ktor-server-default-headers")
    implementation("io.ktor:ktor-server-forwarded-header")
    implementation("io.ktor:ktor-server-routing-openapi")
    implementation("io.ktor:ktor-server-swagger")

    /** SQLite + Kotlin Exposed */
    implementation("org.xerial:sqlite-jdbc:${sqliteVersion}")
    implementation("org.jetbrains.exposed:exposed-core:${exposedVersion}")
    implementation("org.jetbrains.exposed:exposed-jdbc:${exposedVersion}")
    implementation("org.jetbrains.exposed:exposed-java-time:${exposedVersion}")
    implementation("org.jetbrains.exposed:exposed-json:${exposedVersion}")

    /** JUnit 5. */
    testImplementation(platform("org.junit:junit-bom:$junitVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

