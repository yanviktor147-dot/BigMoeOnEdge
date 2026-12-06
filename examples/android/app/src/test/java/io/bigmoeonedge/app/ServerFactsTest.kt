package io.bigmoeonedge.app

import io.bigmoeonedge.app.chat.Text
import io.bigmoeonedge.app.data.ConfigGlossary
import io.bigmoeonedge.app.data.Csv
import io.bigmoeonedge.app.data.Telemetry
import io.bigmoeonedge.app.data.applyDone
import io.bigmoeonedge.app.data.applyToken
import io.bigmoeonedge.app.data.breakdown
import io.bigmoeonedge.app.data.runTitle
import io.bigmoeonedge.app.data.summaryFields
import io.bigmoeonedge.app.engine.ModelInfo
import io.bigmoeonedge.app.engine.ModelsList
import io.bigmoeonedge.app.engine.ParamSpec
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * What the app reads from the server instead of deciding for itself: the flash term and the
 * threads behind the live card, every file of a model, the labels of a run's settings, and a
 * summary's fields by name.
 */
class ServerFactsTest {
    @Test
    fun theModelOverAnAnswerIsItsFileNameWithoutExtensionOrShard() {
        fun label(name: String) = ModelInfo.of(JSONObject().put("name", name))!!.label
        assertEquals("Qwen3-30B-A3B-Q4_K_M", label("Qwen3-30B-A3B-Q4_K_M.gguf"))
        assertEquals("DeepSeek-V4.1-Q2_K", label("DeepSeek-V4.1-Q2_K-00001-of-00004.gguf"))
        assertEquals(".gguf", label(".gguf"))
    }

    @Test
    fun theFlashBarIsTheTermTheServerChoseAndComputeDividesByItsThreads() {
        val t = Telemetry().applyToken(
            JSONObject("""{"step":3,"steps":10,"wall_ms":100,"io_ms":400,"stall_ms":20,"flash_wait_ms":20,"mgmt_ms":5,"cpu_ms":240}"""),
        )
        t.computeThreads = 4
        t.busyThreads = 8
        val b = breakdown(t)
        // io_ms is summed lane time under overlap (400 > the 100 ms wall): never what the bar shows.
        assertEquals(20.0, b.flashWaitMs, 1e-9)
        assertEquals(60.0, b.computeMs, 1e-9)
        assertEquals(15.0, b.unattributedMs, 1e-9)
        assertEquals(30.0, b.cpuBusyPct, 1e-9)

        t.applyDone(JSONObject("""{"tokens":10,"tok_s":5,"flash_wait_s_tok":0.05,"mgmt_s_tok":0,"cpu_s_tok":0.4}"""))
        val avg = breakdown(t)
        assertTrue(avg.isAverage)
        assertEquals(50.0, avg.flashWaitMs, 1e-9)
        assertEquals(100.0, avg.computeMs, 1e-9)
    }

    @Test
    fun theCachesAccountPerToken() {
        val t = Telemetry().applyDone(JSONObject("""{"tokens":40,"tok_s":2.3,"cache_rereads":488,"flash_wait_s_tok":0.234}"""))
        assertEquals(12.2, t.cacheRereadsPerTok, 1e-9)
        assertEquals(234.0, t.avgFlashWaitMs, 1e-9)
        assertEquals(-1.0, Telemetry().applyDone(JSONObject("""{"tokens":40}""")).cacheRereadsPerTok, 1e-9)
    }

    @Test
    fun unknownThreadsLeaveTheComputeBarEmptyRatherThanGuessed() {
        val b = breakdown(Telemetry().applyToken(JSONObject("""{"step":1,"wall_ms":100,"flash_wait_ms":10,"cpu_ms":400}""")))
        assertEquals(0.0, b.computeMs, 1e-9)
        assertEquals(-1.0, b.cpuBusyPct, 1e-9)
    }

    @Test
    fun theLoadedModelCarriesItsThreads() {
        val m = ModelInfo.of(JSONObject("""{"name":"m","path":"/p","streaming":true,"compute_threads":6,"busy_threads":10}"""))!!
        assertEquals(6, m.computeThreads)
        assertEquals(10, m.busyThreads)
    }

