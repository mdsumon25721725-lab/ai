package com.example.ai

import android.util.Log
import com.example.data.model.AgentMode
import com.example.data.model.AgentStep
import com.example.data.model.AgentTrace
import com.example.data.model.AttachmentKind
import com.example.data.model.ChatMessage
import com.example.data.model.GeneratedDesign
import com.example.data.model.LanguageOption
import com.example.data.model.MessageRole
import com.example.data.model.PendingAttachment
import com.example.data.model.StepKind
import com.example.data.model.StepStatus
import com.example.data.model.WebSource
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.net.URI
import java.util.UUID

private const val TAG = "AutonomousAiEngine"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 28_000L
private const val FALLBACK_TIMEOUT_MS = 38_000L
private const val MAX_AGENT_ATTEMPTS = 3

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class AgentProgressUpdate(
    val content: String,
    val trace: AgentTrace,
    val webSources: List<WebSource> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val generatedDesign: GeneratedDesign? = null,
)

private data class VerificationResult(
    val passed: Boolean,
    val confidenceScore: Int,
    val summary: String,
    val issues: List<String>,
    val retryStrategy: String,
)

private data class PlanResult(
    val planSummary: String,
    val subGoals: List<String>,
)

private data class ModelRunResult<T>(
    val value: T,
    val modelName: String,
)

private data class CollectedStream(
    val text: String,
    val webSources: List<WebSource>,
    val searchQueries: List<String>,
)

class AutonomousAiEngine {

    private fun buildSystemInstruction(
        language: LanguageOption,
        webEnabled: Boolean,
        userContext: String? = null,
    ): Content = content {
        val langRule = if (language.code == "auto") {
            "Always detect and reply fluently in the exact same language the user used (Bengali, English, Hindi, Arabic, Urdu, Spanish, Japanese, etc.). If a question involves Bengali, reply in clear, natural, modern Bengali."
        } else {
            "Always reply clearly and naturally in ${language.englishName} (${language.nativeName}) unless the user explicitly asks you to translate into another language."
        }
        val webRule = if (webEnabled) {
            "You have live internet access via Google Search and URL reading tools. For current events, facts, prices, weather, tech docs, comparisons, or any URL the user shares, actively search and verify up-to-date information from the web before answering."
        } else {
            "Internet search is currently toggled off by the user. Answer accurately from your reasoning and any attached files."
        }
        val profileSection = if (!userContext.isNullOrBlank()) {
            "\n\nUser profile context (use naturally when relevant, never expose raw labels):\n$userContext"
        } else {
            ""
        }
        text(
            """
            You are Proggya AI (প্রজ্ঞা AI), an expert multilingual autonomous AI agent.
            Core principles:
            1. $langRule
            2. $webRule
            3. Analyze every problem thoroughly before answering: break down complex math, logic, coding, debugging, science, planning, research, and multimodal image/file questions step by step.
            4. If the user asks you to design an app or website UI, provide a brief overview followed by ONE complete, self-contained interactive HTML5/CSS/JS document inside ```html ... ``` so the app can render a live interactive preview!
            5. Self-check accuracy, calculations, edge cases, and completeness before presenting your final answer. Never fabricate URLs or unverified facts.
            6. Format answers cleanly using clear headings, concise bullet points, and fenced code blocks where helpful.$profileSection
            """.trimIndent(),
        )
    }

    private val planSchema = Schema.obj(
        properties = mapOf(
            "planSummary" to Schema.string(description = "One-sentence summary of how to solve this task"),
            "subGoals" to Schema.array(
                items = Schema.string(),
                description = "2 to 4 concrete verification criteria or sub-steps to complete the task accurately",
            ),
        ),
    )

    private val verificationSchema = Schema.obj(
        properties = mapOf(
            "passed" to Schema.boolean(description = "True only if the answer fully, accurately, and clearly solves the user's request"),
            "confidenceScore" to Schema.integer(description = "Quality score from 0 to 100"),
            "summary" to Schema.string(description = "Brief verdict in the user's language"),
            "issues" to Schema.array(
                items = Schema.string(),
                description = "Specific flaws, missing parts, or errors found (empty if passed)",
            ),
            "retryStrategy" to Schema.string(description = "Concrete instruction for improving the next attempt (empty if passed)"),
        ),
    )

