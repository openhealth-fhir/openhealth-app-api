package us.myong.openhealth.core.kernel.domain

class RevisionConflict : RuntimeException()

fun version(actual: Int, expected: Int) {
    if (actual != expected) throw RevisionConflict()
}

fun allowed(condition: Boolean) {
    if (!condition) throw InvalidTransition()
}
