plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
    `java-library`
}

dependencies {
    implementation(platform(libs.bootPlatform))
    implementation("redis.clients:jedis")
    api(project(":openhealth-infrastructure-events"))
    implementation("org.springframework:spring-jdbc")
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation(libs.embeddedPg)
    if (System.getProperty("os.name").contains("Mac") && System.getProperty("os.arch") == "aarch64") {
        testRuntimeOnly("io.zonky.test.postgres:embedded-postgres-binaries-darwin-arm64v8:14.15.0")
    }
}

tasks.test { inputs.property("redisTest", providers.environmentVariable("REDIS_TEST_SERVER").orElse("")) }
