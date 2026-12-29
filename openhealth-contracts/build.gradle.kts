plugins {
    `java-library`
    id("com.google.protobuf")
}

dependencies {
    api(platform(libs.grpcPlatform))
    api("io.grpc:grpc-protobuf")
    api("io.grpc:grpc-stub")
    api(libs.protobufJava)
    compileOnly(libs.annotationApi)
}

val schema = rootProject.file("../openhealth-grpc/proto")
require(listOf("clinic.proto", "emr.proto").all { schema.resolve(it).isFile }) {
    "Place openhealth-grpc next to openhealth-app-api"
}
sourceSets.main { proto { setSrcDirs(listOf(schema)) } }
protobuf {
    protoc { artifact = "com.google.protobuf:protoc:${libs.versions.protobuf.get()}" }
    plugins { create("grpc") { artifact = "io.grpc:protoc-gen-grpc-java:${libs.versions.grpc.get()}" } }
    generateProtoTasks { all().forEach { it.plugins { create("grpc") } } }
}
