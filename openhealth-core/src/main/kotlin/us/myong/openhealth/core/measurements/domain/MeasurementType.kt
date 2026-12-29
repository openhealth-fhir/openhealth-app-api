package us.myong.openhealth.core.measurements.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.util.UUID

data class MeasurementType(val id: MeasurementTypeId, val name: String, val unit: String, val created: Instant) {
    init {
        require(name.isNotBlank() && name.length <= 100 && unit.isNotBlank() && unit.length <= 30) { "name and unit required" }
    }

    fun edit(name: String?, unit: String?) = copy(name = name ?: this.name, unit = unit ?: this.unit)

    fun measure(value: BigDecimal, at: Instant, now: Instant): Measurement {
        require(value.scale() in -32..32 && value.precision() <= 48)
        val rounded = value.setScale(4, RoundingMode.HALF_UP)
        require(rounded.precision() <= 12)
        return Measurement(UUID.randomUUID(), id, rounded, at, now)
    }
}
