package us.myong.openhealth.infrastructure.storage

interface BlobStore {
    fun create(key: String, data: ByteArray)
    fun read(key: String, size: Int): ByteArray
    fun remove(key: String)
}

fun objectName(key: String): String {
    require(key.matches(Regex("[0-7][0-9A-HJKMNP-TV-Z]{25}")))
    return "$key.bin"
}
