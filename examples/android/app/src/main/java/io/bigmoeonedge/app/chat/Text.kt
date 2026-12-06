package io.bigmoeonedge.app.chat

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.util.Locale

/**
 * A string resource resolved with its arguments: the app's words as this device says them.
 *
 * The rules that build a sentence out of numbers (the line under an answer, the figures it opens
 * to) take one of these instead of a [Context]. The words stay resources, the numbers group and
 * mark their fractions the way the language does, and the rules stay testable off the device,
 * where a test hands them the resources it read.
 */
interface Text {
    /** The language the words are in: numbers group, and mark their fractions, as that language does. */
    val locale: Locale

    /** The words of [id], with [args] in its placeholders. */
    fun get(@StringRes id: Int, vararg args: Any): String

    /** The words of [id] for [count] of a thing: the form this language uses for that many. */
    fun quan(@PluralsRes id: Int, count: Int, vararg args: Any): String
}

/** These words in the device's language. */
fun Context.asText(): Text {
    val context = this
    return object : Text {
        override val locale: Locale get() = context.resources.configuration.locales[0]
        override fun get(id: Int, vararg args: Any): String = context.getString(id, *args)

        override fun quan(id: Int, count: Int, vararg args: Any): String =
            context.resources.getQuantityString(id, count, *args)
    }
}
