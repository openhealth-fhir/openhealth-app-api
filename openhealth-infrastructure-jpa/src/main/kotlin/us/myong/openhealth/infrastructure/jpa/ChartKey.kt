package us.myong.openhealth.infrastructure.jpa

import java.io.Serializable

data class ChartKey(var stream: String = "", var revision: Int = 0) : Serializable
