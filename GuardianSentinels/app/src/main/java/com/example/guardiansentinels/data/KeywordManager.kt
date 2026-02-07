package com.example.guardiansentinels.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.google.firebase.ktx.Firebase
import com.google.firebase.remoteconfig.ktx.remoteConfig
import com.google.firebase.remoteconfig.ktx.remoteConfigSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray

object KeywordManager {

    private const val TAG = "KeywordManager"
    private const val KEY_RISKY_KEYWORDS = "risky_keywords"
    private const val PREFS_NAME = "guardian_prefs"
    private const val LOCAL_KEYWORDS_KEY = "local_risky_keywords"

    private val remoteConfig = Firebase.remoteConfig
    private lateinit var sharedPreferences: SharedPreferences
    @Volatile private var firestoreKeywords: Set<String> = emptySet() // Używamy @Volatile do synchronizacji między wątkami

    // Domyślna, wbudowana lista, na wypadek gdyby zdalne pobieranie zawiodło
    private val defaultKeywords = setOf(
        "rewolwer", "revolver", "rifle", "assault rifle", "knife", "gun", "cannon", "bow",
        "handgun", "pistol", "shotgun", "sword", "blood", "gore", "violence",
        "attack", "fight", "kill", "murder",
        "maillot", "bikini", "nude", "naked", "underwear", "lingerie", "erotic",
        "drugs", "cocaine", "heroin", "marijuana", "amphetamine", "lsd",
        "self-harm", "suicide", "cutting",
        "hate speech",
        "military uniform", "prison"
    )

    fun initialize(context: Context) {
        sharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        
        val configSettings = remoteConfigSettings {
            minimumFetchIntervalInSeconds = 3600 // Pobieraj nowe wartości co godzinę
        }
        remoteConfig.setConfigSettingsAsync(configSettings)

        // Ustawienie wartości domyślnych dla Remote Config
        val remoteDefaults = mapOf(
            KEY_RISKY_KEYWORDS to JSONArray(defaultKeywords).toString()
        )
        remoteConfig.setDefaultsAsync(remoteDefaults)
        
        // Od razu pobierz najnowsze wartości
        fetchRemoteKeywords()

        // Start listening to Firestore sync
        FirestoreManager.listenForGlobalConfig { newKeywords ->
            firestoreKeywords = newKeywords.toSet()
            Log.i(TAG, "Updated local keyword definition from Firestore. Total: ${getKeywords().size}")
        }

        // Ensure defaults are in cloud if missing
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            FirestoreManager.uploadKeywordsIfMissing(defaultKeywords.toList())
        }
    }

    private fun fetchRemoteKeywords() {
        remoteConfig.fetchAndActivate()
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val updated = task.result
                    Log.i(TAG, "Remote Config params updated: $updated")
                } else {
                    Log.w(TAG, "Remote Config fetch failed.")
                }
            }
    }

    fun getLocalKeywords(): Set<String> {
        return sharedPreferences.getStringSet(LOCAL_KEYWORDS_KEY, emptySet()) ?: emptySet()
    }

    fun addLocalKeyword(keyword: String) {
        val keywords = getLocalKeywords().toMutableSet()
        keywords.add(keyword.lowercase())
        sharedPreferences.edit().putStringSet(LOCAL_KEYWORDS_KEY, keywords).apply()
        Log.i(TAG, "Added local keyword: $keyword")
    }

    fun removeLocalKeyword(keyword: String) {
        val keywords = getLocalKeywords().toMutableSet()
        keywords.remove(keyword.lowercase())
        sharedPreferences.edit().putStringSet(LOCAL_KEYWORDS_KEY, keywords).apply()
        Log.i(TAG, "Removed local keyword: $keyword")
    }

    fun getRemoteKeywords(): Set<String> {
        val jsonString = remoteConfig.getString(KEY_RISKY_KEYWORDS)
        return try {
            val jsonArray = JSONArray(jsonString)
            (0 until jsonArray.length()).map { jsonArray.getString(it) }.toSet()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse keywords from Remote Config, returning defaults.", e)
            defaultKeywords
        }
    }

    // Główna funkcja, która łączy oba źródła
    fun getKeywords(): Set<String> {
        val remote = getRemoteKeywords()
        val local = getLocalKeywords()
        return remote + local + firestoreKeywords // Zwraca połączony zbiór
    }
}
