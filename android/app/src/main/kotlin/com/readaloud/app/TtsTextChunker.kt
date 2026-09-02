package com.readaloud.app

data class TtsChunk(
    val text: String,
    val originStart: Int,
)

object TtsTextChunker {

    fun chunk(text: String, maxLength: Int): List<TtsChunk> {
        require(maxLength > 0) { "maxLength must be positive" }
        val chunks = mutableListOf<TtsChunk>()
        var i = 0
        while (i < text.length) {
            while (i < text.length && text[i].isWhitespace()) i++
            if (i >= text.length) break
            val remaining = text.length - i
            if (remaining <= maxLength) {
                addChunk(chunks, text, i, text.length)
                break
            }
            val take = findBreak(text.substring(i, i + maxLength))
            addChunk(chunks, text, i, i + take)
            i += take
        }
        return chunks
    }

    private fun addChunk(chunks: MutableList<TtsChunk>, text: String, start: Int, end: Int) {
        val slice = text.substring(start, end).trimEnd()
        if (slice.isNotEmpty()) {
            chunks.add(TtsChunk(slice, start))
        }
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
