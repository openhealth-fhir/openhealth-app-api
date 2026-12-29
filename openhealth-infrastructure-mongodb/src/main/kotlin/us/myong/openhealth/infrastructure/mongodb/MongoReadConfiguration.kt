package us.myong.openhealth.infrastructure.mongodb

import com.mongodb.ConnectionString
import com.mongodb.MongoClientSettings
import com.mongodb.client.MongoClients
import java.util.concurrent.TimeUnit
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
@ConditionalOnProperty(name = ["openhealth.mongo.enabled"], havingValue = "true")
class MongoReadConfiguration {
    @Bean(destroyMethod = "close")
    fun projectionClient(@Value("\${openhealth.mongo.uri}") uri: String) =
        MongoClients.create(MongoClientSettings.builder().applyConnectionString(ConnectionString(uri))
            .applyToClusterSettings { it.serverSelectionTimeout(2, TimeUnit.SECONDS) }
            .applyToSocketSettings { it.readTimeout(5, TimeUnit.SECONDS) }.build())
}
