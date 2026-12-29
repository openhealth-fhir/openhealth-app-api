package us.myong.openhealth.infrastructure.jpa

import jakarta.persistence.*
import java.io.Serializable
import org.hibernate.annotations.Immutable
import org.springframework.boot.autoconfigure.domain.EntityScan
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import us.myong.openhealth.emr.infrastructure.EventProjection

@Configuration
@EntityScan(basePackageClasses = [ChartRow::class])
class ProjectionConfiguration

data class ChartKey(var stream: String = "", var revision: Int = 0) : Serializable

@Entity
@Immutable
@Table(name = "emr_chart")
@IdClass(ChartKey::class)
class ChartRow(
    @field:Id @field:Column(name = "patient_id") var stream: String = "",
    @field:Id var revision: Int = 0,
    var payload: ByteArray = byteArrayOf(),
)

@Repository
@Transactional(readOnly = true)
class JpaEventProjection(private val manager: EntityManager) : EventProjection {
    override fun rows(stream: String): List<Pair<Int, ByteArray>> =
        manager.createQuery("select e from ChartRow e where e.stream = :stream order by e.revision", ChartRow::class.java)
            .setParameter("stream", stream).resultList.map { it.revision to it.payload }
}
