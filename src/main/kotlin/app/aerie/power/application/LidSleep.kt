package app.aerie.power.application

/**
 * Port: whether this computer goes to sleep when its lid is closed (a system setting, not Aerie's own). Turning it
 * off keeps Aerie and its agents running with the lid shut. Implemented per OS in infrastructure; calls run programs,
 * so make them off the UI thread.
 */
interface LidSleep {
    /** Whether this computer can change it from Aerie at all. */
    val supported: Boolean

    /** What staying awake covers here, for the user, e.g. "while plugged in". */
    val scope: String

    /** Whether it stays awake with the lid closed now; null when that cannot be read. */
    fun staysAwake(): Boolean?

    /** Turns staying awake on or off; may ask for an administrator's password. Returns why it failed, or null. */
    fun setStaysAwake(awake: Boolean): String?

    companion object {
        val None = object : LidSleep {
            override val supported = false
            override val scope = ""
            override fun staysAwake(): Boolean? = null
            override fun setStaysAwake(awake: Boolean): String? = "Not available on this computer."
        }
    }
}
