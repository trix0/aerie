package app.tasker.shared.kernel

/** Time source, injected so domain logic stays deterministic in tests. */
fun interface Clock {
    fun nowMillis(): Long

    companion object {
        val System: Clock = Clock { java.lang.System.currentTimeMillis() }
    }
}
