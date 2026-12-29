plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
    id("org.springframework.boot")
}

dependencies {
    implementation(project(":openhealth-contracts"))
    implementation(project(":openhealth-core"))
    implementation(project(":openhealth-api-fhir"))
    implementation(project(":openhealth-api-dicom"))
    implementation(project(":openhealth-api-measurements"))
    implementation(project(":openhealth-core-infrastructure-jdbc"))
    implementation(platform("org.springframework.boot:spring-boot-dependencies:3.5.16"))
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("com.github.f4b6a3:ulid-creator:5.2.4")
    implementation("io.grpc:grpc-netty-shaded")
    implementation("com.google.protobuf:protobuf-java-util:4.33.5")
    runtimeOnly("org.postgresql:postgresql")
    testImplementation("com.h2database:h2")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("io.kotest:kotest-runner-junit5:5.9.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val emr = file("../../openhealth/openhealth-app-emr")
kotlin.sourceSets.main {
    kotlin.srcDir(emr.resolve("src/main/kotlin"))
    kotlin.exclude("us/myong/openhealth/emr/infrastructure/EventStore.kt")
}
sourceSets.main { resources.srcDir(emr.resolve("src/main/resources")) }
sourceSets.test {
    resources.srcDir(emr.resolve("db"))
    kotlin.srcDir(emr.resolve("src/test/kotlin"))
}
springBoot { mainClass.set("us.myong.openhealth.api.OpenHealthApplicationKt") }
tasks.bootJar {
    archiveFileName.set("openhealth-app-api.jar")
    destinationDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
}
tasks.test {
    workingDir(emr)
    systemProperty("api.root", projectDir.absolutePath)
    maxHeapSize = "768m"
    inputs.dir("src/test/web")
    inputs.dir("../../openhealth-web/src/emr")
    inputs.file("../../openhealth-web/vite.config.ts")
}
tasks.test {
    inputs.property("swiftProbes", providers.environmentVariable("OPENHEALTH_SWIFT_PROBES").orElse("0"))
    if (System.getenv("OPENHEALTH_SWIFT_PROBES") == "1") {
        inputs.dir("../../openhealth-macos-app/Sources/FHIRKit")
        inputs.dir("../../openhealth-macos-emr/Sources/FHIRKit")
    }
}
