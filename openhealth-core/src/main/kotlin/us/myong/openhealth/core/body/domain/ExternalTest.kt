package us.myong.openhealth.core.body.domain

data class ExternalTest(val source: String, val device: String, val test: String) {
    fun requireComplete() = require(source.isNotBlank() && device.isNotBlank() && test.isNotBlank())
}
