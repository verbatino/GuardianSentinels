package com.example.guardiansentinels.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.util.Log

class AccessibilityMonitorService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.let {
            if (it.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED ||
                it.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
                
                val text = it.text
                if (text.isNotEmpty()) {
                    Log.d("GuardianText", "Captured text: $text")
                    // TODO: Pass to Local Inference Manager
                }
            }
        }
    }

    override fun onInterrupt() {
        Log.e("GuardianText", "Accessibility Service Interrupted")
    }
}
