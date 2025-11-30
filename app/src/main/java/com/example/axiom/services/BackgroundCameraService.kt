package com.example.axiom.services

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Background Camera Service
 * Captures photos silently in the background without requiring a preview or Activity
 * Uses Camera2 API for headless operation
 */
class BackgroundCameraService(private val context: Context) {
    
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var backgroundHandler: Handler? = null
    private var backgroundThread: HandlerThread? = null
    
    companion object {
        private const val TAG = "BackgroundCamera"
        private const val IMAGE_WIDTH = 1280
        private const val IMAGE_HEIGHT = 720
    }
    
    /**
     * Capture a single photo silently in the background
     * Returns the file path of the captured photo
     */
    suspend fun captureSilentPhoto(): String? {
        if (!checkCameraPermission()) {
            android.util.Log.e(TAG, "Camera permission not granted")
            return null
        }
        
        return try {
            startBackgroundThread()
            val photoFile = createPhotoFile()
            
            android.util.Log.d(TAG, "Starting silent photo capture...")
            
            // Open front camera
            val cameraId = getFrontCameraId()
            if (cameraId == null) {
                android.util.Log.e(TAG, "No front camera found")
                return null
            }
            
            openCamera(cameraId)
            
            // Ensure capture session is created before capturing
            if (captureSession == null) {
                // We need to create the session synchronously for this context
                createCaptureSessionSync()
                if (captureSession == null) {
                    android.util.Log.e(TAG, "Failed to create capture session")
                    return null
                }
            }
            
            // Wait a bit for camera to initialize
            kotlinx.coroutines.delay(500)
            
            // Capture photo
            val success = captureImage(photoFile)
            
            if (success) {
                android.util.Log.i(TAG, "✅ Silent photo captured: ${photoFile.absolutePath}")
                photoFile.absolutePath
            } else {
                android.util.Log.e(TAG, "Failed to capture photo")
                null
            }
            
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Error capturing silent photo", e)
            null
        } finally {
            cleanup()
        }
    }
    
    /**
     * Capture multiple photos silently
     */
    suspend fun captureMultipleSilentPhotos(count: Int = 3): List<String> {
        val photos = mutableListOf<String>()
        
        try {
            repeat(count) { index ->
                android.util.Log.d(TAG, "Capturing photo ${index + 1}/$count")
                val photoPath = captureSilentPhoto()
                if (photoPath != null) {
                    photos.add(photoPath)
                }
                
                // Small delay between captures
                if (index < count - 1) {
                    kotlinx.coroutines.delay(800)
                }
            }
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Error capturing multiple photos", e)
        }
        
        return photos
    }
    
    @SuppressLint("MissingPermission")
    private suspend fun openCamera(cameraId: String) = suspendCancellableCoroutine { continuation ->
        try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            
            cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    android.util.Log.d(TAG, "Camera opened successfully")
                    cameraDevice = camera
                    createCaptureSessionSync()
                    continuation.resume(Unit)
                }
                
                override fun onDisconnected(camera: CameraDevice) {
                    android.util.Log.w(TAG, "Camera disconnected")
                    camera.close()
                    cameraDevice = null
                    continuation.resumeWithException(Exception("Camera disconnected"))
                }
                
