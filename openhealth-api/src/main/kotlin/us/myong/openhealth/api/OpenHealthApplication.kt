package us.myong.openhealth.api

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication(scanBasePackages = ["us.myong.openhealth.api", "us.myong.openhealth.core", "us.myong.openhealth.emr"])
class OpenHealthApplication

fun main(args: Array<String>) {
    runApplication<OpenHealthApplication>(*args)
}
