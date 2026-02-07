package com.example.guardiansentinels.service

import android.content.Intent
import android.util.Log
import com.example.guardiansentinels.network.ApiService
import com.example.guardiansentinels.network.RetrofitClient
import com.example.guardiansentinels.network.TokenRequestBody
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MyFirebaseMessagingService : FirebaseMessagingService() {

    private val apiService: ApiService by lazy {
        RetrofitClient.instance
    }

    companion object {
        private const val TAG = "MyFCMService"
        const val ACTION_GENERATE_SUMMARY = "com.example.guardiansentinels.ACTION_GENERATE_SUMMARY_NOW"
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        Log.d(TAG, "From: ${remoteMessage.from}")

        // Check if message contains data payload
        if (remoteMessage.data.isNotEmpty()) {
            Log.d(TAG, "Message data payload: ${remoteMessage.data}")
            
            val action = remoteMessage.data["action"]
            if (action == "GENERATE_SUMMARY_NOW") {
                Log.i(TAG, "Received generation request. Broadcasting intent...")
                triggerReportGeneration()
            }
        }
    }

    private fun triggerReportGeneration() {
        val intent = Intent(ACTION_GENERATE_SUMMARY)
        // We use sendBroadcast to notify the running ScreenCaptureService
        sendBroadcast(intent)
    }

    override fun onNewToken(token: String) {
        Log.d(TAG, "Refreshed token: $token")
        sendTokenToServer(token)
    }

    private fun sendTokenToServer(token: String) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val response = apiService.sendToken(TokenRequestBody(token))
                if (response.isSuccessful) {
                    Log.i(TAG, "Token sent to server successfully")
                } else {
                    Log.e(TAG, "Failed to send token to server: ${response.code()}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error sending token to server", e)
            }
        }
    }
}
