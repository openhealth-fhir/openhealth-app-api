plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
    `java-library`
}

dependencies {
    implementation(platform(libs.bootPlatform))
    implementation(project(":openhealth-infrastructure"))
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
}
