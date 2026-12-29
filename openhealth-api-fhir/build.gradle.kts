plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
}

dependencies {
    implementation(project(":openhealth-core"))
    implementation(libs.sharedFhir)
    implementation(platform(libs.bootPlatform))
    implementation("org.springframework:spring-webmvc")
    implementation("org.springframework:spring-tx")
    implementation("com.fasterxml.jackson.core:jackson-databind")
    implementation(libs.ulid)
    compileOnly("jakarta.servlet:jakarta.servlet-api")
}
