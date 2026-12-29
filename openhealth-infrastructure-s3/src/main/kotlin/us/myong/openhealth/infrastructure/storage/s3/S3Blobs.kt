package us.myong.openhealth.infrastructure.storage.s3

import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import us.myong.openhealth.infrastructure.storage.BlobStore
import us.myong.openhealth.infrastructure.storage.objectName

class S3Blobs(private val client: S3Client, private val bucket: String, private val prefix: String) : BlobStore {
    init {
        require(bucket.isNotBlank() && prefix.split('/').all { it.matches(Regex("[A-Za-z0-9_-]+")) })
    }

    private fun path(key: String) = "$prefix/" + objectName(key)

    override fun create(key: String, data: ByteArray) {
        client.putObject({ it.bucket(bucket).key(path(key)).ifNoneMatch("*")
            .contentType("application/octet-stream") }, RequestBody.fromBytes(data))
    }

    override fun read(key: String, size: Int): ByteArray =
        client.getObject { it.bucket(bucket).key(path(key)) }.use { input ->
            if (input.response().contentLength() != size.toLong()) {
                input.abort()
                error("Unexpected object length")
            }
            input.readNBytes(size + 1).also { check(it.size == size) }
        }

    override fun remove(key: String) {
        client.deleteObject { it.bucket(bucket).key(path(key)) }
    }
}
