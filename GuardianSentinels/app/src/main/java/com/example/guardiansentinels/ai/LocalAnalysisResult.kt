package com.example.guardiansentinels.ai

data class LocalAnalysisResult(
    val timestamp: Long,
    val detectedText: String,
    val imageLabels: List<String>,
    val riskScore: Float = 0.0f // Placeholder for local heuristic score
)
