plugins {
    `java-library`
    id("com.google.protobuf")
}

dependencies {
    api(platform("io.grpc:grpc-bom:1.83.0"))
    api("io.grpc:grpc-protobuf")
    api("io.grpc:grpc-stub")
    api("com.google.protobuf:protobuf-java:4.33.5")
    compileOnly("javax.annotation:javax.annotation-api:1.3.2")
}

val schema = rootProject.file("../openhealth-grpc/proto")
require(listOf("clinic.proto", "emr.proto").all { schema.resolve(it).isFile }) {
    "Place openhealth-grpc next to openhealth-app-api"
}
sourceSets.main { proto { setSrcDirs(listOf(schema)) } }
protobuf {
    protoc { artifact = "com.google.protobuf:protoc:4.33.5" }
    plugins { create("grpc") { artifact = "io.grpc:protoc-gen-grpc-java:1.83.0" } }
    generateProtoTasks { all().forEach { it.plugins { create("grpc") } } }
}
