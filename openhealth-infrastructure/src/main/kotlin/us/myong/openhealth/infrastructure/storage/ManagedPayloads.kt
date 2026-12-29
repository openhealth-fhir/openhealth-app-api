package us.myong.openhealth.infrastructure.storage

import com.github.f4b6a3.ulid.UlidCreator
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager as Transactions
import us.myong.openhealth.emr.infrastructure.ExternalPayloads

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
