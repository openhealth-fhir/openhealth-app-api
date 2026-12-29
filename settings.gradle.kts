pluginManagement { repositories { mavenCentral(); gradlePluginPortal() } }
rootProject.name = "openhealth-app-api"
includeBuild("../openhealth-domain")
includeBuild("../openhealth-infrastructure-jdbc")
include("openhealth-api", "openhealth-core", "openhealth-core-infrastructure-jdbc", "openhealth-contracts")
includeBuild("../openhealth-infrastructure-fhir-api")
include("openhealth-api-fhir", "openhealth-api-measurements")
include("openhealth-api-dicom")
include("openhealth-infrastructure", "openhealth-infrastructure-jpa", "openhealth-infrastructure-s3", "openhealth-spring-security")
includeBuild("../openhealth-infrastructure-ai") {
    name = "shared-analysis"
}
include("openhealth-api-ai", "openhealth-adapter-ai", "openhealth-infrastructure-cache")
include("openhealth-infrastructure-events", "openhealth-infrastructure-kafka", "openhealth-infrastructure-pgmq", "openhealth-infrastructure-redis", "openhealth-infrastructure-mongodb")
include("openhealth-api-kernel", "openhealth-api-records", "openhealth-api-imaging", "openhealth-api-care", "openhealth-api-personal")
