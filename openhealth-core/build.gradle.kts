plugins {
    kotlin("jvm")
    `java-library`
}

dependencies {
    api(libs.domain)
    testImplementation(platform(libs.bootPlatform))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
