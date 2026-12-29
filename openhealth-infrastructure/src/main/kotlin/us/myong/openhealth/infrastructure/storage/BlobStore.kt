package us.myong.openhealth.infrastructure.storage

import com.github.f4b6a3.ulid.UlidCreator
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager as Transactions
import us.myong.openhealth.emr.infrastructure.ExternalPayloads

interface BlobStore {
    fun create(key: String, data: ByteArray)
    fun read(key: String, size: Int): ByteArray
    fun remove(key: String)
}

fun objectName(key: String): String {
    require(key.matches(Regex("[0-7][0-9A-HJKMNP-TV-Z]{25}")))
    return "$key.bin"
}

class FileBlobs(root: Path) : BlobStore {
    private val directory = Files.createDirectories(root).toRealPath()
    private fun file(key: String) = directory.resolve(objectName(key))

    override fun create(key: String, data: ByteArray) {
        Files.newOutputStream(file(key), CREATE_NEW, WRITE).use { it.write(data) }
    }

    override fun read(key: String, size: Int): ByteArray = Files.newInputStream(file(key), NOFOLLOW_LINKS).use {
        it.readNBytes(size + 1).also { bytes -> check(bytes.size == size) }
    }

    override fun remove(key: String) { Files.deleteIfExists(file(key)) }
}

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

class ManagedPayloads(private val store: BlobStore?, private val threshold: Int) : ExternalPayloads {
    init { require(threshold > 0) }

    override fun shouldStore(size: Int) = store != null && size >= threshold

    override fun put(bytes: ByteArray): String {
        val target = requireNotNull(store)
        check(Transactions.isActualTransactionActive() && Transactions.isSynchronizationActive())
        val key = UlidCreator.getUlid().toString()
        target.create(key, bytes)
        Transactions.registerSynchronization(object : TransactionSynchronization {
            override fun afterCompletion(status: Int) {
                if (status == TransactionSynchronization.STATUS_ROLLED_BACK) target.remove(key)
            }
        })
        return key
    }

    override fun read(key: String, size: Int): ByteArray {
        require(size in 28 until Int.MAX_VALUE)
        return checkNotNull(store) { "Configure the original external storage to read this stream" }.read(key, size)
    }
}
