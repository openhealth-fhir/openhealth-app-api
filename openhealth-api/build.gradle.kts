plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
    id("org.springframework.boot")
}

dependencies {
    implementation(project(":openhealth-api-kernel"))
    implementation(project(":openhealth-api-records"))
    implementation(project(":openhealth-api-imaging"))
    implementation(project(":openhealth-api-care"))
    implementation(project(":openhealth-api-personal"))

    implementation(project(":openhealth-infrastructure-events"))
    implementation(project(":openhealth-infrastructure-kafka"))
    implementation(project(":openhealth-infrastructure-redis"))
    implementation(project(":openhealth-infrastructure-pgmq"))
    implementation(project(":openhealth-infrastructure-mongodb"))

    implementation(project(":openhealth-api-ai"))
    implementation(project(":openhealth-adapter-ai"))
    implementation(project(":openhealth-infrastructure-cache"))

    implementation(project(":openhealth-contracts"))
    implementation(project(":openhealth-core"))
    implementation(project(":openhealth-api-fhir"))
    implementation(project(":openhealth-api-dicom"))
    implementation(project(":openhealth-api-measurements"))
    implementation(project(":openhealth-core-infrastructure-jdbc"))
    implementation(platform(libs.bootPlatform))
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation(project(":openhealth-infrastructure"))
    implementation(project(":openhealth-infrastructure-jpa"))
    implementation(project(":openhealth-infrastructure-s3"))
    implementation(project(":openhealth-spring-security"))
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation(libs.ulid)
    implementation("io.grpc:grpc-netty-shaded")
    implementation(libs.protobufUtil)
    runtimeOnly("org.postgresql:postgresql")
    testImplementation("org.springframework.security:spring-security-oauth2-jose")
    testImplementation("com.h2database:h2")
    testImplementation(libs.embeddedPg)
    testImplementation(libs.mongoTest)
    testImplementation("org.mongodb:mongodb-driver-sync")
    testImplementation("org.springframework.kafka:spring-kafka-test")
    if (System.getProperty("os.name").contains("Mac") && System.getProperty("os.arch") == "aarch64") {
        testRuntimeOnly("io.zonky.test.postgres:embedded-postgres-binaries-darwin-arm64v8:14.15.0")
    }
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation(libs.kotest)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val emr = file("../../openhealth/openhealth-app-emr")
kotlin.sourceSets.main {
    kotlin.srcDir(emr.resolve("src/main/kotlin"))
    kotlin.exclude("us/myong/openhealth/emr/domain/ClinicalRules.kt")
    kotlin.exclude("us/myong/openhealth/api/body/**", "us/myong/openhealth/api/imaging/**", "us/myong/openhealth/api/reception/**", "us/myong/openhealth/api/followup/**", "us/myong/openhealth/api/personal/**")
    kotlin.exclude("us/myong/openhealth/emr/infrastructure/**", "us/myong/openhealth/emr/presentation/EmrSecurity.kt")
}
sourceSets.main { resources.srcDir(emr.resolve("src/main/resources")) }
sourceSets.test {
    resources.srcDir(emr.resolve("db"))
    kotlin.srcDir(emr.resolve("src/test/kotlin"))
    kotlin.exclude("**/RecordBoundaryTest.kt")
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
