package com.example.guardiansentinels.ai

import android.util.Log
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CloudReasoningManager(private val apiKey: String) {

    private val generativeModel = GenerativeModel(
        modelName = "gemini-3-flash-preview",
        apiKey = apiKey
    )

    // Existing function for single event analysis (can be deprecated later or kept for specific alerts)
    suspend fun analyzeContent(imageBytes: ByteArray): SafetyVerdict = withContext(Dispatchers.IO) {
        // ... (implementation remains the same for now)
        SafetyVerdict(false, "This function is pending update.", false)
    }

    /**
     * New function to summarize a batch of activity logs.
     * It takes a list of local analysis results and asks the AI for a summary.
     */
    suspend fun summarizeActivity(activityLog: List<LocalAnalysisResult>): String = withContext(Dispatchers.IO) {
        if (activityLog.isEmpty()) {
            return@withContext "No activity was recorded in this period."
        }

        // Convert the structured log data into a plain text format for the AI.
        val formattedLog = activityLog.joinToString(separator = "\n---\n") { result ->
            val timestamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(result.timestamp))
            "Time: $timestamp\nRisk Detected: ${if (result.riskScore > 0) "Yes" else "No"}\nContent: ${result.detectedText.trim()}"
        }

        val prompt = "$SUMMARY_PROMPT\n--- ACTIVITY LOG ---\n$formattedLog"
        Log.d(TAG, "[SUMMARY] Sending prompt to Gemini:\n$prompt")

        val inputContent = content { text(prompt) }

        try {
            val response = generativeModel.generateContent(inputContent)
            val summary = response.text ?: "Could not get a summary from the AI."
            Log.i(TAG, "[SUMMARY] Successfully received summary from Gemini:\n$summary")
            return@withContext summary
        } catch (e: Exception) {
            Log.e(TAG, "[SUMMARY] Gemini summary generation failed", e)
            return@withContext "Error: Failed to generate summary due to an API error."
        }
    }

    private fun parseVerdict(response: String): SafetyVerdict {
        val isHarmful = response.contains("VERDICT: HARMFUL", ignoreCase = true)
        return SafetyVerdict(isHarmful, response, isServerError = false)
    }

    data class SafetyVerdict(val isHarmful: Boolean, val reason: String, val isServerError: Boolean)

    companion object {
        private const val TAG = "CloudReasoningManager"

        // New, sophisticated prompt for generating summaries.
        private const val SUMMARY_PROMPT = """
            You are a Child Safety Guardian. Your task is to analyze a log of a child's phone activity and provide a concise, easy-to-understand summary for a parent. 
            The log contains screen text and image descriptions captured over a period of time. Each entry is marked with a timestamp and a preliminary risk assessment.

            Based on the provided activity log, do the following:
            1.  Briefly describe the general themes of the child's activity (e.g., "browsing social media," "watching gaming videos," "doing homework").
            2.  Explicitly highlight any activities that might be risky or concerning (e.g., exposure to violence, mature topics, online predators, unhealthy habits). Be specific.
            3.  If there are no risks, state that clearly.
            4.  Keep the summary short, informative, and written in a calm, non-alarming tone. Start with a general overview, then mention any points of concern.
        """
    }
}
