plugins { kotlin("jvm") }

dependencies {
    implementation(project(":openhealth-core"))
    implementation(project(":openhealth-contracts"))
    implementation(project(":openhealth-api-kernel"))
    implementation(libs.ulid)
}

// Compile the original packages in one context only. Keep source ownership with the existing feature trees.
kotlin.sourceSets.main {
    kotlin.srcDir("../openhealth-api/src/main/kotlin")
    kotlin.include("us/myong/openhealth/api/care/**", "us/myong/openhealth/api/followup/**", "us/myong/openhealth/api/reception/**")
}
