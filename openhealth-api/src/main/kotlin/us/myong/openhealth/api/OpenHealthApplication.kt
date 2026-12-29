package us.myong.openhealth.api

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication(excludeName = ["us.myong.openhealth.infrastructure.AnalysisAutoConfiguration",
    "org.springframework.boot.autoconfigure.mongo.MongoAutoConfiguration"],
    scanBasePackages = ["us.myong.openhealth.api", "us.myong.openhealth.core", "us.myong.openhealth.emr",
    "us.myong.openhealth.infrastructure.security", "us.myong.openhealth.infrastructure.storage",
    "us.myong.openhealth.infrastructure.jpa", "us.myong.openhealth.infrastructure.cache",
    "us.myong.openhealth.infrastructure.ai", "us.myong.openhealth.infrastructure.events",
    "us.myong.openhealth.infrastructure.kafka", "us.myong.openhealth.infrastructure.pgmq", "us.myong.openhealth.infrastructure.redis",
    "us.myong.openhealth.infrastructure.mongodb"])
class OpenHealthApplication

fun main(args: Array<String>) {
    runApplication<OpenHealthApplication>(*args)
}
