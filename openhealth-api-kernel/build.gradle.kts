plugins { kotlin("jvm") }

dependencies {
    implementation(project(":openhealth-core"))
    implementation(project(":openhealth-contracts"))
}

kotlin.sourceSets.main {
    kotlin.srcDir("../../openhealth/openhealth-app-emr/src/main/kotlin")
    kotlin.include("us/myong/openhealth/api/kernel/**", "us/myong/openhealth/emr/domain/ClinicalRules.kt")
}
