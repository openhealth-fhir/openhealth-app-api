package us.myong.openhealth.infrastructure.ai

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import us.myong.openhealth.infrastructure.AnalysisJdbc
import us.myong.openhealth.infrastructure.AnalysisJobs
import us.myong.openhealth.infrastructure.AnalysisRepositories
import us.myong.openhealth.infrastructure.JdbcStorage

@Configuration
@ConditionalOnProperty(name = ["openhealth.analysis.history-enabled"], havingValue = "true")
class AnalysisStorage {
    @Bean fun analysisModule() = AnalysisJdbc
    @Bean fun analysisRepositories(storage: JdbcStorage) = AnalysisRepositories(storage)
    @Bean fun jobHistory(repositories: AnalysisRepositories): AnalysisJobs = repositories.jobs
    @Bean fun insightReports(repositories: AnalysisRepositories) = repositories.reports
}
