plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
    `java-library`
}

dependencies {
    implementation(project(":openhealth-core"))
    implementation(platform(libs.bootPlatform))
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    implementation("org.springframework:spring-webmvc")
    implementation(libs.grpcApi)
    compileOnly("jakarta.servlet:jakarta.servlet-api")
}

kotlin.sourceSets.main {
    kotlin.srcDir("../../openhealth/openhealth-app-emr/src/main/kotlin")
    kotlin.include("us/myong/openhealth/infrastructure/**", "us/myong/openhealth/emr/presentation/EmrSecurity.kt")
}