                override fun onError(camera: CameraDevice, error: Int) {
                    android.util.Log.e(TAG, "Camera error: $error")
                    camera.close()
                    cameraDevice = null
                    continuation.resumeWithException(Exception("Camera error: $error"))
                }
            }, backgroundHandler)
            
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Error opening camera", e)
            continuation.resumeWithException(e)
        }
    }
    
    private fun createCaptureSessionSync() {
        try {
            // Create ImageReader for capturing images
            imageReader = ImageReader.newInstance(
                IMAGE_WIDTH,
                IMAGE_HEIGHT,
                ImageFormat.JPEG,
                2
            )
            
            // Create dummy surface texture (camera needs a surface even for silent capture)
            val dummyTexture = SurfaceTexture(0)
            dummyTexture.setDefaultBufferSize(IMAGE_WIDTH, IMAGE_HEIGHT)
            val dummySurface = Surface(dummyTexture)
            
            val surfaces = listOf(
                imageReader!!.surface,
                dummySurface
            )
            
            cameraDevice?.createCaptureSession(
                surfaces,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        android.util.Log.d(TAG, "Capture session configured")
                        captureSession = session
                    }
                    
                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        android.util.Log.e(TAG, "Capture session configuration failed")
                    }
                },
                backgroundHandler
            )
            
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Error creating capture session", e)
        }
    }
    
    private suspend fun captureImage(photoFile: File): Boolean = suspendCancellableCoroutine { continuation ->
        try {
            // Wait for capture session to be ready
            if (captureSession == null) {
                android.util.Log.e(TAG, "Capture session not ready")
                continuation.resume(false)
                return@suspendCancellableCoroutine
            }
            
            val captureBuilder = cameraDevice?.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
            captureBuilder?.addTarget(imageReader!!.surface)
            
            // Set auto-focus and auto-exposure
            captureBuilder?.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            captureBuilder?.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            captureBuilder?.set(CaptureRequest.JPEG_ORIENTATION, 90) // Front camera usually needs 90 degree rotation
            
            // Set up image available listener
            imageReader?.setOnImageAvailableListener({ reader ->
                try {
                    val image = reader.acquireLatestImage()
                    if (image != null) {
                        val buffer = image.planes[0].buffer
                        val bytes = ByteArray(buffer.remaining())
                        buffer.get(bytes)
                        
                        // Save to file
                        FileOutputStream(photoFile).use { output ->
                            output.write(bytes)
                        }
                        
                        image.close()
                        android.util.Log.d(TAG, "Image saved to: ${photoFile.absolutePath}")
                        continuation.resume(true)
                    } else {
                        continuation.resume(false)
                    }
                } catch (e: Exception) {
                    android.util.Log.e(TAG, "Error processing image", e)
                    continuation.resumeWithException(e)
                }
            }, backgroundHandler)
            
            // Capture the image
            captureSession?.capture(
                captureBuilder!!.build(),
                object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        result: TotalCaptureResult
                    ) {
                        android.util.Log.d(TAG, "Capture completed")
                        // Don't resume here - wait for image available listener
                    }
                    
                    override fun onCaptureFailed(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        failure: CaptureFailure
                    ) {
                        android.util.Log.e(TAG, "Capture failed: ${failure.reason}")
                        continuation.resume(false)
                    }
                },
                backgroundHandler
            )
            
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Error capturing image", e)
            continuation.resumeWithException(e)
        }
    }
    
    private fun getFrontCameraId(): String? {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            for (cameraId in cameraManager.cameraIdList) {
                val characteristics = cameraManager.getCameraCharacteristics(cameraId)
                val facing = characteristics.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_FRONT) {
                    android.util.Log.d(TAG, "Found front camera: $cameraId")
                    return cameraId
                }
            }
            null
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Error finding front camera", e)
            null
        }
    }
    
    private fun createPhotoFile(): File {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val storageDir = File(context.filesDir, "intruders")
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        return File(storageDir, "INTRUDER_${timestamp}.jpg")
    }
    
    private fun checkCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }
    
    private fun startBackgroundThread() {
        if (backgroundThread == null) {
            backgroundThread = HandlerThread("BackgroundCamera").also { it.start() }
            backgroundHandler = Handler(backgroundThread!!.looper)
        }
    }
    
    private fun stopBackgroundThread() {
        backgroundThread?.quitSafely()
        try {
            backgroundThread?.join()
            backgroundThread = null
            backgroundHandler = null
        } catch (e: InterruptedException) {
            android.util.Log.e(TAG, "Error stopping background thread", e)
        }
    }
    
    private fun cleanup() {
        try {
            captureSession?.close()
            captureSession = null
            
            cameraDevice?.close()
            cameraDevice = null
            
            imageReader?.close()
            imageReader = null
            
            stopBackgroundThread()
            
            android.util.Log.d(TAG, "Camera cleanup completed")
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Error during cleanup", e)
        }
    }
}