    @Test
    fun aModelIsEveryFileTheServerListed() {
        val list = ModelsList.of(
            JSONObject(
                """{"models_dir":"/a","scan_dirs":["/b"],"catalog":[],"local":[
                  {"name":"m-00001-of-00002.gguf","path":"/b/m-00001-of-00002.gguf","dir":"/b","bytes":3,"shards":2,
                   "files":["/b/m-00001-of-00002.gguf","/b/m-00002-of-00002.gguf"],"arch":"qwen3moe","streamable":true,"complete":true},
                  {"name":"d.gguf","path":"/a/d.gguf","dir":"/a","bytes":1,"shards":1,"files":["/a/d.gguf"],"arch":"llama","streamable":false,"complete":true}]}""",
            ),
        )
        assertEquals(listOf("/b"), list.scanDirs)
        assertEquals(listOf("/b/m-00001-of-00002.gguf", "/b/m-00002-of-00002.gguf"), list.local[0].files)
        assertEquals("/b", list.local[0].dir)
        assertEquals(setOf("m-00001-of-00002.gguf", "m-00002-of-00002.gguf", "d.gguf"), list.fileNames)
    }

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

    /** The resource id of every `R.string` name, so a key can be found in the file. */
    private fun idsByName(): Map<Int, String> {
        val nested = Class.forName("io.bigmoeonedge.app.R\$string")
        return nested.declaredFields.filter { it.type == Int::class.javaPrimitiveType }.associate {
            it.getInt(null) to it.name
        }
    }

    /** One language of the app: what `Context.getString` returns. */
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

    private val table = ParamSpec.parse(
        JSONArray(
            """[
              {"key":"cache-mb","label":"Expert cache","type":"int","group":"c","group_label":"C","level":"basic","scope":"session","help":"how big","flag":"--cache-mb","unit":"MiB","default":"auto"},
              {"key":"overlap","label":"Overlap","type":"bool","group":"c","group_label":"C","level":"advanced","scope":"session","help":"","flag":"--overlap","default":true},
              {"key":"drop-cold-frac","label":"Drop cold experts","type":"float","group":"x","group_label":"X","level":"experimental","scope":"session","help":"","flag":"--drop","lossy":true,"default":0},
              {"key":"spec","label":"Speculation","type":"choice","group":"x","group_label":"X","level":"experimental","scope":"session","help":"","flag":"--spec","lossy":true,"default":"off"}
            ]""",
        ),
    )

    @Test
    fun aRunsSettingsAreLabelledAndOrderedByTheParameterTable() {
        val g = ConfigGlossary(table)
        val info = linkedMapOf(
            "engine" to "0.30.0", "model" to "q.gguf", "streaming" to "1",
            "spec" to "off", "overlap" to "1", "cache_mb" to "2048", "drop_cold_frac" to "0.25", "newer_knob" to "7",
        )
        val rows = g.rows(info, en)
        assertEquals(listOf("engine", "model", "streaming", "cache_mb", "overlap", "drop_cold_frac", "spec", "newer_knob"), rows.map { it.first })
        assertEquals(Triple("overlap", "Overlap", "on"), rows[4])
        assertEquals(Triple("cache_mb", "Expert cache", "2048 MiB"), rows[3])
        // A key the table does not know is still shown, under its own name.
        assertEquals(Triple("newer_knob", "newer_knob", "7"), rows.last())
        // The identity names what changes the reply and is off its default, and nothing else.
        val run = Csv(emptyList(), emptyList(), emptyList(), info)
        assertEquals("q.gguf · streamed · Drop cold experts 0.25", run.label(g, en))
        // A file recorded before the app wrote its own preamble names the same fact moe_stream.
        val older = linkedMapOf("model" to "q.gguf", "moe_stream" to "0")
        assertEquals("q.gguf · mmap baseline", Csv(emptyList(), emptyList(), emptyList(), older).label(g, en))
        // In Russian the app's words are translated and the server's labels are not.
        assertEquals(Triple("overlap", "Overlap", "вкл"), g.rows(info, ru)[4])
        assertEquals("q.gguf · стриминг · Drop cold experts 0.25", run.label(g, ru))
        assertEquals("q.gguf · mmap-база", Csv(emptyList(), emptyList(), emptyList(), older).label(g, ru))
    }

    @Test
    fun aSummaryIsReadByFieldName() {
        val f = summaryFields("# summary turn=2 tokens=40 tok/s=3.250 cache_hit_pct=81.0 cancelled=1")
        assertEquals("3.250", f["tok/s"])
        assertEquals("2", f["turn"])
        assertEquals("1", f["cancelled"])

        val csv = Files.createTempFile("bmoe", ".csv").toFile()
        try {
            csv.writeText(
                "# bmoe_metrics v=app engine=1 model=Qwen3.gguf\nstep,wall_ms,turn\n1,10,1\n" +
                    "# summary turn=1 tokens=1 tok/s=1.45\n# summary turn=2 tok/s=0.75 tokens=1\n",
            )
            assertEquals("Q · 1.45→0.75 t/s", runTitle(csv, en))
            assertEquals("Q · 1.45→0.75 ток/с", runTitle(csv, ru))
        } finally {
            csv.delete()
        }
    }
}
