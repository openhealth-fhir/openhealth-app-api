package us.myong.openhealth.api.measurements.application.query

import com.fasterxml.jackson.databind.ObjectMapper
import java.time.Instant
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import us.myong.openhealth.api.measurements.application.*
import us.myong.openhealth.core.kernel.infrastructure.repository.Journal

@Service
@Transactional(readOnly = true)
class MeasurementQuery(private val journal: Journal, private val mapper: ObjectMapper) {
    fun types(member: Member): List<Map<String, String>> {
        val book = MeasurementBook(journal.load(member.stream), mapper)
        return book.types.values.sortedBy { it.name }.map {
            it.row(member.patient) + ("measurement_count" to book.values[it.id.value.toString()].orEmpty().size.toString())
        }
    }

    fun measurements(member: Member, type: String, limit: Int) =
        MeasurementBook(journal.load(member.stream), mapper).run {
            require(limit in 0..10000)
            values[type].orEmpty().sortedByDescending { Instant.parse(it["measured_at"].asText()) }.take(limit)
        }
}
