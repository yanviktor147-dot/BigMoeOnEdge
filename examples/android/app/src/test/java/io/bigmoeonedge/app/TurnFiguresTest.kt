package io.bigmoeonedge.app

import io.bigmoeonedge.app.chat.ConversationStatus
import io.bigmoeonedge.app.chat.ConversationStatus.Facts
import io.bigmoeonedge.app.chat.ConversationStatus.Mood
import io.bigmoeonedge.app.chat.Text
import io.bigmoeonedge.app.chat.TurnFigures
import io.bigmoeonedge.app.chat.Words
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The line under a finished answer, the figures it opens to, and the conversation's status line.
 *
 * The words are resources now, so the test reads the real strings.xml of each res/values folder and
 * formats them
 * the way `Context.getString` does: a rule is checked against the words this app actually ships,
 * in both of its languages, and nothing here can drift from the resources unnoticed.
 */
class TurnFiguresTest {
    /** `res/` of the module, wherever Gradle ran us from. */
    private fun resDir(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            for (res in listOf("src/main/res", "res", "app/src/main/res", "app/res")) {
                if (File(dir, res + "/values/strings.xml").isFile) return File(dir, res)
            }
            dir = dir.parentFile
        }
        error("res/values/strings.xml not found from " + File("").absolutePath)
    }

    /** The strings of one language, keyed by name, as this app ships them. */
    private fun strings(locale: String): Map<String, String> {
        val file = File(resDir(), "$locale/strings.xml")
        assertTrue("missing $file", file.isFile)
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).associate { i ->
            val el = nodes.item(i)
            el.attributes.getNamedItem("name").nodeValue to unescape(el.textContent)
        }
    }

    /** A string resource's backslash escapes, as aapt reads them. */
    private fun unescape(raw: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c != '\\' || i + 1 >= raw.length) {
                out.append(c)
                i++
                continue
            }
            when (val n = raw[i + 1]) {
                'n' -> { out.append('\n'); i += 2 }
                't' -> { out.append('\t'); i += 2 }
                'u' -> { out.append(raw.substring(i + 2, i + 6).toInt(16).toChar()); i += 6 }
                'x' -> { val hex = raw.substring(i + 2, i + 4); out.append(hex.toInt(16).toChar()); i += 4 }
                else -> { out.append(n); i += 2 }
            }
        }
        return out.toString()
    }

    /** The resource id of every `R.string` name, so a [Words] constant can be found in the file. */
    private fun idsByName(): Map<Int, String> {
        val nested = Class.forName("io.bigmoeonedge.app.R\$string")
        return nested.declaredFields.filter { it.type == Int::class.javaPrimitiveType }.associate {
            it.getInt(null) to it.name
        }
    }

    /** One language of the app: what `Context.getString` (and `Resources.getConfiguration`) return. */
    private inner class Res(override val locale: Locale) : Text {
        private val words = strings(if (locale == Locale.ENGLISH) "values" else "values-ru")
        private val names = idsByName()
        private val pluralIds = pluralIdsByName()
        private val plurals = pluralsOf(if (locale == Locale.ENGLISH) "values" else "values-ru")
        override fun get(id: Int, vararg args: Any): String {
            val name = names[id] ?: error("no R.string for id $id")
            val pattern = words[name] ?: error("no <string name=\"$name\">")
            return if (args.isEmpty()) pattern else String.format(locale, pattern, *args)
        }

        override fun quan(id: Int, count: Int, vararg args: Any): String {
            val name = pluralIds[id] ?: error("no R.plurals for id $id")
            val forms = plurals[name] ?: error("no <plurals name=\"$name\">")
            val pattern = forms[quantity(locale, count)] ?: forms["other"]
                ?: error("no plural form of $name for $count")
            return String.format(locale, pattern, *args)
        }
    }

    private val en = Res(Locale.ENGLISH)
    private val ru = Res(Locale.forLanguageTag("ru"))

    private fun summary() = JSONObject(
        """{"tok_s":12.43,"tokens":42,"prefill_s":0.9,"prefill_tps":140.0,"n_prompt":126,"n_past":900,"cache_hit_pct":72.4,
           "flash_wait_s_tok":0.012,"mtp_decodes":0,"mtp_drafted":0}""",
    )

    @Test
    fun theLineIsTgThenPp() {
        val s = summary()
        assertEquals("tg 12.4 tok/s · pp 140 tok/s", TurnFigures.line(s, en))
        // Without the engine's rate, the tokens read over the time it took.
        s.remove("prefill_tps")
        assertEquals("tg 12.4 tok/s · pp 140 tok/s", TurnFigures.line(s, en))
        // Unknown: pp is left out rather than shown as 0.
        s.remove("prefill_s")
        assertEquals("tg 12.4 tok/s", TurnFigures.line(s, en))
        assertEquals("tg 11.1 tok/s", TurnFigures.live(11.06, en))
    }

    /** The web's fixture (ui/src/lib/turnMetrics.test.ts), so the two UIs are checked on the same numbers. */
    private fun web() = JSONObject(
        """{"cancelled":false,"tokens":42,"tok_s":10,"prefill_s":1.25,"prefill_tps":13.6,"n_prompt":17,"n_past":900,
           "cache_hit_pct":81.4,"compute_s_tok":0.07,"flash_wait_s_tok":0.015,"mgmt_s_tok":0.002,"ttft_s":1.25}""",
    )

    @Test
    fun aTokensTimeSplitsIntoWholePercentagesThatAddUpTo100() {
        val t = TurnFigures.timeShares(web())
        assertEquals(listOf("compute", "disk", "mgmt", "other"), t.map { it.key })
        assertEquals(100, t.sumOf { it.pct })
        assertEquals(70, t.first { it.key == "compute" }.pct)
        val odd = web().put("tok_s", 3).put("compute_s_tok", 0.111).put("flash_wait_s_tok", 0.111).put("mgmt_s_tok", 0.111)
        assertEquals(100, TurnFigures.timeShares(odd).sumOf { it.pct })
        assertEquals(emptyList<Any>(), TurnFigures.timeShares(web().put("tok_s", 0)))
        // A part that rounds to nothing is left out.
        assertEquals(listOf("compute", "other"), TurnFigures.timeShares(web().put("flash_wait_s_tok", 0.0).put("mgmt_s_tok", 0.0)).map { it.key })
        assertEquals(listOf(34, 33, 33), TurnFigures.largestRemainder(listOf(1.0, 1.0, 1.0)))
    }

    @Test
    fun theFiguresSayTheTimeSplitOnceAndMemoryAsACount() {
        val f = TurnFigures.of(web(), 16384, 13.9, en)
        assertEquals(listOf("speed", "time", "cache", "prompt", "context"), f.map { it.id })
        val by = f.associateBy { it.id }
        assertEquals("10.0 tok/s, plan expected 13.9", by.getValue("speed").value)
        assertEquals("computing 70% · waiting for the disk 15% · managing the cache 2% · other 13%", by.getValue("time").value)
        assertEquals("81 of every 100 parts", by.getValue("cache").value)
        assertEquals("900 of 16,384 tokens", by.getValue("context").value)
        assertEquals("13.6 tok/s, 17 tokens in 1.3 s", by.getValue("prompt").value)
        // No figure but the time split is a percentage.
        assertEquals(emptyList<Any>(), f.filter { it.id != "time" && it.value.contains('%') })
        f.forEach { assertTrue(it.hint.isNotEmpty()) }
        // The words are the resources', not a copy kept here.
        assertEquals(en.get(Words.TIME_HINT), by.getValue("time").hint)
        assertEquals(en.get(Words.TIME), by.getValue("time").label)
    }

    /**
     * The same numbers in Russian: the words are translated and the numbers are written the way
     * Russian writes them — a comma between whole and fraction, a space between thousands.
     */
    @Test
    fun theSameNumbersInRussian() {
        val s = summary()
        assertEquals("tg 12,4 ток/с · pp 140 ток/с", TurnFigures.line(s, ru))
        assertEquals("tg 12,4 ток/с", TurnFigures.live(12.43, ru))

        val by = TurnFigures.of(web(), 16384, 13.9, ru).associateBy { it.id }
        assertEquals("10,0 ток/с, по плану ожидалось 13,9", by.getValue("speed").value)
        // 16,384 is written with the space Russian groups thousands by, not with a comma.
        assertEquals("900 из 16\u00A0384 токенов", by.getValue("context").value)
        assertEquals("81 из каждых 100 частей", by.getValue("cache").value)
        assertEquals("13,6 ток/с, 17 токенов за 1,3 с", by.getValue("prompt").value)
        // The time split is a list of four translated parts, still adding up to 100.
        val time = by.getValue("time").value
        assertEquals("счёт 70% · ожидание диска 15% · управление кэшем 2% · прочее 13%", time)
        // Translated: no word of the English sentence survives in the Russian one.
        assertNotEquals(en.get(Words.TIME_HINT), ru.get(Words.TIME_HINT))
        assertNotEquals(en.get(Words.SPEED), ru.get(Words.SPEED))
    }

    /** A model held whole in memory (the web's resident fixture): both speeds, all of its time computing. */
    @Test
    fun aResidentModelStillHasItsSpeeds() {
        val s = web().put("tok_s", 93.9).put("prefill_s", 0.17).put("prefill_tps", 111.6).put("n_prompt", 19).put("n_past", 25)
            .put("cache_hit_pct", -1).put("read_mib", 0).put("compute_s_tok", 1 / 93.9).put("flash_wait_s_tok", 0.0).put("mgmt_s_tok", 0.0)
        assertEquals("tg 93.9 tok/s · pp 112 tok/s", TurnFigures.line(s, en))
        val f = TurnFigures.of(s, 16384, null, en)
        assertEquals(listOf("speed", "time", "prompt", "context"), f.map { it.id })
        assertEquals("111.6 tok/s, 19 tokens in 0.2 s", f.first { it.id == "prompt" }.value)
        assertEquals("computing 100%", f.first { it.id == "time" }.value)
    }

    @Test
    fun figuresLeftOutWhenUnknown() {
        val f = TurnFigures.of(web().put("cache_hit_pct", -1), 0, null, en)
        assertEquals("10.0 tok/s", f[0].value)
        assertEquals(listOf("speed", "time", "prompt"), f.map { it.id })
        assertEquals("stopped", TurnFigures.of(web().put("cancelled", true), 0, null, en).last().id)
        val s = JSONObject("""{"tok_s":3.0,"cache_hit_pct":-1,"prefill_s":0,"n_past":10,"cancelled":true,"mtp_decodes":4,"mtp_drafted":8,"mtp_accepted":6}""")
        val g = TurnFigures.of(s, 0, 0.0, en)
        assertEquals(listOf("speed", "time", "drafts", "stopped"), g.map { it.id })
        assertEquals("3.0 tok/s", g[0].value)
        assertEquals("other 100%", g[1].value)
        assertEquals("6 of 8 guesses", g[2].value)
        assertEquals("", g[3].value)
    }

    private val ready = Facts(serverUp = true, infoKnown = true, engineState = "ready")

    @Test
    fun theWelcomeSaysWhatTheEngineDoes() {
        fun say(f: Facts) = ConversationStatus.of(f)
        assertEquals(ConversationStatus(Words.UNREACHABLE, Mood.SLEEP), say(Facts(serverUp = false, infoKnown = true, engineState = "ready")))
        assertEquals(Words.CONNECTING, say(Facts(serverUp = true, infoKnown = false, engineState = "")).text)
        assertEquals(Words.MEASURING, say(ready.copy(engineState = "planning")).text)
        assertEquals(Words.LOADING, say(ready.copy(engineState = "loading")).text)
        assertEquals(ConversationStatus(Words.LOAD_ERROR, Mood.ALERT), say(ready.copy(engineState = "error")))
        assertEquals(Words.NO_MODEL, say(ready.copy(engineState = "empty")).text)
        assertEquals(ConversationStatus(Words.PRIVATE, Mood.IDLE), say(ready))
    }

    @Test
    fun theLiveRateIsSmoothed() {
        assertEquals(10.0, TurnFigures.ema(null, 10.0), 1e-9)
        assertEquals(12.0, TurnFigures.ema(10.0, 20.0), 1e-9)
    }

    /** Both languages carry every word the code asks for: a missing one would fall back, silently. */
    @Test
    fun bothLanguagesHaveTheSameWords() {
        val enWords = strings("values").keys
        val ruWords = strings("values-ru").keys
        assertEquals(emptyList<String>(), (enWords - ruWords).sorted())
        assertEquals(emptyList<String>(), (ruWords - enWords).sorted())
    }
}