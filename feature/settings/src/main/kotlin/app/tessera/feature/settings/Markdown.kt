package app.tessera.feature.settings

/**
 * Just enough Markdown for the privacy policy shipped in the APK: headings, paragraphs and
 * bullet lists, with inline marks (bold, code, links) reduced to their text.
 */
internal object Markdown {

    sealed interface Block {
        data class Heading(val level: Int, val text: String) : Block
        data class Paragraph(val text: String) : Block
        data class Bullet(val text: String) : Block
    }

    fun blocks(source: String): List<Block> {
        val out = mutableListOf<Block>()
        val paragraph = StringBuilder()
        var bullet: StringBuilder? = null
        fun flush() {
            if (paragraph.isNotBlank()) out += Block.Paragraph(inline(paragraph.toString().trim()))
            paragraph.clear()
            bullet?.let { out += Block.Bullet(inline(it.toString().trim())) }
            bullet = null
        }
        for (raw in source.lines()) {
            val line = raw.trimEnd()
            val trimmed = line.trimStart()
            when {
                trimmed.isEmpty() -> flush()
                trimmed.startsWith("#") -> {
                    flush()
                    val level = trimmed.takeWhile { it == '#' }.length
                    out += Block.Heading(level, inline(trimmed.drop(level).trim()))
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    flush()
                    bullet = StringBuilder(trimmed.drop(2))
                }
                bullet != null && line.startsWith("  ") -> bullet?.append(' ')?.append(trimmed)
                else -> {
                    bullet?.let {
                        out += Block.Bullet(inline(it.toString().trim()))
                        bullet = null
                    }
                    if (paragraph.isNotEmpty()) paragraph.append(' ')
                    paragraph.append(trimmed)
                }
            }
        }
        flush()
        return out
    }

    private val LINK = Regex("""\[([^\]]+)]\(([^)]+)\)""")

    /** Keeps the words of inline marks: `code`, **bold**, _emphasis_, [text](link). */
    fun inline(text: String): String = LINK.replace(text) { it.groupValues[1] }
        .replace("**", "")
        .replace("`", "")
        .replace(Regex("""(?<![\w])_([^_]+)_(?![\w])"""), "$1")
}
