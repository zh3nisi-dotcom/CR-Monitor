package kz.crmonitor.core

/**
 * A small tolerant HTML parser, enough for chess-results.com pages.
 * Builds a light DOM of [El] nodes; text lives in [El.children] as String.
 */
class El(val tag: String, val attrs: Map<String, String>, val parent: El?) {
    val children = ArrayList<Any>()

    fun attr(name: String): String = attrs[name] ?: ""
    val classes: List<String> get() = attr("class").split(' ', '\t').filter { it.isNotEmpty() }
    fun hasClass(c: String) = classes.contains(c)

    val elements: List<El> get() = children.filterIsInstance<El>()

    fun findAll(pred: (El) -> Boolean): List<El> {
        val out = ArrayList<El>()
        collect(pred, out)
        return out
    }

    private fun collect(pred: (El) -> Boolean, out: MutableList<El>) {
        for (c in children) if (c is El) {
            if (pred(c)) out.add(c)
            c.collect(pred, out)
        }
    }

    fun findAll(tag: String): List<El> = findAll { it.tag == tag }
    fun first(pred: (El) -> Boolean): El? {
        for (c in children) if (c is El) {
            if (pred(c)) return c
            val f = c.first(pred)
            if (f != null) return f
        }
        return null
    }
    fun first(tag: String): El? = first { it.tag == tag }

    fun hasDescendant(tag: String): Boolean = first(tag) != null

    /** Visible text with whitespace collapsed. */
    fun text(): String {
        val sb = StringBuilder()
        appendText(sb)
        return Html.collapse(sb.toString())
    }

    private fun appendText(sb: StringBuilder) {
        for (c in children) {
            if (c is String) sb.append(c)
            else if (c is El) {
                if (c.tag == "br") { sb.append(' '); continue }
                val block = c.tag in Html.BLOCK
                if (block) sb.append(' ')
                c.appendText(sb)
                if (block) sb.append(' ')
            }
        }
    }

    /** Ancestors first-to-last up to the root. */
    fun ancestors(): Sequence<El> = generateSequence(parent) { it.parent }

    override fun toString() = "<$tag ${attrs}>"
}

object Html {
    val VOID = setOf("br", "img", "input", "meta", "link", "hr", "col", "area", "base", "wbr", "source", "param", "embed", "track")
    val RAW = setOf("script", "style", "textarea", "title")
    val BLOCK = setOf("td", "th", "tr", "div", "p", "li", "h1", "h2", "h3", "h4", "table", "ul", "option")

