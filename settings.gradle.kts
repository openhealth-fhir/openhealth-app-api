pluginManagement { repositories { mavenCentral(); gradlePluginPortal() } }
rootProject.name = "openhealth-app-api"
includeBuild("../openhealth-domain")
includeBuild("../openhealth-infrastructure-jdbc")
include("openhealth-api", "openhealth-core", "openhealth-core-infrastructure-jdbc", "openhealth-contracts")
includeBuild("../openhealth-infrastructure-fhir-api")
include("openhealth-api-fhir", "openhealth-api-measurements")
include("openhealth-api-dicom")
