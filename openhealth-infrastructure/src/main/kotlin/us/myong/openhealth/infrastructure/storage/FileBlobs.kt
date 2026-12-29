package us.myong.openhealth.infrastructure.storage

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE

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
