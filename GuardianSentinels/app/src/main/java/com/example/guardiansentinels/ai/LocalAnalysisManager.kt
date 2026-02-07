package com.example.guardiansentinels.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.concurrent.futures.await
import com.google.mlkit.common.MlKitException
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.imagedescription.ImageDescription
import com.google.mlkit.genai.imagedescription.ImageDescriber
import com.google.mlkit.genai.imagedescription.ImageDescriberOptions
import com.google.mlkit.genai.imagedescription.ImageDescriptionRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.example.guardiansentinels.data.KeywordManager
import kotlinx.coroutines.tasks.await

class LocalAnalysisManager(context: Context) {

    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private var imageDescriber: ImageDescriber? = null
    private val imageLabeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)

    init {
        try {
            val options = ImageDescriberOptions.builder(context).build()
            imageDescriber = ImageDescription.getClient(options)
            Log.i(TAG, "ImageDescriber client initialized.")
        } catch (e: MlKitException) {
            Log.e(TAG, "Failed to get ImageDescriber client. Visual analysis will be disabled.", e)
        }
    }

    suspend fun classifyEvent(bitmap: Bitmap): LocalAnalysisResult {
        var riskScore = 0.0f
        val collectedText = StringBuilder()
        val imageLabels = mutableListOf<String>()
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        val riskyKeywords = KeywordManager.getKeywords() // Pobieramy dynamiczną listę słów

        // 1. Analiza tekstu (OCR)
        try {
            val textResult = textRecognizer.process(inputImage).await()
            val ocrText = textResult.text
            if (ocrText.isNotBlank()) {
                collectedText.append("Screen Text: \"$ocrText\"\n")
            }
            val normalizedOcrText = ocrText.replace('\n', ' ').lowercase()
            for (keyword in riskyKeywords) {
                if (normalizedOcrText.contains(keyword)) {
                    Log.w(TAG, "!!! OCR Keyword Match Found: '$keyword' in text. !!!")
                    riskScore = 1.0f
                    imageLabels.add(keyword)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "ML Kit OCR failed", e)
        }

        // 2. Analiza wizualna - zrefaktoryzowana, czysta logika
        var visualAnalysisPerformed = false

        // Krok 2a: Spróbuj użyć zaawansowanego opisu obrazu (GenAI)
        if (imageDescriber != null) {
            val featureStatus = imageDescriber!!.checkFeatureStatus().await()
            if (featureStatus == FeatureStatus.AVAILABLE) {
                try {
                    val imageDescriptionRequest = ImageDescriptionRequest.builder(bitmap).build()
                    val descriptionResult = imageDescriber!!.runInference(imageDescriptionRequest).await()
                    val descriptionText = descriptionResult.description
                    if (descriptionText.isNotBlank()) {
                        collectedText.append("Image Description: \"$descriptionText\"")
                        imageLabels.add(descriptionText)
                    }
                    Log.d(TAG, "ML Kit Image Description generated: $descriptionText")
                    val normalizedDescription = descriptionText.lowercase()
                    for (keyword in riskyKeywords) {
                        if (normalizedDescription.contains(keyword)) {
                            Log.w(TAG, "!!! Image Description Keyword Match Found: '$keyword'. !!!")
                            riskScore = 1.0f
                            imageLabels.add(keyword)
                        }
                    }
                    visualAnalysisPerformed = true // Oznaczamy sukces
                } catch (e: Exception) {
                    Log.e(TAG, "Image Description inference failed unexpectedly.", e)
                }
            } else {
                Log.i(TAG, "Image Description not available (Status: $featureStatus). Will attempt fallback.")
            }
        }

        // Krok 2b: Jeśli zaawansowana analiza się nie powiodła, użyj prostego etykietowania
        if (!visualAnalysisPerformed) {
            Log.i(TAG, "Falling back to basic Image Labeling.")
            try {
                val labels = imageLabeler.process(inputImage).await()
                val labelTexts = labels.map { "${it.text} (${String.format("%.2f", it.confidence)})" }
                if (labelTexts.isNotEmpty()) {
                    collectedText.append("Image Labels: ${labelTexts.joinToString()}")
                    imageLabels.addAll(labels.map { it.text })
                }
                Log.d(TAG, "ML Kit Image Labeling completed: $labelTexts")
                for (label in labels) {
                    for (keyword in riskyKeywords) {
                        if (label.text.lowercase().contains(keyword)) {
                            Log.w(TAG, "!!! Image Label Keyword Match Found: '$keyword'. !!!")
                            riskScore = 1.0f
                            imageLabels.add(keyword)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Image Labeling failed.", e)
            }
        }

        return LocalAnalysisResult(System.currentTimeMillis(), collectedText.toString(), imageLabels.distinct(), riskScore)
    }

    fun close() {
        imageDescriber?.close()
        imageLabeler.close()
        textRecognizer.close() // Dodajemy zamknięcie textRecognizer dla spójności
        Log.i(TAG, "All ML Kit clients closed.")
    }

    companion object {
        private const val TAG = "LocalAnalysisManager"
    }
}
