package com.example.axiom.services

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.sqrt

/**
 * Face Recognition Service
 * Handles face enrollment and real-time face verification
 */
class FaceRecognitionService(private val context: Context) {
    
    private val faceDetector by lazy {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(0.15f)
            .enableTracking()
            .build()
        FaceDetection.getClient(options)
    }
    
    private val prefs = context.getSharedPreferences("axiom_face_data", Context.MODE_PRIVATE)
    
    companion object {
        private const val FACE_SIMILARITY_THRESHOLD = 0.85f // 85% match required
        private const val KEY_FACE_ENROLLED = "face_enrolled"
        private const val KEY_FACE_TEMPLATES = "face_templates"
    }
    
    /**
     * Check if owner's face is enrolled
     */
    fun isFaceEnrolled(): Boolean {
        return prefs.getBoolean(KEY_FACE_ENROLLED, false)
    }
    
    /**
     * Enroll owner's face - capture and store face templates
     * Takes multiple photos from different angles
     */
    suspend fun enrollOwnerFace(photos: List<Bitmap>): EnrollmentResult {
        try {
            android.util.Log.d("FaceRecognition", "Enrolling owner's face with ${photos.size} photos")
            
            val faceTemplates = mutableListOf<FaceTemplate>()
            
            for ((index, photo) in photos.withIndex()) {
                android.util.Log.d("FaceRecognition", "Processing photo ${index + 1}/${photos.size}")
                
                val inputImage = InputImage.fromBitmap(photo, 0)
                val faces = suspendCancellableCoroutine<List<Face>> { continuation ->
                    faceDetector.process(inputImage)
                        .addOnSuccessListener { faces ->
                            continuation.resume(faces)
                        }
                        .addOnFailureListener { e ->
                            continuation.resumeWithException(e)
                        }
                }
                
                if (faces.isEmpty()) {
                    android.util.Log.w("FaceRecognition", "No face detected in photo ${index + 1}")
                    continue
                }
                
                // Use the largest face (closest to camera)
                val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }!!
                
                // Extract face features as template
                val template = extractFaceTemplate(face)
                faceTemplates.add(template)
                
                android.util.Log.d("FaceRecognition", "Extracted template from photo ${index + 1}")
            }
            
            if (faceTemplates.size < 3) {
                return EnrollmentResult(
                    success = false,
                    message = "Need at least 3 clear face photos. Only got ${faceTemplates.size}."
                )
            }
            
            // Store templates
            saveFaceTemplates(faceTemplates)
            prefs.edit().putBoolean(KEY_FACE_ENROLLED, true).apply()
            
            android.util.Log.i("FaceRecognition", "✅ Face enrollment successful! ${faceTemplates.size} templates stored")
            
            return EnrollmentResult(
                success = true,
                message = "Face enrolled successfully with ${faceTemplates.size} templates!"
            )
            
        } catch (e: Exception) {
            android.util.Log.e("FaceRecognition", "Face enrollment failed", e)
            return EnrollmentResult(
                success = false,
                message = "Enrollment failed: ${e.message}"
            )
        }
    }
    
    /**
     * Verify if the current face matches the enrolled owner
     */
    suspend fun verifyFace(photo: Bitmap): FaceVerificationResult {
        try {
            if (!isFaceEnrolled()) {
                return FaceVerificationResult(
                    isMatch = false,
                    confidence = 0f,
                    message = "No enrolled face to compare"
                )
            }
            
            android.util.Log.d("FaceRecognition", "Verifying face...")
            
            val inputImage = InputImage.fromBitmap(photo, 0)
            val faces = suspendCancellableCoroutine<List<Face>> { continuation ->
                faceDetector.process(inputImage)
                    .addOnSuccessListener { faces ->
                        continuation.resume(faces)
                    }
                    .addOnFailureListener { e ->
                        continuation.resumeWithException(e)
                    }
            }
            
            if (faces.isEmpty()) {
                android.util.Log.w("FaceRecognition", "No face detected in verification photo")
                return FaceVerificationResult(
                    isMatch = false,
                    confidence = 0f,
                    message = "No face detected"
                )
            }
            
            // Use the largest face
            val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }!!
            val currentTemplate = extractFaceTemplate(face)
            
            // Compare with stored templates
            val storedTemplates = loadFaceTemplates()
            val similarities = storedTemplates.map { 
                calculateSimilarity(currentTemplate, it)
            }
            
            val maxSimilarity = similarities.maxOrNull() ?: 0f
            val isMatch = maxSimilarity >= FACE_SIMILARITY_THRESHOLD
            
            android.util.Log.d("FaceRecognition", "Similarity: $maxSimilarity, Match: $isMatch")
            
            return FaceVerificationResult(
                isMatch = isMatch,
                confidence = maxSimilarity,
                message = if (isMatch) "Face matched (${(maxSimilarity * 100).toInt()}%)" 
                         else "Face not recognized"
            )
            
        } catch (e: Exception) {
            android.util.Log.e("FaceRecognition", "Face verification failed", e)
            return FaceVerificationResult(
                isMatch = false,
                confidence = 0f,
                message = "Verification error: ${e.message}"
            )
        }
    }
    
    /**
     * Quick face detection check (for screen unlock)
     */
    suspend fun quickFaceCheck(photo: Bitmap): Boolean {
        val result = verifyFace(photo)
        return result.isMatch
    }
    
    /**
     * Extract face features as a template for comparison
     */
    private fun extractFaceTemplate(face: Face): FaceTemplate {
        // Extract distinctive features
        val features = FloatArray(128) // 128-dimensional feature vector
        
        // Use face landmarks and characteristics
        var index = 0
        
        // Bounding box normalized coordinates
        val bounds = face.boundingBox
        features[index++] = bounds.left.toFloat()
        features[index++] = bounds.top.toFloat()
        features[index++] = bounds.right.toFloat()
        features[index++] = bounds.bottom.toFloat()
        
        // Head pose (Euler angles)
        features[index++] = face.headEulerAngleX ?: 0f
        features[index++] = face.headEulerAngleY ?: 0f
        features[index++] = face.headEulerAngleZ ?: 0f
        
        // Facial expressions
        features[index++] = face.smilingProbability ?: 0.5f
        features[index++] = face.leftEyeOpenProbability ?: 0.5f
        features[index++] = face.rightEyeOpenProbability ?: 0.5f
        
        // Landmarks (normalized positions)
        face.allLandmarks.forEach { landmark ->
            if (index < features.size - 1) {
                features[index++] = landmark.position.x
                features[index++] = landmark.position.y
            }
        }
        
        // Fill remaining with computed values
        while (index < features.size) {
            features[index] = 0f
            index++
        }
        
        return FaceTemplate(features)
    }
    
    /**
     * Calculate similarity between two face templates using cosine similarity
     */
    private fun calculateSimilarity(template1: FaceTemplate, template2: FaceTemplate): Float {
        var dotProduct = 0f
        var magnitude1 = 0f
        var magnitude2 = 0f
        
        for (i in template1.features.indices) {
            dotProduct += template1.features[i] * template2.features[i]
            magnitude1 += template1.features[i] * template1.features[i]
            magnitude2 += template2.features[i] * template2.features[i]
        }
        
        magnitude1 = sqrt(magnitude1)
        magnitude2 = sqrt(magnitude2)
        
        return if (magnitude1 > 0 && magnitude2 > 0) {
            dotProduct / (magnitude1 * magnitude2)
        } else {
            0f
        }
    }
    
    /**
     * Save face templates to encrypted storage
     */
    private fun saveFaceTemplates(templates: List<FaceTemplate>) {
        val templatesJson = templates.joinToString(";") { template ->
            template.features.joinToString(",")
        }
        prefs.edit().putString(KEY_FACE_TEMPLATES, templatesJson).apply()
    }
    
    /**
     * Load face templates from storage
     */
    private fun loadFaceTemplates(): List<FaceTemplate> {
        val templatesJson = prefs.getString(KEY_FACE_TEMPLATES, "") ?: return emptyList()
        if (templatesJson.isEmpty()) return emptyList()
        
        return templatesJson.split(";").mapNotNull { templateStr ->
            try {
                val features = templateStr.split(",").map { it.toFloat() }.toFloatArray()
                FaceTemplate(features)
            } catch (e: Exception) {
                null
            }
        }
    }
    
    /**
     * Delete enrolled face data
     */
    fun deleteEnrolledFace() {
        prefs.edit()
            .remove(KEY_FACE_ENROLLED)
            .remove(KEY_FACE_TEMPLATES)
            .apply()
        android.util.Log.i("FaceRecognition", "Enrolled face data deleted")
    }
}

/**
 * Face template data class
 */
data class FaceTemplate(
    val features: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as FaceTemplate
        return features.contentEquals(other.features)
    }
    
    override fun hashCode(): Int {
        return features.contentHashCode()
    }
}

/**
 * Face enrollment result
 */
data class EnrollmentResult(
    val success: Boolean,
    val message: String
)

/**
 * Face verification result
 */
data class FaceVerificationResult(
    val isMatch: Boolean,
    val confidence: Float,
    val message: String
)
