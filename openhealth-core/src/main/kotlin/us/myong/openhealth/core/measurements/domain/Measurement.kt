package us.myong.openhealth.core.measurements.domain

import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

data class Measurement(val id: UUID, val type: MeasurementTypeId, val value: BigDecimal,
                       val measured: Instant, val created: Instant)
