package app.aerie.power.infrastructure

import app.aerie.power.application.LidSleep
import java.io.File
import java.util.concurrent.TimeUnit

/** The [LidSleep] adapter for the OS Aerie runs on. */
object SystemLidSleep {
    fun forThisComputer(): LidSleep {
        val os = System.getProperty("os.name").lowercase()
        return when {
            "mac" in os -> MacLidSleep()
            "win" in os -> WindowsLidSleep()
            else -> LidSleep.None
        }
    }
}

/** Runs a program, output and errors together, at most [seconds]; (exit code, output), exit -1 when it could not start. */
internal fun runProgram(args: List<String>, seconds: Long = 15): Pair<Int, String> {
    val process = try {
        ProcessBuilder(args).redirectErrorStream(true).start()
    } catch (e: java.io.IOException) {
        return -1 to (e.message ?: "could not start ${args.first()}")
    }
    process.outputStream.close()
    val output = StringBuilder()
    val reader = Thread { process.inputStream.bufferedReader().forEachLine { synchronized(output) { output.appendLine(it) } } }
        .apply { isDaemon = true; start() }
    if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        return -1 to "${args.first()} did not finish in $seconds seconds."
    }
    reader.join(1_000)
    return process.exitValue() to synchronized(output) { output.toString() }
}

/**
 * macOS: `pmset -a disablesleep 1` keeps the Mac awake with the lid closed (on battery too), `0` lets it sleep again.
 * Changing it needs an administrator, so it runs through osascript, which shows macOS's own password dialog.
 */
internal class MacLidSleep : LidSleep {
    override val supported = true
    override val scope = "on battery too, until you turn it off"

    override fun staysAwake(): Boolean? {
        val (code, output) = runProgram(listOf("/usr/bin/pmset", "-g"))
        if (code != 0) return null
        // "SleepDisabled		1" is listed only on Macs that know the setting; missing means it is off.
        return sleepDisabledIn(output)
    }

    companion object {
        private val SLEEP_DISABLED = Regex("""SleepDisabled\s+(\d)""")

        /** From `pmset -g`. */
        fun sleepDisabledIn(output: String): Boolean = SLEEP_DISABLED.find(output)?.groupValues?.get(1) == "1"
    }

    override fun setStaysAwake(awake: Boolean): String? {
        val script = "do shell script \"/usr/bin/pmset -a disablesleep ${if (awake) 1 else 0}\" with administrator privileges"
        val (code, output) = runProgram(listOf("/usr/bin/osascript", "-e", script), seconds = 120)
        return when {
            code == 0 -> null
            "-128" in output || "canceled" in output.lowercase() -> "Cancelled: nothing was changed."
            else -> "Could not change it: ${output.trim().ifEmpty { "osascript exited with $code" }}"
        }
    }

}

/**
 * Windows: the power plan's "When I close the lid" while plugged in: Do nothing (0) keeps it awake, Sleep (1) is
 * Windows' default. On battery it still sleeps, so a laptop in a bag does not run hot. Uses powercfg on the active
 * plan, which needs no administrator.
 */
internal class WindowsLidSleep : LidSleep {
    override val supported = true
    override val scope = "while plugged in; on battery it still sleeps"

    private val powercfg = File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32\\powercfg.exe").path

    override fun staysAwake(): Boolean? {
        // /qh: on some laptops the lid setting is hidden, and /q lists nothing for it.
        val (code, output) = runProgram(listOf(powercfg, "/qh", "SCHEME_CURRENT", "SUB_BUTTONS", "LIDACTION"))
        if (code != 0) return null
        // The labels are translated, but the current values are the last two 0x numbers: plugged in, then on battery.
        return pluggedInStaysAwakeIn(output)
    }

    override fun setStaysAwake(awake: Boolean): String? {
        val value = if (awake) DO_NOTHING else SLEEP
        for (args in listOf(
            listOf(powercfg, "/setacvalueindex", "SCHEME_CURRENT", "SUB_BUTTONS", "LIDACTION", value.toString()),
            listOf(powercfg, "/setactive", "SCHEME_CURRENT"),
        )) {
            val (code, output) = runProgram(args)
            if (code != 0) return "Could not change it: ${output.trim().ifEmpty { "powercfg exited with $code" }}"
        }
        return null
    }

    companion object {
        private val HEX = Regex("""0x[0-9a-fA-F]{8}""")
        private const val DO_NOTHING = 0L
        private const val SLEEP = 1L

        /** From `powercfg /qh … LIDACTION`: whether closing the lid while plugged in does nothing; null if not listed. */
        fun pluggedInStaysAwakeIn(output: String): Boolean? {
            // The labels are translated, but the current values are the last two 0x numbers: plugged in, then on battery.
            val values = HEX.findAll(output).map { it.value.removePrefix("0x").toLong(16) }.toList()
            if (values.size < 2) return null
            return values[values.size - 2] == DO_NOTHING
        }
    }
}
