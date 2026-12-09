package io.bigmoeonedge.app.engine

import io.bigmoeonedge.app.R
import io.bigmoeonedge.app.chat.Text
import java.util.concurrent.ConcurrentHashMap

/**
 * The engine's own words, in the app's language.
 *
 * `GET /api/params` describes the parameter table to every front-end and describes it in English:
 * the core carries no message catalogue (`core/src` has no i18n), so one server can serve the CLI,
 * the desktop and the web only by naming its rows in one language. The app therefore keeps a table
 * of its own, resource names derived from the engine's keys and values, and lays it over the answer
 * once, where the table is parsed. Every screen then reads the same translated rows: Settings,
 * Models, Metrics and the CSV export.
 *
 * A name with no resource falls back to what the engine said, so a knob the engine gains shows up
 * in English instead of vanishing, and a translation may lag the table without breaking it.
 * Nothing here touches the engine: its own output, its logs and the CLI keep their English.
 */
object ParamWords {
    /** `values` and `values-ru` hold the same names; a lookup is done once per name. */
    private val ids = ConcurrentHashMap<String, Int>()

    /** The id of the string named [name], or 0 where this build has none. */
    private fun id(name: String): Int = ids.getOrPut(name) {
        runCatching { R.string::class.java.getField(name).getInt(null) }.getOrDefault(0)
    }

    /** [english] in the device's language, where this build has a word for it. */
    private fun say(w: Text?, name: String, english: String): String {
        if (w == null) return english
        val res = id(name)
        return if (res == 0) english else w.get(res)
    }

    /**
     * A key or a value as a resource name carries it: lower case, and every run of other characters
     * one `_`. `ctx-size` gives `ctx_size`, `-1` gives `1`: the same rule the table of names was
     * generated with, so a row keeps its name while the engine's own words change.
     */
    private fun slug(text: String): String {
        val out = StringBuilder()
        for (c in text.trim().lowercase()) {
            when {
                c in 'a'..'z' || c in '0'..'9' -> out.append(c)
                out.isNotEmpty() && out[out.length - 1] != '_' -> out.append('_')
            }
        }
        return out.toString().trim('_').ifEmpty { "x" }
    }

    /** [spec] with its words in the device's language; the numbers and values are left as they are. */
    fun of(spec: ParamSpec, w: Text?): ParamSpec {
        if (w == null) return spec
        val row = "pw_p_" + slug(spec.key)
        val group = "pw_g_" + slug(spec.group)
        return spec.copy(
            label = say(w, row + "_label", spec.label),
            help = say(w, row + "_help", spec.help),
            details = say(w, row + "_details", spec.details),
            groupLabel = say(w, group + "_label", spec.groupLabel),
            groupHelp = say(w, group + "_help", spec.groupHelp),
            choices = spec.choices.map { (value, label) -> value to say(w, row + "_c_" + slug(value), label) },
            special = spec.special.map { (value, label) -> value to say(w, row + "_s_" + slug(value), label) },
        )
    }

    /** [specs] in the device's language, in the order the engine gave them. */
    fun all(specs: List<ParamSpec>, w: Text?): List<ParamSpec> = if (w == null) specs else specs.map { of(it, w) }
}