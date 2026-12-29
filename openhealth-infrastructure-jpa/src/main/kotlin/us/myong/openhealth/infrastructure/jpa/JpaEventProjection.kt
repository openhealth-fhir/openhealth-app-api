package us.myong.openhealth.infrastructure.jpa

import jakarta.persistence.*
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import us.myong.openhealth.emr.infrastructure.EventProjection

@Repository
@Transactional(readOnly = true)
class JpaEventProjection(private val manager: EntityManager) : EventProjection {
    override fun rows(stream: String): List<Pair<Int, ByteArray>> =
        manager.createQuery("select e from ChartRow e where e.stream = :stream order by e.revision", ChartRow::class.java)
            .setParameter("stream", stream).resultList.map { it.revision to it.payload }
}
