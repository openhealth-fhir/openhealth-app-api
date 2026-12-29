package us.myong.openhealth.api.ai.application.query

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import us.myong.openhealth.core.kernel.domain.ClinicalIdentity
import us.myong.openhealth.domain.model.PatientId
import us.myong.openhealth.domain.port.AIJobHistory
import us.myong.openhealth.domain.port.AIReportRepository
import us.myong.openhealth.domain.port.PageRequest

class HistoryDenied : RuntimeException()

data class HistoryItem(val id: String, val version: Long, val status: String)
data class HistoryPage(val page: Int, val total: Long, val items: List<HistoryItem>)

@Service
@Transactional(readOnly = true)
@ConditionalOnProperty(name = ["openhealth.analysis.history-enabled"], havingValue = "true")
class AnalysisHistory(private val jobs: AIJobHistory, private val reports: AIReportRepository) {
    fun page(identity: ClinicalIdentity, id: String, kind: String, page: Int, size: Int): HistoryPage {
        if ("ai.read" !in identity.scopes || (identity.claims["ai_patients"] as? List<*>)?.contains(id) != true)
            throw HistoryDenied()
        require(page >= 1 && size in 1..100)
        val patient = PatientId(id)
        val request = PageRequest(page, size)
        return when (kind) {
            "jobs" -> jobs.forPatient(patient, request).let { result ->
                HistoryPage(page, result.totalItems, result.items.map {
                    check(it.aggregate.patientId == patient)
                    HistoryItem(it.aggregate.id.value, it.version, it.aggregate.execution.status.name)
                })
            }
            "reports" -> reports.findByPatient(patient, request).let { result ->
                HistoryPage(page, result.totalItems, result.items.map {
                    check(it.aggregate.patientId == patient)
                    HistoryItem(it.aggregate.id.value, it.version, it.aggregate.status.name)
                })
            }
            else -> throw IllegalArgumentException()
        }
    }
}
