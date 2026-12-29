package us.myong.openhealth.api.ai.presentation.http

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import us.myong.openhealth.api.ai.application.query.AnalysisHistory
import us.myong.openhealth.api.ai.application.query.HistoryDenied
import us.myong.openhealth.core.kernel.domain.ClinicalIdentity

@RestController
@ConditionalOnProperty(name = ["openhealth.analysis.history-enabled"], havingValue = "true")
class AnalysisController(private val query: AnalysisHistory) {
    @GetMapping("/api/ai/{patient}/{kind:jobs|reports}")
    fun history(identity: ClinicalIdentity, @PathVariable patient: String, @PathVariable kind: String,
                @RequestParam(defaultValue = "1") page: Int, @RequestParam(defaultValue = "20") size: Int) =
        query.page(identity, patient, kind, page, size)

    @ExceptionHandler(HistoryDenied::class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    fun denied() = Unit

    @ExceptionHandler(IllegalArgumentException::class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    fun invalid() = Unit
}
