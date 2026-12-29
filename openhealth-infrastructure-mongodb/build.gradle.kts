plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
    `java-library`
}

dependencies {
    implementation(platform(libs.bootPlatform))
    api(project(":openhealth-infrastructure-events"))
    api(project(":openhealth-infrastructure"))
    implementation("org.mongodb:mongodb-driver-sync")
    implementation("org.springframework:spring-jdbc")
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation(libs.mongoTest)
    testImplementation("com.h2database:h2")
}
