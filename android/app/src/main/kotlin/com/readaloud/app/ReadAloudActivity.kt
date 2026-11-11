package com.readaloud.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import com.google.android.material.color.MaterialColors
import com.readaloud.app.databinding.ActivityReadAloudBinding
import java.util.Locale

class ReadAloudActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var binding: ActivityReadAloudBinding
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var pendingText: String? = null
    private var isSpeaking = false
    private var isPaused = false
    private var lastUtteranceId: String? = null
    private var speakGeneration = 0
    private var queuedChunks: List<TtsChunk> = emptyList()
    private var chunkIndex = 0
    private var chunkOffset = 0
    private var wordStart = 0
    private var wordEnd = 0
    private var sourceText: String = ""
    private var nextChunkRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReadAloudBinding.inflate(layoutInflater)
        setContentView(binding.root)

        textToSpeech = TextToSpeech(this, this)

        binding.playButton.setOnClickListener { onPlayClicked() }
        binding.copyCrashButton.setOnClickListener { copyCrashReport() }
        binding.shareCrashButton.setOnClickListener { shareCrashReport() }
        binding.dismissCrashButton.setOnClickListener { dismissCrashReport() }

        applyNavigationBarInset()

        showPendingCrashReport()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        clearPlayback()
        handleIntent(intent)
    }

    private fun applyNavigationBarInset() {
        val baseBottomMargin = (binding.buttonRow.layoutParams as? android.view.ViewGroup.MarginLayoutParams)
            ?.bottomMargin ?: 0
        ViewCompat.setOnApplyWindowInsetsListener(binding.buttonRow) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updateLayoutParams<android.view.ViewGroup.MarginLayoutParams> {
                bottomMargin = baseBottomMargin + bars.bottom
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.buttonRow)
    }

    private fun handleIntent(intent: Intent?) {
        val sharedText = extractSharedText(intent)
        if (sharedText.isNullOrBlank()) {
            binding.statusText.text = getString(R.string.no_text_shared)
            sourceText = ""
            binding.sharedText.text = ""
            updatePlaybackControls()
            return
        }

        val readableText = shortenUrls(sharedText)
        sourceText = readableText
        binding.sharedText.text = readableText
        binding.statusText.text = getString(R.string.ready_to_read)
        pendingText = readableText
        updatePlaybackControls()
        speakCurrentText()
    }


    /**
     * Replace URLs in shared text with their registrable website name for reading aloud.
     * Keep ordinary prose unchanged and remove subdomains, paths, and query strings.
     */
    private fun shortenUrls(text: String): String {
        val urlPattern = Regex("""(?i)\\b(?:https?://|www\\.)[^\\s<>"']+""")
        return urlPattern.replace(text) { match ->
            val raw = match.value
            val trimmed = raw.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}')
            val punctuation = raw.substring(trimmed.length)
            val host = try {
                java.net.URI(if (trimmed.startsWith("www.", ignoreCase = true)) "https://$trimmed" else trimmed)
                    .host?.lowercase(Locale.ROOT)
            } catch (_: Exception) {
                null
            }
            if (host.isNullOrBlank()) {
                raw
            } else {
                val labels = host.removeSuffix(".").split('.')
                val domain = if (labels.size <= 2) {
                    host
                } else {
                    // Common two-part country-code suffixes (e.g., example.co.uk).
                    val suffix = labels.takeLast(2).joinToString(".")
                    val domainLabels = if (suffix in setOf(
                        "co.uk", "org.uk", "gov.uk", "ac.uk", "com.au", "net.au",
                        "org.au", "co.nz", "co.jp", "co.in", "com.br", "com.mx"
                    )) 3 else 2
                    labels.takeLast(domainLabels).joinToString(".")
                }
                domain + punctuation
            }
        }
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent == null) return null

        return when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_PROCESS_TEXT -> {
                intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
                    ?: intent.getStringExtra(Intent.EXTRA_TEXT)
            }
            else -> null
        }
    }

    override fun onInit(status: Int) {
        runOnUiThread {
            if (isDestroyed || isFinishing) return@runOnUiThread
            configureTts(status)
        }
    }

    private fun configureTts(status: Int) {
        CrashReporter.breadcrumb(this, "tts.onInit status=$status")
        if (status != TextToSpeech.SUCCESS) {
            binding.statusText.text = getString(R.string.tts_init_failed)
            binding.playButton.isEnabled = false
            return
        }

        val result = textToSpeech?.setLanguage(Locale.getDefault())
        CrashReporter.breadcrumb(this, "tts.setLanguage result=$result")
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            binding.statusText.text = getString(R.string.tts_language_unsupported)
            binding.playButton.isEnabled = false
            return
        }

        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                onUi {
                    CrashReporter.breadcrumb(this@ReadAloudActivity, "tts.onStart id=$utteranceId")
                    if (isPaused || utteranceId != lastUtteranceId) return@onUi
                    isSpeaking = true
                    binding.statusText.text = getString(R.string.reading_aloud)
                    updatePlaybackControls()
                    updatePlayheadHighlight()
                }
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                onUi {
                    if (isPaused || utteranceId != lastUtteranceId) return@onUi
                    val chunk = queuedChunks.getOrNull(chunkIndex) ?: return@onUi
                    wordStart = (chunkOffset + start).coerceIn(0, chunk.text.length)
                    wordEnd = (chunkOffset + end).coerceIn(wordStart, chunk.text.length)
                    updatePlayheadHighlight()
                }
            }

            override fun onDone(utteranceId: String?) {
                onUi {
                    CrashReporter.breadcrumb(this@ReadAloudActivity, "tts.onDone id=$utteranceId last=$lastUtteranceId")
                    if (isPaused || utteranceId != lastUtteranceId) return@onUi
                    advanceChunk()
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                onUi {
                    CrashReporter.breadcrumb(this@ReadAloudActivity, "tts.onError id=$utteranceId")
                    if (isPaused || lastUtteranceId == null) return@onUi
                    finishPlayback(getString(R.string.tts_error))
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                onError(utteranceId)
            }
        })

        ttsReady = true
        val text = pendingText
        pendingText = null
        if (text != null) {
            binding.root.postDelayed({ speakText(text) }, INIT_SPEAK_DELAY_MS)
        }
    }

    private fun onUi(block: () -> Unit) {
        runOnUiThread {
            if (isDestroyed || isFinishing) return@runOnUiThread
            block()
        }
    }

    private fun onPlayClicked() {
        when {
            isSpeaking -> pausePlayback()
            canResume() -> resumePlayback()
            else -> speakCurrentText()
        }
    }

    private fun canResume(): Boolean = isPaused && hasActivePlayback()

    private fun resumePlayback() {
        if (!ttsReady || !canResume()) return
        isPaused = false
        isSpeaking = true
        CrashReporter.breadcrumb(
            this,
            "speak.resume gen=$speakGeneration index=$chunkIndex offset=$chunkOffset/${queuedChunks.getOrNull(chunkIndex)?.text?.length}"
        )
        updatePlaybackControls()
        speakCurrentChunk()
    }

    private fun speakCurrentText() {
        val text = sourceText.ifBlank { binding.sharedText.text?.toString().orEmpty() }
        if (text.isBlank()) return
        sourceText = text
        speakText(text)
    }

    private fun speakText(text: String) {
        if (!ttsReady) {
            pendingText = text
            return
        }

        val maxLength = minOf(
            SAFE_CHUNK_CHARS,
            TextToSpeech.getMaxSpeechInputLength() / 2
        ).coerceAtLeast(1)
        val chunks = TtsTextChunker.chunk(text, maxLength)
        if (chunks.isEmpty()) return

        isPaused = false
        isSpeaking = true
        speakGeneration += 1
        queuedChunks = chunks
        chunkIndex = 0
        chunkOffset = 0
        wordStart = 0
        wordEnd = 0
        CrashReporter.breadcrumb(
            this,
            "speak.start gen=$speakGeneration chunks=${chunks.size} chars=${text.length} max=$maxLength"
        )
        updatePlaybackControls()
        speakCurrentChunk()
    }

    private fun scheduleNextChunk() {
        cancelNextChunk()
        val generation = speakGeneration
        val index = chunkIndex
        val runnable = Runnable {
            if (isDestroyed || isFinishing) return@Runnable
            if (isPaused) return@Runnable
            if (generation != speakGeneration || index != chunkIndex) return@Runnable
            if (textToSpeech == null) return@Runnable
            speakCurrentChunk()
        }
        nextChunkRunnable = runnable
        CrashReporter.breadcrumb(this, "speak.scheduleNext index=$index/${queuedChunks.size} delay=${NEXT_CHUNK_DELAY_MS}")
        binding.root.postDelayed(runnable, NEXT_CHUNK_DELAY_MS)
    }

    private fun cancelNextChunk() {
        nextChunkRunnable?.let { runnable ->
            if (::binding.isInitialized) {
                binding.root.removeCallbacks(runnable)
            }
        }
        nextChunkRunnable = null
    }

    private fun speakCurrentChunk() {
        val tts = textToSpeech ?: return
        while (true) {
            val chunk = queuedChunks.getOrNull(chunkIndex)
            if (chunk == null) {
                finishPlayback(getString(R.string.finished_reading))
                return
            }
            if (chunkOffset >= chunk.text.length) {
                chunkOffset = 0
                wordStart = 0
                wordEnd = 0
                chunkIndex += 1
                continue
            }
            val spoken = chunk.text.substring(chunkOffset)
            if (wordStart < chunkOffset) {
                wordStart = chunkOffset
                wordEnd = chunkOffset
            }
            lastUtteranceId = utteranceId(chunkIndex, chunkOffset)
            CrashReporter.breadcrumb(
                this,
                "speak.chunk=$chunkIndex/${queuedChunks.size} offset=$chunkOffset len=${spoken.length} id=$lastUtteranceId"
            )
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, lastUtteranceId)
            }
            val code = tts.speak(spoken, TextToSpeech.QUEUE_FLUSH, params, lastUtteranceId)
            CrashReporter.breadcrumb(this, "speak.return code=$code")
            if (code != TextToSpeech.SUCCESS) {
                finishPlayback(getString(R.string.tts_error))
            }
            return
        }
    }

    private fun utteranceId(index: Int, offset: Int): String =
        "${UTTERANCE_ID}_${speakGeneration}_${index}_$offset"

    private fun advanceChunk() {
        chunkIndex += 1
        chunkOffset = 0
        wordStart = 0
        wordEnd = 0
        if (chunkIndex < queuedChunks.size) {
            scheduleNextChunk()
        } else {
            finishPlayback(getString(R.string.finished_reading))
        }
    }

    private fun finishPlayback(status: String) {
        cancelNextChunk()
        lastUtteranceId = null
        queuedChunks = emptyList()
        chunkIndex = 0
        chunkOffset = 0
        wordStart = 0
        wordEnd = 0
        isSpeaking = false
        isPaused = false
        CrashReporter.breadcrumb(this, "speak.finish status=$status")
        CrashReporter.clearBreadcrumbs(this)
        if (isDestroyed || isFinishing) return
        binding.statusText.text = status
        clearPlayheadHighlight()
        updatePlaybackControls()
    }

    private fun pausePlayback() {
        cancelNextChunk()
        commitPlayhead()
        lastUtteranceId = null
        isSpeaking = false
        isPaused = hasActivePlayback()
        textToSpeech?.stop()
        CrashReporter.breadcrumb(
            this,
            "speak.pause index=$chunkIndex offset=$chunkOffset/${queuedChunks.getOrNull(chunkIndex)?.text?.length} paused=$isPaused"
        )
        if (isDestroyed || isFinishing) return
        binding.statusText.text = if (isPaused) {
            getString(R.string.paused)
        } else {
            getString(R.string.stopped)
        }
        updatePlayheadHighlight()
        updatePlaybackControls()
    }

    private fun commitPlayhead() {
        val chunk = queuedChunks.getOrNull(chunkIndex) ?: return
        chunkOffset = wordStart.coerceIn(0, chunk.text.length)
        wordStart = chunkOffset
        wordEnd = wordEnd.coerceIn(chunkOffset, chunk.text.length)
    }

    private fun clearPlayback() {
        cancelNextChunk()
        textToSpeech?.stop()
        lastUtteranceId = null
        queuedChunks = emptyList()
        chunkIndex = 0
        chunkOffset = 0
        wordStart = 0
        wordEnd = 0
        isSpeaking = false
        isPaused = false
        clearPlayheadHighlight()
    }

    private fun hasActivePlayback(): Boolean {
        if (queuedChunks.isEmpty()) return false
        for (i in chunkIndex until queuedChunks.size) {
            val start = if (i == chunkIndex) chunkOffset else 0
            if (start < queuedChunks[i].text.length) return true
        }
        return false
    }

    private fun updatePlayheadHighlight() {
        if (sourceText.isEmpty() || queuedChunks.isEmpty()) {
            clearPlayheadHighlight()
            return
        }
        val chunk = queuedChunks.getOrNull(chunkIndex) ?: return
        val start = (chunk.originStart + wordStart).coerceIn(0, sourceText.length)
        val end = (chunk.originStart + wordEnd).coerceIn(start, sourceText.length)
        val spannable = SpannableString(sourceText)
        if (start > 0) {
            spannable.setSpan(
                PlayheadSpokenSpan(spokenTextColor()),
                0,
                start,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        val wordTo = if (end > start) end else (start + 1).coerceAtMost(sourceText.length)
        if (wordTo > start) {
            spannable.setSpan(
                PlayheadWordSpan(playheadColor()),
                start,
                wordTo,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        val scrollY = binding.textScroll.scrollY
        binding.sharedText.text = spannable
        binding.textScroll.scrollTo(0, scrollY)
        binding.sharedText.post {
            if (isDestroyed || isFinishing) return@post
            scrollPlayheadIntoView(start)
        }
    }

    private fun clearPlayheadHighlight() {
        if (!::binding.isInitialized) return
        if (sourceText.isEmpty()) return
        binding.sharedText.text = sourceText
    }

    private fun spokenTextColor(): Int =
        MaterialColors.getColor(binding.sharedText, com.google.android.material.R.attr.colorOnSurfaceVariant)

    private fun playheadColor(): Int =
        MaterialColors.getColor(binding.sharedText, com.google.android.material.R.attr.colorPrimaryContainer)

    private fun scrollPlayheadIntoView(offset: Int) {
        if (isDestroyed || isFinishing || sourceText.isEmpty()) return
        val textView = binding.sharedText
        val layout = textView.layout ?: return
        val clamped = offset.coerceIn(0, sourceText.length)
        val line = layout.getLineForOffset(clamped)
        val y = textView.paddingTop + layout.getLineTop(line)
        val scroll = binding.textScroll
        val top = scroll.scrollY
        val bottom = top + scroll.height
        val lineBottom = textView.paddingTop + layout.getLineBottom(line)
        if (y < top || lineBottom > bottom) {
            scroll.smoothScrollTo(0, (y - scroll.height / 3).coerceAtLeast(0))
        }
    }

    private fun updatePlaybackControls() {
        val hasText = sourceText.isNotBlank()
        when {
            isSpeaking -> {
                binding.playButton.isEnabled = true
                binding.playButton.setIconResource(R.drawable.ic_pause)
                binding.playButton.contentDescription = getString(R.string.pause)
            }
            isPaused && hasActivePlayback() -> {
                binding.playButton.isEnabled = true
                binding.playButton.setIconResource(R.drawable.ic_play)
                binding.playButton.contentDescription = getString(R.string.resume)
            }
            else -> {
                binding.playButton.isEnabled = hasText
                binding.playButton.setIconResource(R.drawable.ic_play)
                binding.playButton.contentDescription = getString(R.string.play)
            }
        }
    }

    private fun showPendingCrashReport() {
        val report = (application as? ReadAloudApp)?.pendingCrashReport ?: return
        binding.crashPanel.visibility = View.VISIBLE
        binding.crashText.text = report
        binding.statusText.text = getString(R.string.crash_title)
    }

    private fun crashReportText(): String = binding.crashText.text?.toString().orEmpty()

    private fun copyCrashReport() {
        val report = crashReportText()
        if (report.isBlank()) return
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("Read Aloud crash", report))
        Toast.makeText(this, R.string.crash_copied, Toast.LENGTH_SHORT).show()
    }

    private fun shareCrashReport() {
        val report = crashReportText()
        if (report.isBlank()) return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Read Aloud crash")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share_crash)))
    }

    private fun dismissCrashReport() {
        binding.crashPanel.visibility = View.GONE
        binding.crashText.text = ""
        (application as? ReadAloudApp)?.clearPendingCrashReport()
    }

    override fun onDestroy() {
        cancelNextChunk()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        super.onDestroy()
    }

    companion object {
        private const val UTTERANCE_ID = "read_aloud_utterance"
        private const val SAFE_CHUNK_CHARS = 512
        private const val INIT_SPEAK_DELAY_MS = 200L
        private const val NEXT_CHUNK_DELAY_MS = 150L
    }
}

private class PlayheadSpokenSpan(color: Int) : ForegroundColorSpan(color)

private class PlayheadWordSpan(color: Int) : BackgroundColorSpan(color)
