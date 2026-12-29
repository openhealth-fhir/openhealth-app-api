package us.myong.openhealth.core.kernel.infrastructure.jdbc

import javax.sql.DataSource
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.beans.factory.ObjectProvider
import us.myong.openhealth.infrastructure.JdbcModule
import us.myong.openhealth.infrastructure.JdbcStorage

@Configuration
class Transactions {
    @Bean
    fun aggregateTransaction(source: DataSource, manager: PlatformTransactionManager, modules: ObjectProvider<JdbcModule>) =
        JdbcStorage(source, modules.orderedStream().toList(), manager)
}
