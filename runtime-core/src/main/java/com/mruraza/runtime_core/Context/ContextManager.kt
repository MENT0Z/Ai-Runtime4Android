package com.mruraza.runtime_core.Context

// here we have to write the
/*
* data class ContextPackage(
    val sessionId: String,
    val recentHistory: List<ConversationTurn>,
    val userPreferences: UserPreferences,
    val deviceContext: DeviceContext,
    val relevantMemories: List<MemoryEntry>,
    val activeWorkflows: WorkflowState?
)
* */


import android.util.Log
import com.mruraza.common.model.ContextPackage
import com.mruraza.common.model.MemoryEntry
import com.mruraza.common.model.UserPreferences
import com.mruraza.common.model.WorkflowState
import com.mruraza.runtime_core.Context.utils.ConversationTurnManager
import com.mruraza.runtime_core.Context.utils.DeviceContextManager
import com.mruraza.runtime_core.Context.utils.UserPreferenceManager
import com.mruraza.runtime_services.knowledge.KnowledgeService
import com.mruraza.runtime_services.memory.MemoryServices
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/**
 * Coordinates all context-related managers and assembles the context required
 * by the LLM for a given conversation session.
 */
class ContextManager @Inject constructor(
    private val conversationTurnManager: ConversationTurnManager,
    private val userPreferenceManager: UserPreferenceManager,
    private val deviceContextManager: DeviceContextManager,
    private val memoryServices: MemoryServices,
    private val knowledgeService: KnowledgeService
) {

    /**
     * Builds the complete context package for a conversation session.
     */
    suspend fun buildContext(sessionId: String, query: String = ""): ContextPackage {
        require(sessionId.isNotBlank()) {
            "Session ID must not be blank."
        }

        val recentHistory = conversationTurnManager
            .observeConversation(sessionId)
            .first()

        val userPreferences = userPreferenceManager
            .getUserPreferences()

        val deviceContext = deviceContextManager
            .getDeviceContext()

        // Fetch long-term memories relevant to the query if provided
        val relevantMemories = if (query.isNotBlank()) {
            memoryServices.recallRelevant(query).map { memo ->
                MemoryEntry(
                    id = memo.memoryId,
                    content = memo.content,
                    relevanceScore = memo.importance.toDouble(),
                    metadata = mapOf(
                        "tags" to memo.tags.joinToString(","),
                        "type" to memo.type.name
                    ),
                    createdAt = memo.createdAt
                )
            }
        } else emptyList()

        val activeWorkflows: WorkflowState? = null

        return ContextPackage(
            sessionId = sessionId,
            recentHistory = recentHistory,
            userPreferences = userPreferences,
            deviceContext = deviceContext,
            relevantMemories = relevantMemories,
            activeWorkflows = activeWorkflows,
        )
    }

    suspend fun getContext(sessionId: String, query: String = ""): ContextPackage {
        return buildContext(sessionId, query)
    }

    suspend fun refreshAndBuildContext(
        sessionId: String,
        query: String = ""
    ): ContextPackage {
        require(sessionId.isNotBlank()) {
            "Session ID must not be blank."
        }

        deviceContextManager.collectAndSaveDeviceContext()

        return buildContext(sessionId, query)
    }

    suspend fun refreshAndBuildContextWithDummyUserPref(
        sessionId: String,
        query: String = ""
    ): ContextPackage{
        require(sessionId.isNotBlank()) {
            "Session ID must not be blank."
        }
        val dummyUserPref = UserPreferences(
            language = "en",
            timezone = "America/New_York",
            preferredTone = "formal",
            responseLength = UserPreferences.ResponseLength.SHORT,
            preferences = mapOf(
                "formatted style" to "gen-z style"
            )
        )
        userPreferenceManager.saveUserPreferences(dummyUserPref)
        Log.d("ContextManager", "Dummy user preferences saved.")
        deviceContextManager.collectAndSaveDeviceContext()
        Log.d("ContextManager", "Device context saved.")
        return getContext(sessionId, query)
    }
}



