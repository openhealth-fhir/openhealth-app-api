package us.myong.openhealth.api.fhir.application

import com.fasterxml.jackson.databind.node.ObjectNode
import us.myong.openhealth.core.fhir.domain.ResourceRevision

data class Record(val state: ResourceRevision, val json: ObjectNode)
