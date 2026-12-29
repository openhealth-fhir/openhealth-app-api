plugins {
    kotlin("jvm")
    `java-library`
}

dependencies {
    api("us.myong.openhealth:openhealth-domain:0.1.0-SNAPSHOT")
    testImplementation(platform("org.springframework.boot:spring-boot-dependencies:3.5.16"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