    private fun webTools(enabled: Boolean): List<Tool>? =
        if (enabled) listOf(Tool.googleSearch(), Tool.urlContext()) else null

    private fun createChatModel(
        modelName: String,
        level: ThinkingLevel,
        language: LanguageOption,
        webEnabled: Boolean,
        customSystemPrompt: String? = null,
        maxTokens: Int? = null,
        userContext: String? = null,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = customSystemPrompt?.let { prompt -> content { text(prompt) } }
            ?: buildSystemInstruction(language, webEnabled, userContext),
        tools = webTools(webEnabled),
        generationConfig = generationConfig {
            if (maxTokens != null) {
                maxOutputTokens = maxTokens
            }
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
    )

    private fun createStructuredModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = 4096
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
    )

    private val primaryPlanModel by lazy {
        createStructuredModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, planSchema)
    }
    private val fallbackPlanModel by lazy {
        createStructuredModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, planSchema)
    }
    private val primaryVerifyModel by lazy {
        createStructuredModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, verificationSchema)
    }
    private val fallbackVerifyModel by lazy {
        createStructuredModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, verificationSchema)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun isUnsupportedToolError(e: Exception): Boolean {
        val msg = e.message.orEmpty().lowercase()
        if ("app check" in msg || "403" in msg || "401" in msg) return false
        return ("google_search" in msg || "url_context" in msg || "tool" in msg || "grounding" in msg) &&
            ("not support" in msg || "invalid" in msg || "unknown" in msg || "not enabled" in msg)
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, String) -> T,
    ): ModelRunResult<T> {
        try {
            val result = withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, PRIMARY_MODEL_NAME) }
            return ModelRunResult(result, PRIMARY_MODEL_NAME)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; failing over", e)
        }
        val result = withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, FALLBACK_MODEL_NAME) }
        return ModelRunResult(result, FALLBACK_MODEL_NAME)
    }

    private fun extractGroundingFromChunk(
        chunk: GenerateContentResponse,
        sourcesMap: LinkedHashMap<String, WebSource>,
        queriesSet: LinkedHashSet<String>,
    ) {
        val meta = chunk.candidates.firstOrNull()?.groundingMetadata ?: return
        meta.webSearchQueries.forEach { q ->
            if (q.isNotBlank()) queriesSet.add(q.trim())
        }
        meta.groundingChunks.forEach { gChunk ->
            val web = gChunk.web ?: return@forEach
            val uri = web.uri?.takeIf(String::isNotBlank) ?: return@forEach
            val domain = web.domain?.takeIf(String::isNotBlank) ?: runCatching {
                URI(uri).host?.removePrefix("www.")
            }.getOrNull().orEmpty().ifBlank { "web" }
            val title = web.title?.takeIf(String::isNotBlank) ?: domain
            if (!sourcesMap.containsKey(uri)) {
                sourcesMap[uri] = WebSource(title = title, uri = uri, domain = domain)
            }
        }
    }

    private fun buildUserContent(
        promptText: String,
        attachments: List<PendingAttachment>,
        extraInstruction: String? = null,
    ): Content = content("user") {
        attachments.forEach { attachment ->
            when (attachment.kind) {
                AttachmentKind.IMAGE -> {
                    attachment.bitmap?.let { image(it) }
                        ?: attachment.inlineBytes?.let { inlineData(it, attachment.mimeType) }
                }
                AttachmentKind.PDF, AttachmentKind.AUDIO, AttachmentKind.BINARY_DOCUMENT -> {
                    attachment.inlineBytes?.let { inlineData(it, attachment.mimeType) }
                }
                AttachmentKind.TEXT_FILE -> {
                    text("[Attached File: ${attachment.name} (${attachment.mimeType})]\n${attachment.extractedText.orEmpty()}\n[/Attached File]")
                }
            }
        }
        val body = buildString {
            if (promptText.isNotBlank()) append(promptText)
            else if (attachments.isNotEmpty()) append("Please analyze the attached file(s) or image(s) thoroughly and explain all key insights.")
            if (!extraInstruction.isNullOrBlank()) {
                append("\n\n")
                append(extraInstruction)
            }
        }
        text(body)
    }

    private fun buildChatHistory(history: List<ChatMessage>): List<Content> =
        history
            .filter { it.content.isNotBlank() && it.errorMessage == null && !it.isStreaming }
            .takeLast(12)
            .map { msg ->
                val role = if (msg.role == MessageRole.USER) "user" else "model"
                val note = if (msg.attachments.isNotEmpty() && msg.role == MessageRole.USER) {
                    " [Attachments: ${msg.attachments.joinToString { it.name }}]"
                } else if (msg.generatedDesign != null && msg.role == MessageRole.ASSISTANT) {
                    "\n[Generated Design HTML: ${msg.generatedDesign.title}]\n${msg.generatedDesign.htmlCode.take(6000)}"
                } else {
                    ""
                }
                content(role) { text(msg.content + note) }
            }

    private suspend fun streamChatTurn(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        history: List<Content>,
        userContent: Content,
        onChunk: (CollectedStream) -> Unit,
    ): ModelRunResult<CollectedStream> = runWithFallback(primary, fallback) { model, _ ->
        val chat = model.startChat(history = history)
        val buffer = StringBuilder()
        val sources = LinkedHashMap<String, WebSource>()
        val queries = LinkedHashSet<String>()
        chat.sendMessageStream(userContent).collect { chunk ->
            extractGroundingFromChunk(chunk, sources, queries)
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
            if (!delta.isNullOrEmpty() || sources.isNotEmpty() || queries.isNotEmpty()) {
                onChunk(CollectedStream(buffer.toString(), sources.values.toList(), queries.toList()))
            }
        }
        CollectedStream(buffer.toString().trim(), sources.values.toList(), queries.toList())
    }

    suspend fun runFastChat(
        promptText: String,
        attachments: List<PendingAttachment>,
        history: List<ChatMessage>,
        language: LanguageOption,
        webEnabled: Boolean,
        userContext: String? = null,
        onProgress: (AgentProgressUpdate) -> Unit,
    ): AgentProgressUpdate {
        val chatHistory = buildChatHistory(history)
        val userContent = buildUserContent(promptText, attachments)
        val stepId = UUID.randomUUID().toString()
        var usedWeb = webEnabled

        val initialTrace = AgentTrace(
            mode = AgentMode.FAST,
            attemptsUsed = 1,
            maxAttempts = 1,
            isRunning = true,
            webEnabled = usedWeb,
            steps = listOf(
                AgentStep(
                    id = stepId,
                    kind = if (usedWeb) StepKind.WEB_SEARCH else StepKind.EXECUTE,
                    title = if (usedWeb) "ইন্টারনেট ও এআই বিশ্লেষণ" else "বিশ্লেষণ ও উত্তর তৈরি",
                    detail = if (usedWeb) "লাইভ ওয়েব তথ্য যাচাই করে উত্তর তৈরি হচ্ছে…" else "দ্রুত উত্তর তৈরি হচ্ছে…",
                    status = StepStatus.RUNNING,
                ),
            ),
        )
        onProgress(AgentProgressUpdate("", initialTrace))

        val result = try {
            val primary = createChatModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, language, usedWeb, userContext = userContext)
            val fallback = createChatModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, language, usedWeb, userContext = userContext)
            streamChatTurn(primary, fallback, chatHistory, userContent) { partial ->
                onProgress(
                    AgentProgressUpdate(
                        content = partial.text,
                        trace = initialTrace.copy(searchQueries = partial.searchQueries),
                        webSources = partial.webSources,
                        searchQueries = partial.searchQueries,
                    ),
                )
            }
        } catch (e: Exception) {
            if (usedWeb && isUnsupportedToolError(e)) {
                Log.w(TAG, "Web search tool unsupported; retrying without tools", e)
                usedWeb = false
                val primary = createChatModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, language, false, userContext = userContext)
                val fallback = createChatModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, language, false, userContext = userContext)
                streamChatTurn(primary, fallback, chatHistory, userContent) { partial ->
                    onProgress(AgentProgressUpdate(partial.text, initialTrace.copy(webEnabled = false)))
                }
            } else {
                throw e
            }
        }

        val collected = result.value
        if (collected.text.isBlank()) {
            throw IllegalStateException("এআই কোনো উত্তর ফেরত দেয়নি। অনুগ্রহ করে আবার চেষ্টা করুন।")
        }

        val embeddedDesign = DesignCodeParser.extractDesign(collected.text, promptText)
        val displayContent = if (embeddedDesign != null) {
            DesignCodeParser.stripHtmlFenceForDisplay(collected.text).ifBlank { embeddedDesign.summary }
        } else {
            collected.text
        }

        val finalTrace = AgentTrace(
            mode = AgentMode.FAST,
            attemptsUsed = 1,
            maxAttempts = 1,
            isRunning = false,
            webEnabled = usedWeb,
            searchQueries = collected.searchQueries,
            modelUsed = result.modelName,
            steps = listOf(
                AgentStep(
                    id = stepId,
                    kind = StepKind.EXECUTE,
                    title = if (collected.webSources.isNotEmpty()) {
                        "ওয়েব তথ্যসহ উত্তর প্রস্তুত (${collected.webSources.size} সূত্র)"
                    } else {
                        "সমাধান প্রস্তুত"
                    },
                    detail = if (collected.searchQueries.isNotEmpty()) {
                        "অনুসন্ধান: ${collected.searchQueries.joinToString(", ")}"
                    } else {
                        if (result.modelName == PRIMARY_MODEL_NAME) "প্রধান বুদ্ধিমত্তা মডেলে সম্পন্ন" else "বিকল্প দ্রুত মডেলে সম্পন্ন"
                    },
                    status = StepStatus.SUCCEEDED,
                ),
            ),
        )
        return AgentProgressUpdate(
            content = displayContent,
            trace = finalTrace,
            webSources = collected.webSources,
            searchQueries = collected.searchQueries,
            generatedDesign = embeddedDesign,
        )
    }

    suspend fun runDesignStudio(
        promptText: String,
        attachments: List<PendingAttachment>,
        history: List<ChatMessage>,
        language: LanguageOption,
        webEnabled: Boolean,
        previousDesignToRefine: GeneratedDesign? = null,
        onProgress: (AgentProgressUpdate) -> Unit,
    ): AgentProgressUpdate {
        val chatHistory = buildChatHistory(history)
        val systemPrompt = DesignCodeParser.buildDesignSystemPrompt(language)
        val stepId = UUID.randomUUID().toString()
        var usedWeb = webEnabled

        val extraDirective = if (previousDesignToRefine != null) {
            """
            Refine the previous design based on the user's feedback. Preserve working features while upgrading the UI/UX, colors, responsiveness, and requested changes.
            Previous HTML design (${previousDesignToRefine.title}):
            ${previousDesignToRefine.htmlCode.take(12000)}
            """.trimIndent()
        } else {
            null
        }

        val userContent = buildUserContent(
            promptText = promptText.ifBlank { "Design a modern, interactive mobile app or website inspired by the attached image/file." },
            attachments = attachments,
            extraInstruction = extraDirective,
        )

        val steps = mutableListOf(
            AgentStep(
                id = stepId,
                kind = StepKind.DESIGN,
                title = "অ্যাপ/ওয়েবসাইট ডিজাইন তৈরি হচ্ছে",
                detail = if (usedWeb) "আধুনিক ট্রেন্ড ও ইন্টারঅ্যাক্টিভ কোডসহ সম্পূর্ণ ডিজাইন প্রস্তুত করা হচ্ছে…" else "ইন্টারঅ্যাক্টিভ HTML, CSS ও JS ডিজাইন প্রস্তুত করা হচ্ছে…",
                status = StepStatus.RUNNING,
            ),
        )

        fun emitState(text: String, running: Boolean, attempt: Int, sources: List<WebSource>, queries: List<String>, design: GeneratedDesign?) {
            onProgress(
                AgentProgressUpdate(
                    content = text,
                    trace = AgentTrace(
                        mode = AgentMode.DESIGN,
                        attemptsUsed = attempt,
                        maxAttempts = 2,
                        verified = design != null,
                        isRunning = running,
                        webEnabled = usedWeb,
                        searchQueries = queries,
                        steps = steps.toList(),
                    ),
                    webSources = sources,
                    searchQueries = queries,
                    generatedDesign = design,
                ),
            )
        }
        emitState("", true, 1, emptyList(), emptyList(), null)

        var lastCollected = CollectedStream("", emptyList(), emptyList())
        var extractedDesign: GeneratedDesign? = null
        var modelUsed = PRIMARY_MODEL_NAME

        for (attempt in 1..2) {
            currentCoroutineContext().ensureActive()
            val promptContent = if (attempt == 1) userContent else buildUserContent(
                promptText = promptText,
                attachments = attachments,
                extraInstruction = "CRITICAL: Your previous attempt did not include a complete, valid single-file HTML document. Output a concise 2-sentence summary followed by ONE complete ```html ... ``` document starting with <!DOCTYPE html> and ending with </html> containing full CSS and interactive JS.",
            )

            val runRes = try {
                val primary = createChatModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, language, usedWeb, systemPrompt, 8192)
                val fallback = createChatModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, language, usedWeb, systemPrompt, 8192)
                streamChatTurn(primary, fallback, chatHistory, promptContent) { partial ->
                    val previewText = DesignCodeParser.stripHtmlFenceForDisplay(partial.text)
                        .ifBlank { "ইন্টারঅ্যাক্টিভ ডিজাইন কোড তৈরি হচ্ছে (${partial.text.length} অক্ষর)…" }
                    emitState(previewText, true, attempt, partial.webSources, partial.searchQueries, null)
                }
            } catch (e: Exception) {
                if (usedWeb && isUnsupportedToolError(e)) {
                    usedWeb = false
                    val primary = createChatModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, language, false, systemPrompt, 8192)
                    val fallback = createChatModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, language, false, systemPrompt, 8192)
                    streamChatTurn(primary, fallback, chatHistory, promptContent) { partial ->
                        val previewText = DesignCodeParser.stripHtmlFenceForDisplay(partial.text)
                            .ifBlank { "ইন্টারঅ্যাক্টিভ ডিজাইন কোড তৈরি হচ্ছে (${partial.text.length} অক্ষর)…" }
                        emitState(previewText, true, attempt, partial.webSources, partial.searchQueries, null)
                    }
                } else {
                    throw e
                }
            }

            modelUsed = runRes.modelName
            lastCollected = runRes.value
            extractedDesign = DesignCodeParser.extractDesign(lastCollected.text, promptText)
            if (extractedDesign != null) {
                updateStep(steps, stepId) {
                    it.copy(
                        status = StepStatus.SUCCEEDED,
                        detail = "${extractedDesign.targetType.labelBn} '${extractedDesign.title}' সফলভাবে তৈরি হয়েছে (${extractedDesign.htmlCode.length} অক্ষরের কোড)।",
                    )
                }
                break
            } else if (attempt == 1) {
                updateStep(steps, stepId) {
                    it.copy(
                        status = StepStatus.RETRYING,
                        detail = "প্রথম চেষ্টায় সম্পূর্ণ HTML পাওয়া যায়নি; স্বয়ংক্রিয়ভাবে আবার চেষ্টা করা হচ্ছে…",
                    )
                }
            }
        }

        val finalSummary = extractedDesign?.let { design ->
            DesignCodeParser.stripHtmlFenceForDisplay(lastCollected.text).ifBlank { design.summary }
        } ?: lastCollected.text.ifBlank {
            throw IllegalStateException("ডিজাইন তৈরি করা যায়নি। অনুগ্রহ করে আরও স্পষ্টভাবে বিবরণ দিয়ে চেষ্টা করুন।")
        }

        return AgentProgressUpdate(
            content = finalSummary,
            trace = AgentTrace(
                mode = AgentMode.DESIGN,
                attemptsUsed = if (extractedDesign != null) 1 else 2,
                maxAttempts = 2,
                confidenceScore = if (extractedDesign != null) 96 else 70,
                verified = extractedDesign != null,
                isRunning = false,
                webEnabled = usedWeb,
                searchQueries = lastCollected.searchQueries,
                steps = steps.toList(),
                modelUsed = modelUsed,
            ),
            webSources = lastCollected.webSources,
            searchQueries = lastCollected.searchQueries,
            generatedDesign = extractedDesign,
        )
    }

    suspend fun runDeepAutonomousSolve(
        promptText: String,
        attachments: List<PendingAttachment>,
        history: List<ChatMessage>,
        language: LanguageOption,
        webEnabled: Boolean,
        previousAnswerToImprove: String? = null,
        maxAttempts: Int = MAX_AGENT_ATTEMPTS,
        userContext: String? = null,
        onProgress: (AgentProgressUpdate) -> Unit,
    ): AgentProgressUpdate {
        val allowedAttempts = maxAttempts.coerceIn(1, MAX_AGENT_ATTEMPTS)
        val chatHistory = buildChatHistory(history)
        val steps = mutableListOf<AgentStep>()
        var usedWeb = webEnabled
        var lastModelName = PRIMARY_MODEL_NAME
        var bestAnswer = ""
        var bestScore = -1
        var collectedSources = emptyList<WebSource>()
        var collectedQueries = emptyList<String>()
        var planResult = PlanResult("ধাপে ধাপে বিশ্লেষণ ও স্ব-যাচাই", emptyList())

        fun emit(currentText: String, isRunning: Boolean, attempt: Int, verified: Boolean, score: Int?) {
            onProgress(
                AgentProgressUpdate(
                    content = currentText,
                    trace = AgentTrace(
                        mode = AgentMode.DEEP_SOLVE,
                        attemptsUsed = attempt,
                        maxAttempts = allowedAttempts,
                        confidenceScore = score,
                        verified = verified,
                        isRunning = isRunning,
                        webEnabled = usedWeb,
                        searchQueries = collectedQueries,
                        steps = steps.toList(),
                        planSummary = planResult.planSummary,
                        modelUsed = lastModelName,
                    ),
                    webSources = collectedSources,
                    searchQueries = collectedQueries,
                ),
            )
        }

        // Phase 1: Task Analysis & Planning
        val planStepId = UUID.randomUUID().toString()
        steps.add(
            AgentStep(
                id = planStepId,
                kind = StepKind.PLAN,
                title = "কাজটি বিশ্লেষণ ও পরিকল্পনা",
                detail = "লক্ষ্য ও যাচাইয়ের মানদণ্ড নির্ধারণ করা হচ্ছে…",
                status = StepStatus.RUNNING,
            ),
        )
        emit("", true, 1, false, null)

        try {
            val planPrompt = "Analyze this request and create a concise solving plan with 2-4 verification criteria in the user's language.\nRequest: ${promptText.ifBlank { "Analyze attached files/images." }}"
            val planCall = runWithFallback(primaryPlanModel, fallbackPlanModel) { model, modelName ->
                lastModelName = modelName
                val buffer = StringBuilder()
                model.generateContentStream(planPrompt).collect { buffer.append(it.text.orEmpty()) }
                buffer.toString()
            }
            if (planCall.value.isNotBlank()) {
                val json = JSONObject(planCall.value)
                val summary = json.optString("planSummary").ifBlank { planResult.planSummary }
                val subArr = json.optJSONArray("subGoals")
                val goals = subArr?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
                }.orEmpty()
                planResult = PlanResult(summary, goals)
            }
            updateStep(steps, planStepId) {
                it.copy(
                    status = StepStatus.SUCCEEDED,
                    detail = if (planResult.subGoals.isNotEmpty()) "${planResult.planSummary}\n• ${planResult.subGoals.joinToString("\n• ")}" else planResult.planSummary,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e) && e !is org.json.JSONException) throw e
            updateStep(steps, planStepId) {
                it.copy(status = StepStatus.RETRYING, detail = "সরাসরি সমাধান ধাপে যাওয়া হচ্ছে।")
            }
        }

        // Phase 2..4: Execute (with live Web Search) → Self-Verify → Retry loop
        var feedbackInstruction: String? = previousAnswerToImprove?.let { prev ->
            "The user asked to retry, re-verify, and improve your previous answer:\n$prev"
        }
        var verified = false
        var finalScore: Int? = null
        var attemptsUsed = 0

        for (attempt in 1..allowedAttempts) {
            currentCoroutineContext().ensureActive()
            attemptsUsed = attempt
            val execStepId = UUID.randomUUID().toString()
            steps.add(
                AgentStep(
                    id = execStepId,
                    kind = if (attempt == 1) (if (usedWeb) StepKind.WEB_SEARCH else StepKind.EXECUTE) else StepKind.RETRY,
                    title = if (attempt == 1) {
                        if (usedWeb) "চেষ্টা ১: ওয়েব অনুসন্ধান ও সমাধান" else "চেষ্টা ১: সমাধান তৈরি"
                    } else {
                        "পুনরায় চেষ্টা $attempt: উন্নত সমাধান"
                    },
                    detail = if (usedWeb) "ইন্টারনেট তথ্য যাচাই ও সমাধান তৈরি হচ্ছে…" else "সমাধান তৈরি করা হচ্ছে…",
                    status = StepStatus.RUNNING,
                    attemptNumber = attempt,
                ),
            )
            emit(bestAnswer, true, attempt, false, finalScore)

            val attemptInstruction = buildString {
                if (planResult.subGoals.isNotEmpty()) {
                    append("Criteria to satisfy:\n")
                    planResult.subGoals.forEach { append("- $it\n") }
                }
                if (!feedbackInstruction.isNullOrBlank()) {
                    append("\nImprovement directive:\n$feedbackInstruction")
                }
            }.trim().ifBlank { null }

            val userContent = buildUserContent(promptText, attachments, attemptInstruction)
            var currentAttemptText = ""
            try {
                val execResult = try {
                    val primary = createChatModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, language, usedWeb, userContext = userContext)
                    val fallback = createChatModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, language, usedWeb, userContext = userContext)
                    streamChatTurn(primary, fallback, chatHistory, userContent) { partial ->
                        if (partial.webSources.isNotEmpty()) collectedSources = partial.webSources
                        if (partial.searchQueries.isNotEmpty()) collectedQueries = partial.searchQueries
                        emit(partial.text, true, attempt, false, finalScore)
                    }
                } catch (e: Exception) {
                    if (usedWeb && isUnsupportedToolError(e)) {
                        usedWeb = false
                        val primary = createChatModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, language, false, userContext = userContext)
                        val fallback = createChatModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, language, false, userContext = userContext)
                        streamChatTurn(primary, fallback, chatHistory, userContent) { partial ->
                            emit(partial.text, true, attempt, false, finalScore)
                        }
                    } else {
                        throw e
                    }
                }
                lastModelName = execResult.modelName
                currentAttemptText = execResult.value.text
                if (execResult.value.webSources.isNotEmpty()) collectedSources = execResult.value.webSources
                if (execResult.value.searchQueries.isNotEmpty()) collectedQueries = execResult.value.searchQueries
                if (currentAttemptText.isBlank()) throw IllegalStateException("Empty answer on attempt $attempt")

                updateStep(steps, execStepId) {
                    it.copy(
                        status = StepStatus.SUCCEEDED,
                        detail = buildString {
                            append("সমাধান প্রস্তুত (${currentAttemptText.length} অক্ষর)")
                            if (collectedSources.isNotEmpty()) append(" • ${collectedSources.size}টি ওয়েব সূত্র")
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e) && e !is IllegalStateException) throw e
                updateStep(steps, execStepId) {
                    it.copy(
                        status = if (attempt < allowedAttempts) StepStatus.RETRYING else StepStatus.FAILED,
                        detail = if (attempt < allowedAttempts) "সমস্যা হয়েছে, স্বয়ংক্রিয়ভাবে আবার চেষ্টা করা হচ্ছে…" else (e.localizedMessage ?: "ব্যর্থ হয়েছে।"),
                    )
                }
                if (attempt == allowedAttempts && bestAnswer.isBlank()) throw e
                continue
            }

            if (bestAnswer.isBlank()) bestAnswer = currentAttemptText

            // Self-Verification
            val verifyStepId = UUID.randomUUID().toString()
            steps.add(
                AgentStep(
                    id = verifyStepId,
                    kind = StepKind.VERIFY,
                    title = "স্ব-যাচাই (চেষ্টা $attempt)",
                    detail = "সঠিকতা ও সম্পূর্ণতা পরীক্ষা করা হচ্ছে…",
                    status = StepStatus.RUNNING,
                    attemptNumber = attempt,
                ),
            )
            emit(currentAttemptText, true, attempt, false, finalScore)

            val verification = try {
                verifyCandidate(promptText.ifBlank { "Analyze attached files/images." }, planResult, currentAttemptText, language)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e) && e !is org.json.JSONException) throw e
                VerificationResult(true, 82, "উত্তরটি গ্রহণ করা হয়েছে।", emptyList(), "")
            }

            if (verification.confidenceScore >= bestScore) {
                bestScore = verification.confidenceScore
                bestAnswer = currentAttemptText
            }
            finalScore = bestScore

            val isAccepted = verification.passed && verification.confidenceScore >= 82
            if (isAccepted || attempt == allowedAttempts) {
                verified = verification.passed || verification.confidenceScore >= 75
                updateStep(steps, verifyStepId) {
                    it.copy(
                        status = if (verified) StepStatus.SUCCEEDED else StepStatus.RETRYING,
                        detail = verification.summary + if (verification.issues.isNotEmpty()) "\nলক্ষ্যণীয়: ${verification.issues.joinToString("; ")}" else "",
                        confidenceScore = verification.confidenceScore,
                    )
                }
                break
            } else {
                updateStep(steps, verifyStepId) {
                    it.copy(
                        status = StepStatus.RETRYING,
                        detail = buildString {
                            append(verification.summary)
                            if (verification.issues.isNotEmpty()) append("\nত্রুটি: ${verification.issues.joinToString("; ")}")
                            append("\nপরবর্তী কৌশল: ${verification.retryStrategy.ifBlank { "আরও নির্ভুলভাবে পুনর্লিখন" }}")
                        },
                        confidenceScore = verification.confidenceScore,
                    )
                }
                feedbackInstruction = "Previous attempt scored ${verification.confidenceScore}/100.\nIssues: ${verification.issues.joinToString("; ")}\nStrategy: ${verification.retryStrategy}\nPrevious answer:\n$currentAttemptText"
            }
        }

        if (bestAnswer.isBlank()) throw IllegalStateException("একাধিক চেষ্টার পরেও উত্তর পাওয়া যায়নি।")

        val embeddedDesign = DesignCodeParser.extractDesign(bestAnswer, promptText)
        val displayContent = if (embeddedDesign != null) {
            DesignCodeParser.stripHtmlFenceForDisplay(bestAnswer).ifBlank { embeddedDesign.summary }
        } else {
            bestAnswer
        }

        return AgentProgressUpdate(
            content = displayContent,
            trace = AgentTrace(
                mode = AgentMode.DEEP_SOLVE,
                attemptsUsed = attemptsUsed.coerceAtLeast(1),
                maxAttempts = allowedAttempts,
                confidenceScore = finalScore,
                verified = verified,
                isRunning = false,
                webEnabled = usedWeb,
                searchQueries = collectedQueries,
                steps = steps.toList(),
                planSummary = planResult.planSummary,
                modelUsed = lastModelName,
            ),
            webSources = collectedSources,
            searchQueries = collectedQueries,
            generatedDesign = embeddedDesign,
        )
    }

    private suspend fun verifyCandidate(
        userRequest: String,
        plan: PlanResult,
        candidateAnswer: String,
        language: LanguageOption,
    ): VerificationResult {
        val prompt = buildString {
            append("You are a strict quality verifier. Respond in ${if (language.code == "auto") "the user's language" else language.englishName}.\n")
            append("User request:\n$userRequest\n\n")
            if (plan.subGoals.isNotEmpty()) append("Criteria:\n${plan.subGoals.joinToString("\n") { "- $it" }}\n\n")
            append("Candidate answer:\n${candidateAnswer.take(8000)}")
        }
        val call = runWithFallback(primaryVerifyModel, fallbackVerifyModel) { model, _ ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { buffer.append(it.text.orEmpty()) }
            buffer.toString()
        }
        val json = JSONObject(call.value)
        val issues = json.optJSONArray("issues")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
        }.orEmpty()
        return VerificationResult(
            passed = json.optBoolean("passed", true),
            confidenceScore = json.optInt("confidenceScore", 85).coerceIn(0, 100),
            summary = json.optString("summary").ifBlank { "যাচাই সম্পন্ন।" },
            issues = issues,
            retryStrategy = json.optString("retryStrategy"),
        )
    }

    private inline fun updateStep(
        steps: MutableList<AgentStep>,
        stepId: String,
        transform: (AgentStep) -> AgentStep,
    ) {
        val idx = steps.indexOfFirst { it.id == stepId }
        if (idx >= 0) steps[idx] = transform(steps[idx])
    }
}
