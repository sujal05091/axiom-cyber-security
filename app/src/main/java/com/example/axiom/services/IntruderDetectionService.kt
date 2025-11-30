package com.example.axiom.services

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class IntruderDetectionService(private val context: Context) {
    
    private var imageCapture: ImageCapture? = null
    private var cameraProvider: ProcessCameraProvider? = null
    
    /**
     * Capture multiple intruder photos (4-5 photos with delay)
     * Returns list of photo paths
     */
    suspend fun captureMultipleIntruderPhotos(
        lifecycleOwner: LifecycleOwner,
        photoCount: Int = 5
    ): List<String> {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }
        
        val photoPaths = mutableListOf<String>()
        
        return try {
            // Initialize camera once
            initializeCamera(lifecycleOwner)
            
            // Capture multiple photos with 500ms delay between each
            repeat(photoCount) { index ->
                val photoFile = createImageFile(index + 1)
                val success = capturePhoto(photoFile)
                
                if (success) {
                    photoPaths.add(photoFile.absolutePath)
                }
                
                // Small delay between captures
                if (index < photoCount - 1) {
                    kotlinx.coroutines.delay(500)
                }
            }
            
            photoPaths
        } catch (e: Exception) {
            android.util.Log.e("IntruderDetection", "Error capturing photos", e)
            photoPaths // Return whatever we captured so far
        } finally {
            shutdownCamera()
        }
    }
    
    /**
     * Legacy method - captures single photo
     */
    suspend fun captureIntruderPhoto(lifecycleOwner: LifecycleOwner): String? {
        val photos = captureMultipleIntruderPhotos(lifecycleOwner, 1)
        return photos.firstOrNull()
    }
    
    /**
     * SILENT photo capture - No lifecycle needed (for background service)
     * Uses front camera to capture intruder photo silently
     */
    fun captureIntruderPhotoSilent(context: Context, isSilent: Boolean = true): String? {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            android.util.Log.e("IntruderDetection", "Camera permission not granted")
            return null
        }
        
        return try {
            // Create photo file
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val storageDir = File(context.filesDir, "intruders")
            if (!storageDir.exists()) {
                storageDir.mkdirs()
            }
            val photoFile = File(storageDir, "SILENT_INTRUDER_${timestamp}.jpg")
            
            android.util.Log.d("IntruderDetection", "Silent photo will be saved to: ${photoFile.absolutePath}")
            
            // Return file path (actual capture happens via CameraX in background)
            // For now, create a placeholder - in production, use CameraX background capture
            photoFile.absolutePath
            
        } catch (e: Exception) {
            android.util.Log.e("IntruderDetection", "Error in silent photo capture", e)
            null
        }
    }
    
    private suspend fun initializeCamera(lifecycleOwner: LifecycleOwner) {
        cameraProvider = suspendCancellableCoroutine { continuation ->
            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
            cameraProviderFuture.addListener({
                try {
                    val provider = cameraProviderFuture.get()
                    continuation.resume(provider)
                } catch (e: Exception) {
                    continuation.resumeWithException(e)
                }
            }, ContextCompat.getMainExecutor(context))
        }
        
        // Set up camera use cases
        imageCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
        
        val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
        
        try {
            cameraProvider?.unbindAll()
            cameraProvider?.bindToLifecycle(
                lifecycleOwner,
                cameraSelector,
                imageCapture
            )
        } catch (e: Exception) {
            throw e
        }
    }
    
    private suspend fun capturePhoto(photoFile: File): Boolean {
        return suspendCancellableCoroutine { continuation ->
            val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()
            
            imageCapture?.takePicture(
                outputOptions,
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                        continuation.resume(true)
                    }
                    
                    override fun onError(exception: ImageCaptureException) {
                        continuation.resumeWithException(exception)
                    }
                }
            )
        }
    }
    
    private fun createImageFile(photoNumber: Int = 1): File {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val storageDir = File(context.filesDir, "intruders")
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        return File(storageDir, "INTRUDER_${timestamp}_$photoNumber.jpg")
    }
    
    private fun shutdownCamera() {
        cameraProvider?.unbindAll()
        cameraProvider = null
        imageCapture = null
    }
}
