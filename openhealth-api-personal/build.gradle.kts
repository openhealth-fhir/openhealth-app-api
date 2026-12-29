plugins { kotlin("jvm") }

dependencies {
    implementation(project(":openhealth-core"))
    implementation(project(":openhealth-contracts"))
    implementation(project(":openhealth-api-kernel"))
    implementation(libs.ulid)
    testImplementation(project(":openhealth-api-imaging"))
    testImplementation(platform(libs.bootPlatform))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// Compile the original packages in one context only. Keep source ownership with the existing feature trees.
kotlin.sourceSets.main {
    kotlin.srcDir("../openhealth-api/src/main/kotlin")
    kotlin.include("us/myong/openhealth/api/personal/**")
}

kotlin.sourceSets.test {
    kotlin.srcDir("../openhealth-api/src/test/kotlin")
    kotlin.include("**/RecordBoundaryTest.kt")
}
