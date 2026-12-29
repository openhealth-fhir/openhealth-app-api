plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
}

dependencies {
    implementation(project(":openhealth-infrastructure"))
    implementation(project(":openhealth-core"))
    implementation(project(":openhealth-contracts"))
    implementation(libs.sharedJdbc)
    implementation(platform(libs.bootPlatform))
    implementation("org.springframework:spring-context")
    implementation(libs.ulid)
}

kotlin.sourceSets.main {
    kotlin.srcDir("../../openhealth/openhealth-app-emr/src/main/kotlin")
    kotlin.include("us/myong/openhealth/core/**", "us/myong/openhealth/emr/infrastructure/EventStore.kt")
}
