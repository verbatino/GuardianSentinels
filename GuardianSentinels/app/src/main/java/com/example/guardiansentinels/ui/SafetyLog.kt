package com.example.guardiansentinels.ui

data class SafetyLog(
    val timestamp: Long,
    val isHarmful: Boolean,
    val reason: String,
    val contextSnippet: String = ""
)
