plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
}

dependencies {
    implementation(project(":openhealth-core"))
    implementation(project(":openhealth-contracts"))
    implementation("us.myong.openhealth:openhealth-infrastructure-jdbc:0.1.0-SNAPSHOT")
    implementation(platform("org.springframework.boot:spring-boot-dependencies:3.5.16"))
    implementation("org.springframework:spring-context")
    implementation("com.github.f4b6a3:ulid-creator:5.2.4")
}

kotlin.sourceSets.main {
    kotlin.srcDir("../../openhealth/openhealth-app-emr/src/main/kotlin")
    kotlin.include("us/myong/openhealth/core/**", "us/myong/openhealth/emr/infrastructure/EventStore.kt")
}
