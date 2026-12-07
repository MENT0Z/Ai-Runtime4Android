package com.mruraza.runtime_core.engine

import android.util.Log
import com.mruraza.common.model.ContextPackage
import com.mruraza.common.model.ConversationTurn
import com.mruraza.llm_adapter.contract.LlmProvider
import com.mruraza.llm_adapter.contract.LlmRequest
import com.mruraza.runtime_core.Context.ContextManager
import com.mruraza.runtime_core.Prompt.PromptManager
import com.mruraza.runtime_core.agent.core.Agent
import com.mruraza.runtime_core.agent.core.AgentResult
import com.mruraza.runtime_core.agent.core.AgentTask
import com.mruraza.runtime_core.agent.executer.AgentExecuter
import com.mruraza.runtime_core.agent.executer.TaskGraphExecuter
import com.mruraza.runtime_core.agent.implementations.CalendarAgent
import com.mruraza.runtime_core.agent.implementations.MessageAgent
import com.mruraza.runtime_core.agent.implementations.ReminderAgent
import com.mruraza.runtime_core.agent.planner.Planner
import com.mruraza.runtime_core.agent.planner.PlanningRequest
import com.mruraza.runtime_core.agent.registry.AgentRegistry
import com.mruraza.runtime_core.agent.router.AgentRouter
import com.mruraza.runtime_core.session.SessionManager
import com.mruraza.runtime_services.knowledge.KnowledgeService
import com.mruraza.runtime_services.memory.MemoryServices
import com.mruraza.runtime_services.vector.VectorService
import com.mruraza.runtime_services.workflow.WorkflowEngine
import java.util.UUID
import javax.inject.Inject

data class PipelineOutput(
    val sessionId: String,
    val userQuery: String,
    val compiledPrompt: String,
    val llmResponseText: String?,
    val executionResult: AgentResult?,
    val usedModel:String?,
    val latency: String?
)

class AgentRuntimeEngine @Inject constructor(
    private val sessionManager: SessionManager,
    private val contextManager: ContextManager,
    private val promptManager: PromptManager,
    private val llmProvider: LlmProvider,
    private val memoryServices: MemoryServices,
    private val knowledgeService: KnowledgeService,
    private val vectorService: VectorService,
    private val workflowEngine: WorkflowEngine,
    private val agentRegistry: AgentRegistry,
    private val agentPlanner: Planner,
    private val agentRouter: AgentRouter,
    private val agentExecuter: AgentExecuter,
    private val taskGraphExecuter: TaskGraphExecuter
) {

    private val tag = "MAIN_PIPELINE"

    suspend fun run(inputQuery: String = "Hii There what is the full form of COMPUTER"): PipelineOutput {
        Log.d(tag, "==================================================")
        Log.d(tag, "Starting Agent Runtime Pipeline for query: $inputQuery")

        // 1. Session Setup
        val session = sessionManager.startSession()
        Log.d(tag, "Session started: ${session.sessionId}")

        // Save User Turn to Short-term Memory
        val userTurn = ConversationTurn(
            sessionId = session.sessionId,
            role = ConversationTurn.ConversationRole.USER,
            content = inputQuery
        )
        memoryServices.addTurn(userTurn)
        // 2. Context Assembly (using ContextManager + MemoryServices + Knowledge facts)
        val contextPackage: ContextPackage = contextManager.refreshAndBuildContextWithDummyUserPref(
            sessionId = session.sessionId,
            query = inputQuery
        )
        val shortTermContext: List<ConversationTurn> = memoryServices.getRecentConversation(sessionId = session.sessionId)
        Log.d(tag, "Short-term context: $shortTermContext")
        contextPackage.recentHistory = shortTermContext
        Log.d(tag, "Context package built. History size: ${contextPackage.recentHistory.size}, Memories: ${contextPackage.relevantMemories.size}")

        // 3. Prompt Compilation
        val compiledPrompt = promptManager.compile(
            context = contextPackage,
            userMessage = inputQuery
        )
        Log.d(tag, "Compiled Prompt:\n$compiledPrompt")

        // 4. LLM Service Execution
        var llmResponseText: String? = null
        var usedModel: String? = null
        var latency: String? = null
        try {
            if (llmProvider.isAvailable()) {
                Log.d(tag, "LLM Provider is available (${llmProvider.id}). Requesting generation...")
                val llmRequest = LlmRequest.fromPrompt(
                    prompt = inputQuery,
                    systemPrompt = compiledPrompt,
                    metadata = mapOf("sessionId" to session.sessionId)
                )
                val response = llmProvider.generate(llmRequest)
                llmResponseText = response.text
                usedModel = response.model
                latency = response.latencyMs.toString()
                Log.d(tag, "LLM Generation Successful: $llmResponseText")

                // Record Assistant Turn in Short-term Memory
                memoryServices.addTurn(
                    ConversationTurn(
                        sessionId = session.sessionId,
                        role = ConversationTurn.ConversationRole.ASSISTANT,
                        content = llmResponseText
                    )
                )
            } else {
                Log.w(tag, "LLM Provider (${llmProvider.id}) is NOT available (Check API Key).")
            }
        } catch (e: Exception) {
            Log.e(tag, "LLM Execution failed: ${e.message}", e)
        }

        // 5. Agent Task Planning & Execution
        GetAllAgentsToRegister.getAllAgentsToRegister().forEach {
            agentRegistry.register(it)
        }

        val taskGraph = agentPlanner.plan(
            request = PlanningRequest(
                requestId = UUID.randomUUID().toString(),
                request = inputQuery,
                context = contextPackage
            )
        )

        val taskGraphSize: Int = taskGraph.tasks.size
        val executionRes: AgentResult = if (taskGraphSize == 1) {
            val task: AgentTask = taskGraph.tasks.values.first()
            val routeResult = agentRouter.route(task)
            agentExecuter.execute(agent = routeResult.agent, task = task)
        } else {
            taskGraphExecuter.execute(graph = taskGraph).taskResult.values.first()
        }

        Log.d(tag, "Agent Execution Result: $executionRes")
        Log.d(tag, "==================================================")

        return PipelineOutput(
            sessionId = session.sessionId,
            userQuery = inputQuery,
            compiledPrompt = compiledPrompt,
            llmResponseText = llmResponseText,
            executionResult = executionRes,
            usedModel = usedModel,
            latency = latency
        )
    }
}

object GetAllAgentsToRegister {
    fun getAllAgentsToRegister(): List<Agent> {
        return listOf(
            MessageAgent(),
            CalendarAgent(),
            ReminderAgent()
        )
    }
}