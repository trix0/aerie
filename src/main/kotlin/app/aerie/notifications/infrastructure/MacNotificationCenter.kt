package app.aerie.notifications.infrastructure

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer

/**
 * macOS notifications posted as Aerie itself (through `NSUserNotificationCenter`, via the Objective-C runtime), so
 * clicking one brings Aerie to the front. Notifications made with `osascript` belong to Script Editor instead, and a
 * click opens Script Editor. Only works in the installed app: a process without a bundle id (e.g. `gradlew run`) has
 * no notification center, and [post] then returns false.
 */
internal object MacNotificationCenter {
    /** Fixed-argument signatures only: on Apple silicon `objc_msgSend` must not be called as a variadic function. */
    @Suppress("FunctionName")
    private interface ObjC : Library {
        fun objc_getClass(name: String): Pointer?
        fun sel_registerName(name: String): Pointer
        fun objc_msgSend(receiver: Pointer?, selector: Pointer): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, arg: Pointer?): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, arg: String): Pointer?
    }

    private val objc: ObjC? by lazy {
        try {
            Native.load("objc", ObjC::class.java)
        } catch (_: Throwable) {
            null
        }
    }

    /** The notification center, or null when this process is not a bundled app. */
    private val center: Pointer? by lazy {
        val o = objc ?: return@lazy null
        try {
            val bundle = o.send(o.objc_getClass("NSBundle"), "mainBundle")
            if (o.send(bundle, "bundleIdentifier") == null) return@lazy null
            o.send(o.objc_getClass("NSUserNotificationCenter"), "defaultUserNotificationCenter")
        } catch (_: Throwable) {
            null
        }
    }

    /** Shows a notification; false when it could not be posted this way (then use another). */
    fun post(title: String, subtitle: String, text: String, sound: String?): Boolean {
        val o = objc ?: return false
        val c = center ?: return false
        return try {
            val n = o.send(o.send(o.objc_getClass("NSUserNotification"), "alloc"), "init") ?: return false
            o.send(n, "setTitle:", o.string(title))
            o.send(n, "setSubtitle:", o.string(subtitle))
            o.send(n, "setInformativeText:", o.string(text))
            if (sound != null) o.send(n, "setSoundName:", o.string(sound))
            o.send(c, "deliverNotification:", n)
            o.send(n, "release")
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun ObjC.send(receiver: Pointer?, selector: String): Pointer? = objc_msgSend(receiver, sel_registerName(selector))
    private fun ObjC.send(receiver: Pointer?, selector: String, arg: Pointer?): Pointer? = objc_msgSend(receiver, sel_registerName(selector), arg)
    private fun ObjC.string(s: String): Pointer? = objc_msgSend(objc_getClass("NSString"), sel_registerName("stringWithUTF8String:"), s)
}