    fun collapse(s: String): String {
        val sb = StringBuilder(s.length)
        var space = false
        for (ch in s) {
            val ws = ch == ' ' || ch == '\n' || ch == '\r' || ch == '\t' || ch == '\u00A0'
            if (ws) { space = true } else {
                if (space && sb.isNotEmpty()) sb.append(' ')
                space = false
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private val ENT = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0",
        "frac12" to "½", "frac14" to "¼", "frac34" to "¾", "auml" to "ä", "ouml" to "ö", "uuml" to "ü",
        "Auml" to "Ä", "Ouml" to "Ö", "Uuml" to "Ü", "szlig" to "ß", "eacute" to "é", "egrave" to "è",
        "aacute" to "á", "iacute" to "í", "oacute" to "ó", "uacute" to "ú", "ntilde" to "ñ", "ccedil" to "ç",
        "laquo" to "«", "raquo" to "»", "ndash" to "–", "mdash" to "—", "hellip" to "…", "copy" to "©",
        "deg" to "°", "middot" to "·", "times" to "×", "plusmn" to "±", "Oslash" to "Ø", "oslash" to "ø"
    )

    fun decode(s: String): String {
        if (s.indexOf('&') < 0) return s
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            if (ch == '&') {
                val semi = s.indexOf(';', i + 1)
                if (semi > i + 1 && semi - i <= 10) {
                    val name = s.substring(i + 1, semi)
                    val rep: String? = when {
                        name.startsWith("#x") || name.startsWith("#X") -> name.substring(2).toIntOrNull(16)?.let { cp(it) }
                        name.startsWith("#") -> name.substring(1).toIntOrNull()?.let { cp(it) }
                        else -> ENT[name]
                    }
                    if (rep != null) { sb.append(rep); i = semi + 1; continue }
                }
            }
            sb.append(ch); i++
        }
        return sb.toString()
    }

    private fun cp(code: Int): String = try { String(Character.toChars(code)) } catch (e: Exception) { "" }

    fun parse(src: String): El {
        val root = El("#root", emptyMap(), null)
        var cur = root
        var i = 0
        val n = src.length
        val text = StringBuilder()

        fun flushText() {
            if (text.isNotEmpty()) { cur.children.add(decode(text.toString())); text.setLength(0) }
        }

        fun openIn(tag: String): Boolean {
            var e: El? = cur
            while (e != null && e !== root) { if (e.tag == tag) return true; e = e.parent }
            return false
        }

        fun closeTo(tag: String) {
            var e: El? = cur
            while (e != null && e !== root) {
                if (e.tag == tag) { cur = e.parent ?: root; return }
                e = e.parent
            }
        }

        /** Close an implicitly-ended element (td/tr/option/p/li) but never cross a table boundary. */
        fun implicitClose(tags: Set<String>, stopAt: Set<String>) {
            var e: El? = cur
            while (e != null && e !== root) {
                if (e.tag in stopAt) return
                if (e.tag in tags) { cur = e.parent ?: root; return }
                e = e.parent
            }
        }

        while (i < n) {
            val c = src[i]
            if (c != '<') { text.append(c); i++; continue }
            // comment / doctype
            if (src.startsWith("<!--", i)) {
                val end = src.indexOf("-->", i + 4)
                i = if (end < 0) n else end + 3
                continue
            }
            if (i + 1 < n && (src[i + 1] == '!' || src[i + 1] == '?')) {
                val end = src.indexOf('>', i)
                i = if (end < 0) n else end + 1
                continue
            }
            val closing = i + 1 < n && src[i + 1] == '/'
            var j = if (closing) i + 2 else i + 1
            val nameStart = j
            while (j < n && (src[j].isLetterOrDigit() || src[j] == '-' || src[j] == ':')) j++
            if (j == nameStart) { text.append(c); i++; continue }
            val tag = src.substring(nameStart, j).lowercase()
            // attributes
            val attrs = LinkedHashMap<String, String>()
            var selfClose = false
            while (j < n && src[j] != '>') {
                val ch = src[j]
                if (ch == '/' ) { selfClose = true; j++; continue }
                if (ch.isWhitespace()) { j++; continue }
                val aStart = j
                while (j < n && !src[j].isWhitespace() && src[j] != '=' && src[j] != '>' && !(src[j] == '/' && j + 1 < n && src[j + 1] == '>')) j++
                val aName = src.substring(aStart, j).lowercase()
                while (j < n && src[j].isWhitespace()) j++
                var value = ""
                if (j < n && src[j] == '=') {
                    j++
                    while (j < n && src[j].isWhitespace()) j++
                    if (j < n && (src[j] == '"' || src[j] == '\'')) {
                        val q = src[j]
                        val end = src.indexOf(q, j + 1)
                        val e = if (end < 0) n else end
                        value = src.substring(j + 1, e)
                        j = if (end < 0) n else end + 1
                    } else {
                        val vs = j
                        while (j < n && !src[j].isWhitespace() && src[j] != '>') j++
                        value = src.substring(vs, j)
                    }
                }
                if (aName.isNotEmpty()) attrs[aName] = decode(value)
                selfClose = false
            }
            i = if (j < n) j + 1 else n
            flushText()
            if (closing) {
                if (openIn(tag)) closeTo(tag)
                continue
            }
            // implicit closes
            when (tag) {
                "tr" -> { implicitClose(setOf("td", "th"), setOf("table")); implicitClose(setOf("tr"), setOf("table")) }
                "td", "th" -> implicitClose(setOf("td", "th"), setOf("tr", "table"))
                "option" -> implicitClose(setOf("option"), setOf("select"))
                "li" -> implicitClose(setOf("li"), setOf("ul", "ol"))
                "p" -> implicitClose(setOf("p"), setOf("div", "td", "table"))
            }
            val el = El(tag, attrs, cur)
            cur.children.add(el)
            if (tag in RAW) {
                val endTag = "</$tag"
                val end = src.indexOf(endTag, i, ignoreCase = true)
                val stop = if (end < 0) n else end
                if (tag == "textarea" || tag == "title") el.children.add(decode(src.substring(i, stop)))
                i = if (end < 0) n else (src.indexOf('>', end).let { if (it < 0) n else it + 1 })
                continue
            }
            if (tag in VOID || selfClose) continue
            cur = el
        }
        flushText()
        return root
    }
}
