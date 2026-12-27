package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.AgentMode
import com.example.data.model.AgentStep
import com.example.data.model.AgentTrace
import com.example.data.model.AttachmentKind
import com.example.data.model.ChatMessage
import com.example.data.model.ChatSession
import com.example.data.model.DesignTarget
import com.example.data.model.GeneratedDesign
import com.example.data.model.MessageRole
import com.example.data.model.SavedAttachmentMeta
import com.example.data.model.StepKind
import com.example.data.model.StepStatus
import com.example.data.model.WebSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

@Database(
    entities = [ChatSessionEntity::class, ChatMessageEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class ChatDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao

    companion object {
        @Volatile
        private var INSTANCE: ChatDatabase? = null

        fun getInstance(context: Context): ChatDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ChatDatabase::class.java,
                    "proggya_chat.db",
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also { INSTANCE = it }
            }
    }
}

class ChatRepository(private val dao: ChatDao) {
    fun observeSessions(): Flow<List<ChatSession>> =
        dao.observeSessions().map { entities ->
            entities.map {
                ChatSession(
                    id = it.id,
                    title = it.title,
                    updatedAtMs = it.updatedAtMs,
                    messageCount = it.messageCount,
                )
            }
        }

    fun observeMessages(sessionId: String): Flow<List<ChatMessage>> =
        dao.observeMessages(sessionId).map { entities -> entities.map { it.toDomain() } }

    suspend fun getMessagesOnce(sessionId: String): List<ChatMessage> =
        dao.getMessagesOnce(sessionId).map { it.toDomain() }

    suspend fun createOrUpdateSession(session: ChatSession) {
        dao.upsertSession(
            ChatSessionEntity(
                id = session.id,
                title = session.title,
                updatedAtMs = session.updatedAtMs,
                messageCount = session.messageCount,
            ),
        )
    }

    suspend fun updateSessionTitle(sessionId: String, title: String) {
        dao.updateSessionTitle(sessionId, title, System.currentTimeMillis())
    }

    suspend fun saveMessage(message: ChatMessage) {
        dao.upsertMessage(message.toEntity())
        dao.refreshSessionMeta(message.sessionId, message.timestampMs)
    }

    suspend fun deleteSession(sessionId: String) {
        dao.deleteSession(sessionId)
    }

    suspend fun clearAllSessions() {
        dao.deleteAllSessions()
    }

    private fun ChatMessage.toEntity(): ChatMessageEntity = ChatMessageEntity(
        id = id,
        sessionId = sessionId,
        role = role.name,
        content = content,
        timestampMs = timestampMs,
        attachmentsJson = if (attachments.isEmpty()) null else serializeAttachments(attachments),
        traceJson = trace?.let { serializeTrace(it) },
        webSourcesJson = if (webSources.isEmpty()) null else serializeWebSources(webSources),
        searchQueriesJson = if (searchQueries.isEmpty()) null else serializeStringList(searchQueries),
        generatedDesignJson = generatedDesign?.let { serializeDesign(it) },
        errorMessage = errorMessage,
    )

    private fun ChatMessageEntity.toDomain(): ChatMessage = ChatMessage(
        id = id,
        sessionId = sessionId,
        role = runCatching { MessageRole.valueOf(role) }.getOrDefault(MessageRole.ASSISTANT),
        content = content,
        timestampMs = timestampMs,
        attachments = attachmentsJson?.let { deserializeAttachments(it) } ?: emptyList(),
        trace = traceJson?.let { deserializeTrace(it) },
        webSources = webSourcesJson?.let { deserializeWebSources(it) } ?: emptyList(),
        searchQueries = searchQueriesJson?.let { deserializeStringList(it) } ?: emptyList(),
        generatedDesign = generatedDesignJson?.let { deserializeDesign(it) },
        isStreaming = false,
        errorMessage = errorMessage,
    )

