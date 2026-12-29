package us.myong.openhealth.api.body.application

import com.github.f4b6a3.ulid.UlidCreator
import io.grpc.Status
import us.myong.openhealth.core.body.domain.*
import java.time.OffsetDateTime
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.core.kernel.domain.*
import us.myong.openhealth.domain.model.*

@JvmInline value class PanelId(val value: String = UlidCreator.getUlid().toString())

class BodyLedger(history: List<BodyPanel>) {
    val revisions = history.groupBy { it.panelId }
    val current = revisions.values.map { it.last() }

    fun decide(method: String, change: BodyChange, now: String): BodyRecordResult {
        val rev = change.revision
        val create = method == "Record" || method == "RecordOrMatch"
        val void = method == "Void"
        require(create == change.panelId.isEmpty() && change.hasInput() != void)
        val old = revisions[change.panelId]?.last()
        if (!create && old == null) throw Status.NOT_FOUND.asRuntimeException()
        if (create) version(0, rev.expectedVersion)
        val input = if (void) old!!.input else change.input
        validate(input)
        if (old != null) identity(old.input).revise(identity(input), old.version, rev.expectedVersion, old.voided, rev.reason)
        if (method == "Record") require(input.testId.isEmpty())
        val result = BodyRecordResult.newBuilder().setRequestId(rev.requestId)
        if (method == "RecordOrMatch") {
            key(input).requireComplete()
            val matches = current.filter { key(it.input) == key(input) }
            if (matches.size > 1) throw Status.FAILED_PRECONDITION.asRuntimeException()
            if (matches.isNotEmpty()) return result.setPanel(matches.single())
                .setOutcome(BodyRecordResult.Outcome.EXISTING).build()
        }
        val panel = BodyPanel.newBuilder().setPatientId(rev.patientId)
            .setPanelId(old?.panelId ?: PanelId().value).setVersion(rev.expectedVersion + 1)
            .setInput(input).setVoided(void).setRecordedAt(now).setReason(rev.reason)
        return result.setPanel(panel).setOutcome(BodyRecordResult.Outcome.CREATED).build()
    }

    private fun identity(input: BodyInput) = PanelIdentity(key(input), input.measuredAt, input.visitId, input.screeningId)
    private fun key(input: BodyInput) = ExternalTest(input.source, input.deviceId, input.testId)

    private fun validate(input: BodyInput) {
        OffsetDateTime.parse(input.measuredAt)
        require(input.source.isNotBlank() && input.valuesCount in 1..96)
        val measurements = input.valuesList.map {
            val metric = BodyMetric.valueOf(it.metric.name)
            val unit = when (metric.clinicalUnit) {
                ClinicalUnit.KILOCALORIE_PER_DAY -> "kcal/day"
                ClinicalUnit.RATIO -> "1"
                ClinicalUnit.LEVEL -> "level"
                ClinicalUnit.SCORE -> "score"
                else -> metric.unit
            }
            require(it.unit == unit && it.decimalValue.matches(Regex("[0-9]{1,32}(\\.[0-9]{1,32})?")))
            BodyMeasurement(metric, it.decimalValue.toBigDecimal(),
                if (it.regionValue == 0) null else BodyRegion.valueOf(it.region.name))
        }
        identity(input).validate(measurements)
        fun decimal(s: String) = s.also { require(it.matches(Regex("-?[0-9]{1,32}(\\.[0-9]{1,32})?"))) }.toBigDecimal()
        with(input) {
            if (hasTargetWeightKg() || hasWeightChangeKg() || hasFatChangeKg() || hasMuscleChangeKg())
                BodyCompositionTargets(if (hasTargetWeightKg()) decimal(targetWeightKg) else null,
                    if (hasWeightChangeKg()) decimal(weightChangeKg) else null,
                    if (hasFatChangeKg()) decimal(fatChangeKg) else null,
                    if (hasMuscleChangeKg()) decimal(muscleChangeKg) else null)
        }
    }
}
