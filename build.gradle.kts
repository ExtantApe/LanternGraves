plugins {
    java
}

group = "com.extantape"
version = "0.4.0"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.onarandombox.com/multiverse-releases/")
}

val paperApi = "io.papermc.paper:paper-api:26.1.2.build.74-stable"
val mvInventories = "org.mvplugins.multiverse.inventories:multiverse-inventories:5.3.6"

dependencies {
    compileOnly(paperApi)
    compileOnly(mvInventories) { isTransitive = false }
    // Posse's ReachService, for whose name a grave shows (D231). Supplied at runtime by Posse itself.
    compileOnly(project(":posse-stub"))
    testImplementation(project(":posse-stub"))

    testImplementation(paperApi)
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
    options.compilerArgs.addAll(listOf("-Xlint:deprecation", "-Xlint:removal"))
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filesMatching("paper-plugin.yml") { expand(props) }
}

tasks.test {
    useJUnitPlatform()
}

tasks.jar {
    archiveBaseName.set("LanternGraves")
    from("LICENSE")
    from("NOTICE")
}

// A tiny plugin for the bot tests only (test/), never shipped: it kills a tagged player as they log out.
val testHook by sourceSets.creating {
    compileClasspath += configurations.compileClasspath.get()
}
tasks.register<Jar>("hookJar") {
    from(testHook.output)
    archiveFileName.set("LanternGravesTestHook.jar")
    destinationDirectory.set(layout.buildDirectory.dir("test-hook"))
}

// Another test-only plugin, never shipped: it stands in for Posse, so the bot tests can make Posse allow a name,
// refuse it, fail or stop (test/names.mjs). Its jar carries the ReachService interface, as Posse's own does.
val posseDouble by sourceSets.creating {
    compileClasspath += configurations.compileClasspath.get()
}
tasks.register<Jar>("posseDoubleJar") {
    from(posseDouble.output)
    from(project(":posse-stub").sourceSets["main"].output)
    archiveFileName.set("Posse.jar")
    destinationDirectory.set(layout.buildDirectory.dir("posse-double"))
}
