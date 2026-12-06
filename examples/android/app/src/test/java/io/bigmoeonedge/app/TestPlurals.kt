package io.bigmoeonedge.app

import io.bigmoeonedge.app.chat.Text
import org.junit.Assert.assertTrue
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The plurals of a language, read from the very file the app ships, so a rule about "3 downloads"
 * can be tested off the device: `getQuantityString` is Android's, the words are ours.
 */

/** `res/` of the module, wherever Gradle ran us from. */
internal fun testResDir(): File {
    var dir: File? = File("").absoluteFile
    while (dir != null) {
        for (res in listOf("src/main/res", "res", "app/src/main/res", "app/res")) {
            if (File(dir, res + "/values/strings.xml").isFile) return File(dir, res)
        }
        dir = dir.parentFile
    }
    error("res/values/strings.xml not found from " + File("").absolutePath)
}

/** A resource's backslash escapes, as aapt reads them. */
internal fun testUnescape(raw: String): String {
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
            'x' -> { out.append(raw.substring(i + 2, i + 4).toInt(16).toChar()); i += 4 }
            else -> { out.append(n); i += 2 }
        }
    }
    return out.toString()
}

/** Every `<plurals>` of one language: name to quantity to pattern, as this app ships them. */
internal fun pluralsOf(localeDir: String): Map<String, Map<String, String>> {
    val file = File(testResDir(), "$localeDir/strings.xml")
    assertTrue("missing $file", file.isFile)
    val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
    val nodes = doc.getElementsByTagName("plurals")
    val out = linkedMapOf<String, Map<String, String>>()
    for (i in 0 until nodes.length) {
        val el = nodes.item(i)
        val name = el.attributes.getNamedItem("name").nodeValue
        val items = el.childNodes
        val forms = linkedMapOf<String, String>()
        for (j in 0 until items.length) {
            val item = items.item(j)
            if (item.nodeName != "item") continue
            forms[item.attributes.getNamedItem("quantity").nodeValue] = testUnescape(item.textContent)
        }
        out[name] = forms
    }
    return out
}

/** The quantity Android picks for [count] in [locale]: the plural rule of that language. */
internal fun quantity(locale: Locale, count: Int): String {
    val n = Math.abs(count)
    return when (locale.language) {
        "ru", "uk", "be" -> when {
            n % 10 == 1 && n % 100 != 11 -> "one"
            n % 10 in 2..4 && n % 100 !in 12..14 -> "few"
            else -> "many"
        }
        else -> if (n == 1) "one" else "other"
    }
}

/** The resource id of every `R.plurals` name. */
internal fun pluralIdsByName(): Map<Int, String> {
    val nested = Class.forName("io.bigmoeonedge.app.R\$plurals")
    return nested.declaredFields.filter { it.type == Int::class.javaPrimitiveType }.associate {
        it.getInt(null) to it.name
    }
}

/** Every `<string>` of one language: name to pattern, as this app ships them. */
internal fun stringsOf(localeDir: String): Map<String, String> {
    val file = File(testResDir(), "$localeDir/strings.xml")
    assertTrue("missing $file", file.isFile)
    val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
    val nodes = doc.getElementsByTagName("string")
    return (0 until nodes.length).associate { i ->
        val el = nodes.item(i)
        el.attributes.getNamedItem("name").nodeValue to testUnescape(el.textContent)
    }
}

/** The resource id of every `R.string` name. */
internal fun stringIdsByName(): Map<Int, String> {
    val nested = Class.forName("io.bigmoeonedge.app.R\$string")
    return nested.declaredFields.filter { it.type == Int::class.javaPrimitiveType }.associate {
        it.getInt(null) to it.name
    }
}

/**
 * One language of the app: what `Context.getString` and `getQuantityString` would say, over the
 * very resource files the app ships. A test hands this to a rule that takes [Text].
 */
internal fun testText(locale: Locale = Locale.ENGLISH): Text {
    val dir = if (locale.language == "ru") "values-ru" else "values"
    val words = stringsOf(dir)
    val names = stringIdsByName()
    val pluralNames = pluralIdsByName()
    val forms = pluralsOf(dir)
    val wanted = locale
    return object : Text {
        override val locale: Locale = wanted
        override fun get(id: Int, vararg args: Any): String {
            val name = names[id] ?: error("no R.string for id $id")
            val pattern = words[name] ?: error("no <string name='" + name + "'>")
            return if (args.isEmpty()) pattern else String.format(locale, pattern, *args)
        }
        override fun quan(id: Int, count: Int, vararg args: Any): String {
            val name = pluralNames[id] ?: error("no R.plurals for id $id")
            val all = forms[name] ?: error("no <plurals name='" + name + "'>")
            val pattern = all[quantity(locale, count)] ?: all["other"]
                ?: error("no plural form of $name for $count")
            return String.format(locale, pattern, *args)
        }
    }
}
