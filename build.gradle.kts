import java.security.MessageDigest

plugins { java }
group = "dev.dieofdeath"
version = "1.1.0"

java { toolchain.languageVersion.set(JavaLanguageVersion.of(21)) }
repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}
dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    testImplementation("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    testImplementation("org.mockbukkit.mockbukkit:mockbukkit-v1.21:4.116.3")
}
tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8"; options.release.set(21) }
val resourcePackZip by tasks.registering(Zip::class) {
    from("resource-pack")
    archiveFileName.set("DieOfDeath-Pack-${project.version}.zip")
    destinationDirectory.set(layout.buildDirectory.dir("resource-pack"))
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
val verifyResourcePack by tasks.registering(Exec::class) {
    dependsOn(resourcePackZip)
    commandLine("python3", "scripts/verify_pack.py", "--zip", resourcePackZip.get().archiveFile.get().asFile.absolutePath)
}
tasks.check { dependsOn(verifyResourcePack) }
tasks.processResources {
    dependsOn(resourcePackZip)
    inputs.file(resourcePackZip.flatMap { it.archiveFile })
    filesMatching("plugin.yml") { expand("version" to project.version) }
    filesMatching("resource-pack.properties") {
        val hash = MessageDigest.getInstance("SHA-1")
            .digest(resourcePackZip.get().archiveFile.get().asFile.readBytes())
            .joinToString("") { "%02x".format(it) }
        expand("version" to project.version, "sha1" to hash)
    }
}
tasks.jar { archiveBaseName.set("DieOfDeath") }
tasks.test { enabled = false }
val coreTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("dev.dieofdeath.core.CoreTest")
}
tasks.check { dependsOn(coreTest) }
val smokeTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("dev.dieofdeath.paper.PaperSmokeTest")
    systemProperty("dieofdeath.pack.path", resourcePackZip.get().archiveFile.get().asFile.absolutePath)
}
tasks.check { dependsOn(smokeTest) }
