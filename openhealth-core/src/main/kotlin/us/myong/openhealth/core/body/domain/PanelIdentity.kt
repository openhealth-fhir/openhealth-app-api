package us.myong.openhealth.core.body.domain

import us.myong.openhealth.core.kernel.domain.allowed
import us.myong.openhealth.core.kernel.domain.version
import us.myong.openhealth.domain.model.BodyMeasurement

data class ExternalTest(val source: String, val device: String, val test: String) {
    fun requireComplete() = require(source.isNotBlank() && device.isNotBlank() && test.isNotBlank())
}

data class PanelIdentity(val key: ExternalTest, val measuredAt: String, val visit: String, val screening: String) {
    fun revise(replacement: PanelIdentity, current: Int, expected: Int, voided: Boolean, reason: String) {
        version(current, expected)
        allowed(!voided)
        require(this == replacement && reason.isNotBlank())
    }

    fun validate(measurements: List<BodyMeasurement>) {
        require(measurements.isNotEmpty())
        require(measurements.distinctBy { it.metric to it.region }.size == measurements.size)
    }
}
