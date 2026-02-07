package com.example.guardiansentinels.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import kotlinx.coroutines.tasks.await

object FirestoreManager {

    private const val TAG = "FirestoreManager"
    private const val COLLECTION_USERS = "users"
    private const val SUBCOLLECTION_SUMMARIES = "summaries"

    // Firebase instances are singletons and safe to hold in object scope
    // Suppressing StaticFieldLeak as we use the Application context implicitly via Firebase SDK
    @android.annotation.SuppressLint("StaticFieldLeak") 
    private val db = Firebase.firestore
    private val auth: FirebaseAuth = Firebase.auth

    // Gets the current User ID, signing in anonymously if needed.
    private suspend fun getUserId(): String? {
        // 1. Check if a user is already signed in
        if (auth.currentUser != null) {
            return auth.currentUser!!.uid
        }

        // 2. If not, sign in anonymously
        return try {
            val userCredential = auth.signInAnonymously().await()
            Log.i(TAG, "Signed in anonymously with UID: ${userCredential.user?.uid}")
            userCredential.user?.uid
        } catch (e: Exception) {
            Log.e(TAG, "Error signing in anonymously", e)
            null // Return null if sign-in fails
        }
    }

    suspend fun saveSummary(summary: String, detectedKeywords: List<String>, riskScore: Double) {
        val userId = getUserId()
        if (userId == null) {
            Log.e(TAG, "Cannot save summary due to missing user ID.")
            return
        }

        val summaryData = hashMapOf(
            "summaryText" to summary,
            "keywords" to detectedKeywords,
            "risk" to riskScore,
            "timestamp" to FieldValue.serverTimestamp() // Use server timestamp
        )

        try {
            // Save the summary in a subcollection for the user
            db.collection(COLLECTION_USERS)
                .document(userId)
                .collection(SUBCOLLECTION_SUMMARIES)
                .add(summaryData)
                .await()

            Log.i(TAG, "Summary successfully saved to Firestore for user: $userId")

            // Optional: Update a 'last_updated' field in the main user document
            val userUpdate = hashMapOf("last_updated" to FieldValue.serverTimestamp())
            db.collection(COLLECTION_USERS).document(userId).set(userUpdate, com.google.firebase.firestore.SetOptions.merge()).await()

        } catch (e: Exception) {
            Log.e(TAG, "Error saving summary to Firestore", e)
        }
    }

    // Listens for "GENERATE_SUMMARY_NOW" commands from the Web Dashboard
    fun listenForCommands(onTrigger: (String) -> Unit): com.google.firebase.firestore.ListenerRegistration {
        // Get current user ID synchronously (we're already signed in at this point)
        val currentUserId = auth.currentUser?.uid
        if (currentUserId == null) {
            Log.w(TAG, "Cannot listen for commands: No user signed in")
            // Return a dummy listener that does nothing
            return db.collection("commands").limit(0).addSnapshotListener { _, _ -> }
        }
        
        Log.i(TAG, "🎧 Starting command listener for UID: $currentUserId")
        Log.i(TAG, "📋 Filtering: status=pending, action=GENERATE_SUMMARY_NOW, targetUserId=$currentUserId")
        
        return db.collection("commands")
            .whereEqualTo("status", "pending")
            .whereEqualTo("action", "GENERATE_SUMMARY_NOW")
            // Removed targetUserId filter from query to avoid index requirement
            .addSnapshotListener { snapshots, e ->
                if (e != null) {
                    Log.w(TAG, "❌ Command listener failed", e)
                    return@addSnapshotListener
                }

                if (snapshots != null && !snapshots.isEmpty) {
                    Log.i(TAG, "✅ Found ${snapshots.size()} pending global commands")
                    for (doc in snapshots.documents) {
                        val targetUid = doc.getString("targetUserId")
                        
                        // Local filtering by UID
                        if (targetUid == currentUserId) {
                            Log.i(TAG, "📥 Command matched our UID! Processing: ${doc.id}")
                            onTrigger(doc.id)

                            // Mark as processing
                            doc.reference.update("status", "processing")
                                .addOnSuccessListener { Log.i(TAG, "✅ Marked as processing") }
                                .addOnFailureListener { Log.e(TAG, "❌ Failed to update status") }
                        } else {
                            Log.d(TAG, "⏭️ Ignoring command for another user: $targetUid")
                        }
                    }
                }
            }
    }

    suspend fun updateCommandWithResult(commandId: String, summary: String) {
        try {
            db.collection("commands").document(commandId)
                .update(
                    mapOf(
                        "status" to "completed",
                        "response" to summary,
                        "completedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Log.i(TAG, "Command $commandId updated with result.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update command $commandId", e)
        }
    }

    // Listens for global configuration changes (e.g. keywords)
    fun listenForGlobalConfig(onConfigUpdated: (List<String>) -> Unit): com.google.firebase.firestore.ListenerRegistration {
        return db.collection("config").document("global")
            .addSnapshotListener { snapshot, e ->
                if (e != null) {
                    Log.w(TAG, "Config listen failed.", e)
                    return@addSnapshotListener
                }

                if (snapshot != null && snapshot.exists()) {
                    @Suppress("UNCHECKED_CAST")
                    val keywords = snapshot.get("risky_keywords") as? List<String> ?: emptyList()
                    Log.i(TAG, "Received updated keywords from Firestore: $keywords")
                    onConfigUpdated(keywords)
                }
            }
            }


    suspend fun updateHeartbeat() {
        try {
            val userId = getUserId()
            // Updating a "status" document with the current timestamp
            // Using a fixed ID "connected_device" for simplicity in this demo
            val statusData = mapOf(
                "last_seen" to FieldValue.serverTimestamp(),
                "status" to "online",
                "userId" to userId,
                "device_name" to android.os.Build.MODEL
            )
            db.collection("status").document("connected_device")
                .set(statusData, com.google.firebase.firestore.SetOptions.merge()).await()
            Log.d(TAG, "Heartbeat sent for user: $userId")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send heartbeat", e)
        }
    }

    suspend fun uploadKeywordsIfMissing(defaultKeywords: List<String>) {
        try {
            val docRef = db.collection("config").document("global")
            val snapshot = docRef.get().await()

            // Logic: If doc missing OR list is empty OR list is significantly smaller than defaults (e.g. only has the 5 example words)
            // Then we merge our full default list.
            val shouldUpload = if (!snapshot.exists()) {
                true
            } else {
                @Suppress("UNCHECKED_CAST")
                val remoteList = snapshot.get("risky_keywords") as? List<String> ?: emptyList()
                remoteList.size < defaultKeywords.size // If remote has fewer words than local defaults, assume incomplete and merge.
            }
            
            if (shouldUpload) {
                Log.i(TAG, "Firestore config missing or incomplete. Merging local defaults.")
                // "arrayUnion" ensures we add our defaults without deleting existing custom ones
                docRef.update("risky_keywords", FieldValue.arrayUnion(*defaultKeywords.toTypedArray()))
                    .addOnFailureListener { e -> 
                        // If document didn't exist, update might fail, so set instead
                        docRef.set(mapOf("risky_keywords" to defaultKeywords), com.google.firebase.firestore.SetOptions.merge())
                    }
                    .await()
            } else {
                Log.i(TAG, "Firestore config exists and seems complete. Skipping initial upload.") 
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to check/upload initial keywords", e)
        }
    }
}
