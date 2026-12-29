package us.myong.openhealth.infrastructure.jpa

import jakarta.persistence.*
import org.hibernate.annotations.Immutable

@Entity
@Immutable
@Table(name = "emr_chart")
@IdClass(ChartKey::class)
class ChartRow(
    @field:Id @field:Column(name = "patient_id") var stream: String = "",
    @field:Id var revision: Int = 0,
    var payload: ByteArray = byteArrayOf(),
)