    private fun serializeAttachments(items: List<SavedAttachmentMeta>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("name", item.name)
                    put("mimeType", item.mimeType)
                    put("sizeBytes", item.sizeBytes)
                    put("kind", item.kind.name)
                    if (item.uriString != null) put("uriString", item.uriString)
                },
            )
        }
        return arr.toString()
    }

    private fun deserializeAttachments(json: String): List<SavedAttachmentMeta> =
        runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                SavedAttachmentMeta(
                    name = obj.optString("name", "ফাইল"),
                    mimeType = obj.optString("mimeType", "application/octet-stream"),
                    sizeBytes = obj.optLong("sizeBytes", 0L),
                    kind = runCatching { AttachmentKind.valueOf(obj.optString("kind")) }
                        .getOrDefault(AttachmentKind.BINARY_DOCUMENT),
                    uriString = obj.optString("uriString").ifBlank { null },
                )
            }
        }.getOrDefault(emptyList())

    private fun serializeWebSources(items: List<WebSource>): String {
        val arr = JSONArray()
        items.forEach { src ->
            arr.put(
                JSONObject().apply {
                    put("title", src.title)
                    put("uri", src.uri)
                    put("domain", src.domain)
                },
            )
        }
        return arr.toString()
    }

    private fun deserializeWebSources(json: String): List<WebSource> =
        runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                WebSource(
                    title = obj.optString("title"),
                    uri = obj.optString("uri"),
                    domain = obj.optString("domain"),
                )
            }
        }.getOrDefault(emptyList())

    private fun serializeStringList(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun deserializeStringList(json: String): List<String> =
        runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
        }.getOrDefault(emptyList())

    private fun serializeDesign(design: GeneratedDesign): String = JSONObject().apply {
        put("title", design.title)
        put("targetType", design.targetType.name)
        put("summary", design.summary)
        put("htmlCode", design.htmlCode)
        put("paletteHex", JSONArray(design.paletteHex))
    }.toString()

    private fun deserializeDesign(json: String): GeneratedDesign? = runCatching {
        val obj = JSONObject(json)
        val html = obj.optString("htmlCode")
        if (html.isBlank()) return@runCatching null
        val paletteArr = obj.optJSONArray("paletteHex") ?: JSONArray()
        val palette = (0 until paletteArr.length()).mapNotNull { paletteArr.optString(it).takeIf(String::isNotBlank) }
        GeneratedDesign(
            title = obj.optString("title", "ডিজাইন প্রিভিউ"),
            targetType = runCatching { DesignTarget.valueOf(obj.optString("targetType")) }
                .getOrDefault(DesignTarget.WEBSITE),
            summary = obj.optString("summary"),
            htmlCode = html,
            paletteHex = palette,
        )
    }.getOrNull()

    private fun serializeTrace(trace: AgentTrace): String {
        val stepsArr = JSONArray()
        trace.steps.forEach { step ->
            stepsArr.put(
                JSONObject().apply {
                    put("id", step.id)
                    put("kind", step.kind.name)
                    put("title", step.title)
                    put("detail", step.detail)
                    put("status", step.status.name)
                    put("attemptNumber", step.attemptNumber)
                    if (step.confidenceScore != null) put("confidenceScore", step.confidenceScore)
                },
            )
        }
        return JSONObject().apply {
            put("mode", trace.mode.name)
            put("attemptsUsed", trace.attemptsUsed)
            put("maxAttempts", trace.maxAttempts)
            if (trace.confidenceScore != null) put("confidenceScore", trace.confidenceScore)
            put("verified", trace.verified)
            put("webEnabled", trace.webEnabled)
            put("searchQueries", JSONArray(trace.searchQueries))
            if (trace.planSummary != null) put("planSummary", trace.planSummary)
            if (trace.modelUsed != null) put("modelUsed", trace.modelUsed)
            put("steps", stepsArr)
        }.toString()
    }

    private fun deserializeTrace(json: String): AgentTrace? =
        runCatching {
            val obj = JSONObject(json)
            val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
            val steps = (0 until stepsArr.length()).map { i ->
                val s = stepsArr.getJSONObject(i)
                AgentStep(
                    id = s.optString("id"),
                    kind = runCatching { StepKind.valueOf(s.optString("kind")) }
                        .getOrDefault(StepKind.EXECUTE),
                    title = s.optString("title"),
                    detail = s.optString("detail"),
                    status = runCatching { StepStatus.valueOf(s.optString("status")) }
                        .getOrDefault(StepStatus.SUCCEEDED),
                    attemptNumber = s.optInt("attemptNumber", 1),
                    confidenceScore = if (s.has("confidenceScore")) s.optInt("confidenceScore") else null,
                )
            }
            val queriesArr = obj.optJSONArray("searchQueries") ?: JSONArray()
            val queries = (0 until queriesArr.length()).mapNotNull { queriesArr.optString(it).takeIf(String::isNotBlank) }
            AgentTrace(
                mode = runCatching { AgentMode.valueOf(obj.optString("mode")) }
                    .getOrDefault(AgentMode.FAST),
                attemptsUsed = obj.optInt("attemptsUsed", 1),
                maxAttempts = obj.optInt("maxAttempts", 3),
                confidenceScore = if (obj.has("confidenceScore")) obj.optInt("confidenceScore") else null,
                verified = obj.optBoolean("verified", false),
                isRunning = false,
                webEnabled = obj.optBoolean("webEnabled", true),
                searchQueries = queries,
                steps = steps,
                planSummary = obj.optString("planSummary").ifBlank { null },
                modelUsed = obj.optString("modelUsed").ifBlank { null },
            )
        }.getOrNull()
}
