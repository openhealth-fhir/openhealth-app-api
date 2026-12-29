plugins {
    base
    kotlin("jvm") version "2.5.0" apply false
    kotlin("plugin.spring") version "2.5.0" apply false
    id("org.springframework.boot") version "3.5.16" apply false
    id("com.google.protobuf") version "0.9.5" apply false
}

subprojects {
    group = "us.myong.openhealth"
    repositories { mavenCentral() }
    plugins.withId("java") {
        extensions.configure<JavaPluginExtension> { toolchain.languageVersion.set(JavaLanguageVersion.of(25)) }
    }
    tasks.withType<Test>().configureEach { useJUnitPlatform() }
}

apply(from = "gradle/openhealth-server.gradle.kts")
