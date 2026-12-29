plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
    `java-library`
}

dependencies {
    implementation(platform(libs.bootPlatform))
    implementation("org.springframework:spring-context")
    implementation("org.springframework:spring-tx")
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    implementation(libs.ulid)
}

kotlin.sourceSets.main {
    kotlin.srcDir("../../openhealth/openhealth-app-emr/src/main/kotlin")
    kotlin.include("us/myong/openhealth/infrastructure/**", "us/myong/openhealth/emr/infrastructure/EventPayload.kt", "us/myong/openhealth/emr/infrastructure/EventSink.kt")
}
