package com.mruraza.airuntime

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.lifecycleScope
import com.mruraza.airuntime.ui.theme.AiRuntimeTheme
import com.mruraza.llm_adapter.contract.LlmProvider
import com.mruraza.llm_adapter.contract.LlmRequest
import com.mruraza.runtime_core.engine.AgentRuntimeEngine
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject


@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var agentRuntimeEngine: AgentRuntimeEngine

    @Inject
    lateinit var llmProvider: LlmProvider

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

//        lifecycleScope.launch {
//            agentRuntimeEngine.run()
//        }
        testLlmConnection()
        enableEdgeToEdge()
        setContent {
            AiRuntimeTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Greeting(
                        name = "Android",
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }

    private fun testLlmConnection() {
        lifecycleScope.launch {
            val tag = "LLM_API_TEST"

            Log.d(tag, "================================")
            Log.d(tag, "Starting OpenRouter API test...")
            Log.d(tag, "Provider: ${llmProvider.id}")

            try {
                // Check API availability
                val available = llmProvider.isAvailable()

                Log.d(tag, "Provider available: $available")

                if (!available) {
                    Log.e(tag, "API provider is not configured. Check API key.")
                    return@launch
                }

                // Create a simple test request
                val request = LlmRequest.fromPrompt(
                    prompt = "hello Gang whatsup, tell me about yourself",
                    metadata = mapOf(
                        "source" to "MainActivity",
                        "purpose" to "connection_test"
                    )
                )

                Log.d(tag, "Sending prompt: hello")
                Log.d(tag, "Calling generate()...")

                // Make API request
                val response = llmProvider.generate(request)

                // Log response
                Log.d(tag, "========== API SUCCESS ==========")
                Log.d(tag, "Response: ${response.text}")
                Log.d(tag, "Model: ${response.model}")
                Log.d(tag, "Provider: ${response.providerId}")
                Log.d(tag, "Finish reason: ${response.finishReason}")
                Log.d(tag, "Latency: ${response.latencyMs} ms")

                response.usage?.let {
                    Log.d(tag, "Usage: $it")
                }

                Log.d(tag, "=================================")

            } catch (e: Exception) {
                Log.e(tag, "========== API FAILED ==========")
                Log.e(tag, "Error: ${e.message}", e)
                Log.e(tag, "================================")
            }
        }
    }
}

@Composable
fun Greeting(name: String, modifier: Modifier = Modifier) {
    Text(
        text = "Hello $name!",
        modifier = modifier
    )
}

@Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    AiRuntimeTheme {
        Greeting("Android")
    }
}