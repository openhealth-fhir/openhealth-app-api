plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
}

dependencies {
    implementation(platform(libs.bootPlatform))
    implementation(project(":openhealth-core"))
    implementation("org.springframework:spring-context")
    implementation("com.github.ben-manes.caffeine:caffeine")
    implementation("redis.clients:jedis")
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
