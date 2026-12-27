package com.example.media

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.data.model.LanguageOption
import com.example.data.model.VoiceUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

private const val TAG = "VoiceManager"

class VoiceManager(
    private val context: Context,
    private val onFinalTranscript: (String) -> Unit,
) {
    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var latestPartialText: String = ""

    init {
        initTextToSpeech()
    }

    private fun initTextToSpeech() {
        runCatching {
            textToSpeech = TextToSpeech(context.applicationContext) { status ->
                val ready = status == TextToSpeech.SUCCESS
                _state.update { it.copy(isTtsReady = ready) }
                if (ready) {
                    textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            _state.update { current ->
                                if (current.speakingMessageId == utteranceId) {
                                    current.copy(speakingMessageId = null)
                                } else {
                                    current
                                }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _state.update { it.copy(speakingMessageId = null) }
                        }
                    })
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed to initialize TTS", e)
        }
    }

    fun startListening(language: LanguageOption) {
        stopSpeaking()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _state.update {
                it.copy(
                    isListening = false,
                    voiceError = "এই ডিভাইসে ভয়েস রেকগনিশন সেবা পাওয়া যায়নি।",
                )
            }
            return
        }

        stopListeningInternal()
        latestPartialText = ""

        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _state.update {
                    it.copy(isListening = true, partialTranscript = "", rmsLevel = 0f, voiceError = null)
                }
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                _state.update { it.copy(rmsLevel = normalized) }
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                _state.update { it.copy(isListening = false, rmsLevel = 0f) }
            }

            override fun onError(error: Int) {
                val message = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "মাইক্রোফোন অডিও পড়তে সমস্যা হয়েছে।"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "মাইক্রোফোন ব্যবহারের অনুমতি প্রয়োজন।"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "ইন্টারনেট সংযোগ ছাড়া ভয়েস ইনপুট কাজ করছে না।"
                    SpeechRecognizer.ERROR_NO_MATCH -> "কোনো কথা স্পষ্টভাবে শোনা যায়নি। আবার চেষ্টা করুন।"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "কোনো কথা পাওয়া যায়নি।"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ভয়েস সেবাটি এখন ব্যস্ত, এক মুহূর্ত পর চেষ্টা করুন।"
                    else -> "ভয়েস ইনপুট চালু করা যায়নি।"
                }
                val fallbackText = latestPartialText.trim()
                if (fallbackText.isNotEmpty() && error == SpeechRecognizer.ERROR_NO_MATCH) {
                    onFinalTranscript(fallbackText)
                    _state.update { it.copy(isListening = false, rmsLevel = 0f, partialTranscript = "") }
                } else {
                    _state.update {
                        it.copy(
                            isListening = false,
                            rmsLevel = 0f,
                            partialTranscript = "",
                            voiceError = message,
                        )
                    }
                }
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val transcript = matches?.firstOrNull()?.trim().orEmpty().ifBlank { latestPartialText.trim() }
                _state.update {
                    it.copy(isListening = false, rmsLevel = 0f, partialTranscript = "", voiceError = null)
                }
                if (transcript.isNotBlank()) {
                    onFinalTranscript(transcript)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotBlank()) {
                    latestPartialText = partial
                    _state.update { it.copy(partialTranscript = partial) }
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.bcp47Tag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.bcp47Tag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching {
            recognizer.startListening(intent)
        }.onFailure { e ->
            Log.e(TAG, "SpeechRecognizer start failed", e)
            _state.update {
                it.copy(isListening = false, voiceError = "ভয়েস রেকর্ড শুরু করা যায়নি।")
            }
        }
    }

    fun stopListening() {
        val buffered = latestPartialText.trim()
        stopListeningInternal()
        if (buffered.isNotEmpty()) {
            onFinalTranscript(buffered)
            latestPartialText = ""
        }
        _state.update { it.copy(isListening = false, rmsLevel = 0f, partialTranscript = "") }
    }

    private fun stopListeningInternal() {
        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    fun toggleAutoSpeak() {
        _state.update { it.copy(autoSpeakEnabled = !it.autoSpeakEnabled) }
    }

    fun setAutoSpeak(enabled: Boolean) {
        _state.update { it.copy(autoSpeakEnabled = enabled) }
    }

    fun clearVoiceError() {
        _state.update { it.copy(voiceError = null) }
    }

    fun speakMessage(messageId: String, text: String, selectedLanguage: LanguageOption) {
        val tts = textToSpeech ?: run {
            _state.update { it.copy(voiceError = "ভয়েস প্লেব্যাক সেবা এখনো প্রস্তুত হয়নি।") }
            return
        }
        if (!_state.value.isTtsReady) {
            _state.update { it.copy(voiceError = "ভয়েস প্লেব্যাক প্রস্তুত হচ্ছে…") }
            return
        }
        if (_state.value.speakingMessageId == messageId) {
            stopSpeaking()
            return
        }

        val cleanText = stripMarkdownForSpeech(text)
        if (cleanText.isBlank()) return

        val targetLocale = detectLocaleForText(cleanText, selectedLanguage)
        val availability = tts.isLanguageAvailable(targetLocale)
        if (availability >= TextToSpeech.LANG_AVAILABLE) {
            tts.language = targetLocale
        } else {
            tts.language = Locale.getDefault()
        }

        tts.stop()
        _state.update { it.copy(speakingMessageId = messageId, voiceError = null) }
        val chunked = cleanText.take(3800)
        tts.speak(chunked, TextToSpeech.QUEUE_FLUSH, null, messageId)
    }

    fun stopSpeaking() {
        runCatching { textToSpeech?.stop() }
        _state.update { it.copy(speakingMessageId = null) }
    }

    private fun detectLocaleForText(text: String, selected: LanguageOption): Locale {
        if (selected.code != "auto") {
            return Locale.forLanguageTag(selected.bcp47Tag)
        }
        // Smart script detection for seamless multilingual speech playback
        val sample = text.take(400)
        return when {
            sample.any { it in '\u0980'..'\u09FF' } -> Locale.forLanguageTag("bn-BD")
            sample.any { it in '\u0900'..'\u097F' } -> Locale.forLanguageTag("hi-IN")
            sample.any { it in '\u0600'..'\u06FF' } -> Locale.forLanguageTag("ar-SA")
            sample.any { it in '\u3040'..'\u30FF' } -> Locale.forLanguageTag("ja-JP")
            sample.any { it in '\uAC00'..'\uD7AF' } -> Locale.forLanguageTag("ko-KR")
            sample.any { it in '\u4E00'..'\u9FFF' } -> Locale.forLanguageTag("zh-CN")
            sample.any { it in '\u0400'..'\u04FF' } -> Locale.forLanguageTag("ru-RU")
            else -> Locale.forLanguageTag("en-US")
        }
    }

    private fun stripMarkdownForSpeech(raw: String): String =
        raw
            .replace(Regex("```[\\s\\S]*?```"), " কোড ব্লক। ")
            .replace(Regex("[#*_`~>]"), "")
            .replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1")
            .replace(Regex("\\s+"), " ")
            .trim()

    fun release() {
        stopListeningInternal()
        runCatching {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        }
        textToSpeech = null
    }
}
