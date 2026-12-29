package us.myong.openhealth.infrastructure.storage

import java.nio.file.Path
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import us.myong.openhealth.emr.infrastructure.ExternalPayloads

@Configuration
class StorageConfiguration {
    @Bean
    fun payloadStorage(
        @Value("\${openhealth.storage.mode:inline}") mode: String,
        @Value("\${openhealth.storage.directory:}") directory: String,
        @Value("\${openhealth.storage.threshold:1048576}") threshold: Int,
        s3: BlobStore?,
    ): ExternalPayloads {
        val backend = when (mode) {
            "inline" -> null
            "file" -> FileBlobs(Path.of(directory).also { require(it.isAbsolute) })
            "s3" -> requireNotNull(s3)
            else -> error("Unsupported openhealth.storage.mode")
        }
        return ManagedPayloads(backend, threshold)
    }
}
