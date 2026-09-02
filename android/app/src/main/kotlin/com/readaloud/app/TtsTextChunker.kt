package com.readaloud.app

object TtsTextChunker {

    fun chunk(text: String, maxLength: Int): List<String> {
        require(maxLength > 0) { "maxLength must be positive" }
        val src = text.trim()
        if (src.isEmpty()) return emptyList()
        if (src.length <= maxLength) return listOf(src)

        val chunks = mutableListOf<String>()
        var remaining = src
        while (remaining.isNotEmpty()) {
            if (remaining.length <= maxLength) {
                chunks.add(remaining)
                break
            }
            val take = findBreak(remaining.substring(0, maxLength))
            chunks.add(remaining.substring(0, take).trim())
            remaining = remaining.substring(take).trimStart()
        }
        return chunks.filter { it.isNotEmpty() }
    }

    private fun findBreak(window: String): Int {
        val minKeep = (window.length / 4).coerceAtLeast(1)
        lastParagraphBreak(window)?.takeIf { it >= minKeep }?.let { return it }
        lastSentenceBreak(window)?.takeIf { it >= minKeep }?.let { return it }
        lastWhitespaceBreak(window)?.takeIf { it >= minKeep }?.let { return it }
        return window.length
    }

    private fun lastParagraphBreak(window: String): Int? {
        val i = window.lastIndexOf("\n\n")
        return if (i >= 0) i + 2 else null
    }

    private fun lastSentenceBreak(window: String): Int? {
        var best = -1
        for (i in window.indices) {
            if (!isSentenceEnd(window[i])) continue
            val next = i + 1
            if (next >= window.length || window[next].isWhitespace()) {
                best = next
            }
        }
        return if (best >= 0) best else null
    }

    private fun lastWhitespaceBreak(window: String): Int? {
        val i = window.indexOfLast { it.isWhitespace() }
        return if (i >= 0) i + 1 else null
    }

    private fun isSentenceEnd(c: Char): Boolean =
        c == '.' || c == '!' || c == '?' || c == '。' || c == '！' || c == '？'
}
