plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
}

dependencies {
    implementation(project(":openhealth-core"))
    implementation("us.myong.openhealth:openhealth-infrastructure-fhir-api:0.1.0-SNAPSHOT")
    implementation(platform("org.springframework.boot:spring-boot-dependencies:3.5.16"))
    implementation("org.springframework:spring-webmvc")
    implementation("org.springframework:spring-tx")
    implementation("org.springframework.security:spring-security-oauth2-jose")
    implementation("com.fasterxml.jackson.core:jackson-databind")
    implementation("com.github.f4b6a3:ulid-creator:5.2.4")
    compileOnly("jakarta.servlet:jakarta.servlet-api")
}
