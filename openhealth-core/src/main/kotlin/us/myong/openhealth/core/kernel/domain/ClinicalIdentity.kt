package us.myong.openhealth.core.kernel.domain

/** Verified identity and purpose-specific grants. No credentials are retained. */
class ClinicalIdentity(val subject: String, val scopes: Set<String>, val claims: Map<String, Any>)
