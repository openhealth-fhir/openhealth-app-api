plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
}

dependencies {
    implementation(project(":openhealth-core"))
    implementation(platform(libs.bootPlatform))
    implementation("org.springframework:spring-webmvc")
    implementation("org.springframework:spring-webflux")
    compileOnly("jakarta.servlet:jakarta.servlet-api")
}
