plugins {
    base
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinSpring) apply false
    alias(libs.plugins.springBoot) apply false
    alias(libs.plugins.protobuf) apply false
}

val serverJdk = libs.versions.jdk.get().toInt()
val serverVersion = libs.versions.openhealth.get()

subprojects {
    version = serverVersion
    group = "us.myong.openhealth"
    repositories { mavenCentral() }
    plugins.withId("java") {
        extensions.configure<JavaPluginExtension> { toolchain.languageVersion.set(JavaLanguageVersion.of(serverJdk)) }
    }
    tasks.withType<Test>().configureEach { useJUnitPlatform() }
}

apply(from = "gradle/openhealth-server.gradle.kts")
