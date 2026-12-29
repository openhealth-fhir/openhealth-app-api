package us.myong.openhealth.infrastructure.storage.s3

import java.net.URI
import java.time.Duration
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.S3ClientBuilder
import software.amazon.awssdk.services.s3.S3Configuration as S3Options
import us.myong.openhealth.infrastructure.storage.BlobStore

@Configuration
@ConditionalOnProperty(name = ["openhealth.storage.mode"], havingValue = "s3")
class S3Configuration {
    @Bean(destroyMethod = "close")
    fun archiveClient(
        @Value("\${openhealth.storage.s3.region}") region: String,
        @Value("\${openhealth.storage.s3.endpoint:}") endpoint: String,
        @Value("\${openhealth.storage.s3.path-style:true}") pathStyle: Boolean,
    ): S3Client = clientBuilder(region, endpoint, pathStyle).build()

    internal fun clientBuilder(region: String, endpoint: String, pathStyle: Boolean): S3ClientBuilder {
        val builder = S3Client.builder().region(Region.of(region))
            .serviceConfiguration(S3Options.builder().pathStyleAccessEnabled(pathStyle)
                .chunkedEncodingEnabled(false).build())
            .httpClientBuilder(UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(5))
                .socketTimeout(Duration.ofSeconds(30)))
            .overrideConfiguration { it.apiCallTimeout(Duration.ofSeconds(60)) }
        if (endpoint.isNotBlank()) {
            val uri = URI(endpoint)
            require(uri.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null)
            require(uri.scheme == "https" || uri.scheme == "http" && uri.host in setOf("localhost", "127.0.0.1", "[::1]"))
            builder.endpointOverride(uri)
        }
        return builder
    }

    @Bean
    fun s3Blobs(archiveClient: S3Client, @Value("\${openhealth.storage.s3.bucket}") bucket: String,
                @Value("\${openhealth.storage.s3.prefix:events}") prefix: String): BlobStore =
        S3Blobs(archiveClient, bucket, prefix)
}
