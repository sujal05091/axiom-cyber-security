package com.example.axiom.services

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import com.example.axiom.data.SeverityLevel
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

class ImageAnalysisService(private val context: Context) {
    
    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    
    // High-risk keywords that indicate phishing
    private val criticalKeywords = listOf(
        "verify account", "suspended account", "account locked",
        "confirm identity", "update payment", "verify payment",
        "claim prize", "claim reward", "you won", "congratulations winner",
        "urgent action", "immediate action", "click here now",
        "enter pin", "enter otp", "enter password",
        "giveaway", "free iphone", "win iphone", "chance to win"
    )
    
    private val suspiciousKeywords = listOf(
        "verify", "urgent", "click here", "suspended", "locked",
        "password", "pin", "otp", "confirm", "payment",
        "claim", "prize", "winner", "congratulations", "refund",
        "bank", "credit card", "debit card", "expire", "limited time",
        "win", "free", "reward", "gift", "bonus"
    )
    
    // Normal words that appear in regular images - don't flag these alone
    private val normalWords = listOf(
        "photo", "image", "picture", "meme", "quote", "love", "family",
        "friend", "birthday", "happy", "smile", "selfie", "food", "celebration",
        "greetings", "wishes", "festival", "diwali", "deepavali", "congratulations",
        "thank", "thanks", "hello", "hi", "good morning", "good night", "weekend"
    )
    
    // Greeting card indicators - images with ONLY these are safe
    private val greetingIndicators = listOf(
        "happy birthday", "happy anniversary", "merry christmas", "happy new year",
        "happy diwali", "happy deepavali", "eid mubarak", "happy easter",
        "congratulations", "get well soon", "thank you", "good morning", "good night"
    )
    
    suspend fun analyzeImage(imageUri: Uri): ImageAnalysisResult {
        return try {
            val bitmap = MediaStore.Images.Media.getBitmap(
                context.contentResolver,
                imageUri
            )
            
            // Run both OCR analysis AND steganography detection
            val ocrResult = analyzeImageBitmap(bitmap)
            val stegoResult = detectSteganography(imageUri, bitmap)
            
            // Combine results
            combineAnalysisResults(ocrResult, stegoResult)
        } catch (e: Exception) {
            ImageAnalysisResult(
                isSuspicious = false,
                score = 0,
                detectedText = "",
                threats = listOf("Error analyzing image: ${e.message}"),
                severity = SeverityLevel.LOW
            )
        }
    }
    
    /**
     * Analyze a bitmap directly (used for notification icons)
     * Includes LSB and pixel pattern steganography detection (no EXIF/file size)
     */
    suspend fun analyzeBitmap(bitmap: Bitmap): ImageAnalysisResult {
        val ocrResult = analyzeImageBitmap(bitmap)
        
        // Run limited steganography detection (no URI available)
        var stegoScore = 0
        val stegoThreats = mutableListOf<String>()
        
        // Check LSB steganography
        if (detectLSBSteganography(bitmap)) {
            stegoScore += 50
            stegoThreats.add("🔴 LSB steganography detected - hidden data in pixel values")
            android.util.Log.d("Steganography", "LSB steganography detected in bitmap!")
        }
        
        // Check pixel pattern anomaly
        if (checkPixelPatternAnomaly(bitmap)) {
            stegoScore += 25
            stegoThreats.add("⚠️ Unusual pixel patterns detected")
            android.util.Log.d("Steganography", "Pixel pattern anomaly detected in bitmap")
        }
        
        // Combine results
        val combinedScore = ocrResult.score + stegoScore
        val combinedThreats = ocrResult.threats + stegoThreats
        
        return ImageAnalysisResult(
            isSuspicious = ocrResult.isSuspicious || stegoScore >= 40,
            score = combinedScore,
            detectedText = ocrResult.detectedText,
            threats = combinedThreats,
            severity = when {
                combinedScore >= 100 -> SeverityLevel.CRITICAL
                combinedScore >= 80 -> SeverityLevel.HIGH
                combinedScore >= 50 -> SeverityLevel.MEDIUM
                else -> SeverityLevel.LOW
            }
        )
    }
    
    suspend fun analyzeImageBitmap(bitmap: Bitmap): ImageAnalysisResult {
        return try {
            android.util.Log.d("ImageAnalysis", "=== ANALYZING IMAGE ===")
            android.util.Log.d("ImageAnalysis", "Image size: ${bitmap.width}x${bitmap.height}")
            
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            val visionText = textRecognizer.process(inputImage).await()
            
            val detectedText = visionText.text
            android.util.Log.d("ImageAnalysis", "Detected text length: ${detectedText.length}")
            android.util.Log.d("ImageAnalysis", "Detected text: $detectedText")
            
            var score = 0
            val threats = mutableListOf<String>()
            
            // If no text detected, it's likely a normal photo
            if (detectedText.isEmpty() || detectedText.trim().length < 10) {
                android.util.Log.d("ImageAnalysis", "No significant text detected (length: ${detectedText.trim().length})")
                return ImageAnalysisResult(
                    isSuspicious = false,
                    score = 0,
                    detectedText = detectedText,
                    threats = emptyList(),
                    severity = SeverityLevel.LOW
                )
            }
            
            val lowerText = detectedText.lowercase()
            
            // Check if this is just a greeting card/casual message
            if (isGreetingCard(lowerText)) {
                android.util.Log.d("ImageAnalysis", "Detected as greeting card/casual message - skipping phishing check")
                return ImageAnalysisResult(
                    isSuspicious = false,
                    score = 0,
                    detectedText = detectedText,
                    threats = emptyList(),
                    severity = SeverityLevel.LOW
                )
            }
            
            // Check for critical keyword phrases (very high score)
            criticalKeywords.forEach { phrase ->
                if (lowerText.contains(phrase)) {
                    score += 30
                    threats.add("CRITICAL: Phishing phrase detected: '$phrase'")
                    android.util.Log.d("ImageAnalysis", "  +30 for critical phrase: '$phrase' (total: $score)")
                }
            }
            
            // Check for suspicious keywords
            var keywordCount = 0
            suspiciousKeywords.forEach { keyword ->
                if (lowerText.contains(keyword)) {
                    keywordCount++
                    score += 10
                    threats.add("Suspicious keyword: '$keyword'")
                    android.util.Log.d("ImageAnalysis", "  +10 for keyword: '$keyword' (total: $score)")
                }
            }
            
            // Multiple suspicious keywords = likely phishing
            if (keywordCount >= 3) {
                score += 20
                threats.add("Multiple phishing keywords detected ($keywordCount)")
            }
            
            // Check for URLs in image (VERY HIGH RISK - any URL in image is suspicious)
            val urls = extractUrlsFromImage(detectedText)
            android.util.Log.d("ImageAnalysis", "Found ${urls.size} URLs: $urls")
            if (urls.isNotEmpty()) {
                score += 50  // Increased from 40 to 50 - URL in image = instant phishing threshold
                threats.add("URL detected in image - HIGH PHISHING RISK")
                android.util.Log.d("ImageAnalysis", "  +50 for URLs in image (total: $score)")
                
                // Check if URLs are phishing
                urls.forEach { url ->
                    if (isPhishingUrl(url)) {
                        score += 40  // Increased from 30 to 40
                        threats.add("PHISHING URL in image: $url")
                        android.util.Log.d("ImageAnalysis", "  +40 for phishing URL: $url (total: $score)")
                    }
                }
            }
            
            // Check for phone numbers (MEDIUM RISK)
            if (containsPhoneNumber(detectedText)) {
                score += 15
                threats.add("Phone number detected - potential scam")
            }
            
            // Check for QR code patterns (HIGH RISK if combined with text)
            if (looksLikeQRCode(bitmap) && detectedText.isNotEmpty()) {
                score += 25
                threats.add("QR code with suspicious text - VERIFY BEFORE SCANNING")
            }
            
            // Reduce score if contains normal/casual words (likely regular photo)
            val hasNormalContent = normalWords.any { lowerText.contains(it) }
            if (hasNormalContent && score < 50) {
                score = (score * 0.3).toInt() // Significantly reduce false positives
                android.util.Log.d("ImageAnalysis", "Normal content detected, reducing score to: $score")
            }
            
            // If only casual text and no URLs/phone numbers, likely safe
            if (hasNormalContent && urls.isEmpty() && !containsPhoneNumber(detectedText)) {
                score = 0
                android.util.Log.d("ImageAnalysis", "Only casual content, no suspicious elements - marking as safe")
            }
            
            val isSuspicious = score >= 50 // Match link detection threshold
            
            android.util.Log.d("ImageAnalysis", "=== FINAL RESULT ===")
            android.util.Log.d("ImageAnalysis", "Score: $score")
            android.util.Log.d("ImageAnalysis", "Is Suspicious: $isSuspicious")
            android.util.Log.d("ImageAnalysis", "Threats: ${threats.size}")
            threats.forEach { threat ->
                android.util.Log.d("ImageAnalysis", "  - $threat")
            }
            
            ImageAnalysisResult(
                isSuspicious = isSuspicious,
                score = score,
                detectedText = detectedText,
                threats = threats,
                severity = when {
                    score >= 80 -> SeverityLevel.CRITICAL
                    score >= 65 -> SeverityLevel.HIGH
                    score >= 50 -> SeverityLevel.MEDIUM
                    else -> SeverityLevel.LOW
                }
            )
        } catch (e: Exception) {
            ImageAnalysisResult(
                isSuspicious = false,
                score = 0,
                detectedText = "",
                threats = listOf("Analysis failed: ${e.message}"),
                severity = SeverityLevel.LOW
            )
        }
    }
    
    private fun extractUrlsFromImage(text: String): List<String> {
        val urls = mutableListOf<String>()
        
        // Detect URLs with protocol
        val urlsWithProtocol = Regex("""https?://[^\s]+""").findAll(text).map { it.value }.toList()
        urls.addAll(urlsWithProtocol)
        
        // Detect URLs without protocol (same as link detection)
        val urlsWithoutProtocol = Regex("""\b(?:[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?\.)+[a-zA-Z]{2,}(?:/[^\s]*)?\b""")
            .findAll(text)
            .map { it.value }
            .filter { url -> !url.contains("@") && url.contains(".") }
            .toList()
        urls.addAll(urlsWithoutProtocol)
        
        return urls.distinct()
    }
    
    private fun isPhishingUrl(url: String): Boolean {
        val lowerUrl = url.lowercase()
        
        // Check for URL shorteners
        val shorteners = listOf("bit.ly", "tinyurl.com", "goo.gl", "t.co", "ow.ly", "is.gd")
        if (shorteners.any { lowerUrl.contains(it) }) return true
        
        // Check for suspicious TLDs
        val suspiciousTLDs = listOf(".tk", ".ml", ".ga", ".cf", ".gq")
        if (suspiciousTLDs.any { lowerUrl.endsWith(it) || lowerUrl.contains(it) }) return true
        
        // Check for typosquatting
        val typos = listOf("g00gle", "amaz0n", "faceb00k", "paypa1", "whatsap")
        if (typos.any { lowerUrl.contains(it) }) return true
        
        // Check for IP addresses
        val ipPattern = """\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}""".toRegex()
        if (ipPattern.containsMatchIn(lowerUrl)) return true
        
        return false
    }
    
    private fun containsPhoneNumber(text: String): Boolean {
        val phonePattern = Regex("""(\+?\d{1,3}[-.\s]?)?\(?\d{3}\)?[-.\s]?\d{3}[-.\s]?\d{4}""")
        return phonePattern.containsMatchIn(text)
    }
    
    private fun looksLikeQRCode(bitmap: Bitmap): Boolean {
        // Basic QR code detection based on image characteristics
        // QR codes are typically square and have high contrast
        val width = bitmap.width
        val height = bitmap.height
        val aspectRatio = width.toFloat() / height.toFloat()
        
        // Check if roughly square (QR codes are square)
        return aspectRatio in 0.8f..1.2f && hasHighContrast(bitmap)
    }
    
    private fun hasHighContrast(bitmap: Bitmap): Boolean {
        // Sample pixels to check for high contrast (characteristic of QR codes)
        val sampleSize = 10
        var blackPixels = 0
        var whitePixels = 0
        
        for (x in 0 until bitmap.width step sampleSize) {
            for (y in 0 until bitmap.height step sampleSize) {
                if (x < bitmap.width && y < bitmap.height) {
                    val pixel = bitmap.getPixel(x, y)
                    val brightness = (
                        android.graphics.Color.red(pixel) +
                        android.graphics.Color.green(pixel) +
                        android.graphics.Color.blue(pixel)
                    ) / 3
                    
                    if (brightness < 100) blackPixels++
                    if (brightness > 200) whitePixels++
                }
            }
        }
        
        val totalSamples = blackPixels + whitePixels
        return totalSamples > 0 && (blackPixels.toFloat() / totalSamples > 0.3)
    }
    
    /**
     * Check if image is just a greeting card or casual message
     */
    private fun isGreetingCard(lowerText: String): Boolean {
        // Check for greeting indicators
        val hasGreeting = greetingIndicators.any { lowerText.contains(it) }
        
        // Check if text is short and only contains normal words
        val wordCount = lowerText.split("\\s+").size
        val normalWordCount = normalWords.count { lowerText.contains(it) }
        
        // If has greeting phrase OR mostly normal words with no suspicious keywords
        val isMostlyNormal = wordCount < 20 && normalWordCount >= 2
        val hasNoSuspicious = suspiciousKeywords.none { lowerText.contains(it) }
        
        return (hasGreeting || isMostlyNormal) && hasNoSuspicious
    }
    
    /**
     * STEGANOGRAPHY DETECTION - Detects hidden data in images
     */
    private suspend fun detectSteganography(imageUri: Uri, bitmap: Bitmap): SteganographyResult {
        android.util.Log.d("Steganography", "=== DETECTING STEGANOGRAPHY ===")
        var score = 0
        val threats = mutableListOf<String>()
        
        try {
            // 1. Check for appended files (file concatenation) - MOST IMPORTANT
            val appendedFileThreats = checkForAppendedData(imageUri)
            if (appendedFileThreats.isNotEmpty()) {
                score += 80  // Very high score - this is actual steganography
                threats.addAll(appendedFileThreats)
                android.util.Log.d("Steganography", "APPENDED FILE DETECTED: $appendedFileThreats")
            }
            
            // 2. Check EXIF metadata for hidden data
            val exifThreats = checkExifMetadata(imageUri)
            if (exifThreats.isNotEmpty()) {
                score += 40
                threats.addAll(exifThreats)
                android.util.Log.d("Steganography", "EXIF threats found: $exifThreats")
            }
            
            // 3. Detect LSB (Least Significant Bit) steganography
            if (detectLSBSteganography(bitmap)) {
                score += 50
                threats.add("🔴 LSB steganography detected - hidden data in pixel values")
                android.util.Log.d("Steganography", "LSB steganography detected!")
            }
            
            // 4. Check for unusual file size (possible hidden data)
            if (checkFileSizeAnomaly(imageUri, bitmap)) {
                score += 30
                threats.add("⚠️ Unusual file size - possible hidden data")
                android.util.Log.d("Steganography", "File size anomaly detected")
            }
            
            // 5. Check pixel distribution patterns
            if (checkPixelPatternAnomaly(bitmap)) {
                score += 25
                threats.add("⚠️ Unusual pixel patterns detected")
                android.util.Log.d("Steganography", "Pixel pattern anomaly detected")
            }
            
            android.util.Log.d("Steganography", "Steganography score: $score, threats: ${threats.size}")
            
        } catch (e: Exception) {
            android.util.Log.e("Steganography", "Error detecting steganography", e)
        }
        
        return SteganographyResult(
            hasSteganography = score >= 40,
            score = score,
            threats = threats
        )
    }
    
    /**
     * Check for appended files (file concatenation steganography)
     * This detects when files are merged by appending data after image end marker
     */
    private fun checkForAppendedData(imageUri: Uri): List<String> {
        val threats = mutableListOf<String>()
        
        try {
            val inputStream = context.contentResolver.openInputStream(imageUri)
            if (inputStream != null) {
                val bytes = inputStream.readBytes()
                inputStream.close()
                
                android.util.Log.d("Steganography", "File size: ${bytes.size} bytes")
                
                // Check for JPEG end marker (0xFF 0xD9)
                var jpegEndIndex = -1
                for (i in 0 until bytes.size - 1) {
                    if (bytes[i] == 0xFF.toByte() && bytes[i + 1] == 0xD9.toByte()) {
                        jpegEndIndex = i + 1
                        android.util.Log.d("Steganography", "JPEG end marker found at index: $jpegEndIndex")
                    }
                }
                
                // Check for PNG end marker (IEND chunk)
                var pngEndIndex = -1
                for (i in 0 until bytes.size - 8) {
                    if (bytes[i] == 0x49.toByte() && bytes[i + 1] == 0x45.toByte() &&
                        bytes[i + 2] == 0x4E.toByte() && bytes[i + 3] == 0x44.toByte()) {
                        pngEndIndex = i + 7 // IEND + 4 byte CRC
                        android.util.Log.d("Steganography", "PNG end marker found at index: $pngEndIndex")
                        break
                    }
                }
                
                val endMarkerIndex = maxOf(jpegEndIndex, pngEndIndex)
                
                // Check if there's significant data after the image end marker
                if (endMarkerIndex > 0 && endMarkerIndex < bytes.size - 100) {
                    val trailingBytes = bytes.size - endMarkerIndex - 1
                    android.util.Log.d("Steganography", "Found $trailingBytes bytes after image end marker!")
                    
                    // Extract trailing data preview
                    val trailingData = bytes.copyOfRange(endMarkerIndex + 1, minOf(endMarkerIndex + 101, bytes.size))
                    val preview = String(trailingData, Charsets.UTF_8).filter { it.isLetterOrDigit() || it.isWhitespace() }.take(50)
                    
                    android.util.Log.d("Steganography", "Trailing data preview: $preview")
                    
                    threats.add("🚨 FILE CONCATENATION DETECTED - $trailingBytes bytes appended after image")
                    
                    // Check if trailing data looks like text/URL
                    val trailingText = String(trailingData, Charsets.UTF_8)
                    if (trailingText.contains("http", ignoreCase = true) || 
                        trailingText.contains(".com", ignoreCase = true) ||
                        trailingText.contains(".tk", ignoreCase = true)) {
                        threats.add("🔴 HIDDEN URL FOUND in appended data")
                    }
                    
                    if (preview.isNotEmpty()) {
                        threats.add("Preview: $preview...")
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("Steganography", "Error checking for appended data", e)
        }
        
        return threats
    }
    
    /**
     * Check EXIF metadata for suspicious data
     */
    private fun checkExifMetadata(imageUri: Uri): List<String> {
        val threats = mutableListOf<String>()
        
        try {
            val inputStream = context.contentResolver.openInputStream(imageUri)
            if (inputStream != null) {
                val exif = androidx.exifinterface.media.ExifInterface(inputStream)
                
                // Check common EXIF fields for hidden URLs or suspicious data
                val suspiciousFields = listOf(
                    androidx.exifinterface.media.ExifInterface.TAG_USER_COMMENT,
                    androidx.exifinterface.media.ExifInterface.TAG_IMAGE_DESCRIPTION,
                    androidx.exifinterface.media.ExifInterface.TAG_MAKE,
                    androidx.exifinterface.media.ExifInterface.TAG_MODEL,
                    androidx.exifinterface.media.ExifInterface.TAG_SOFTWARE
                )
                
                suspiciousFields.forEach { tag ->
                    val value = exif.getAttribute(tag)
                    if (value != null && value.length > 50) {
                        // Check if contains URL
                        if (value.contains("http") || value.contains("bit.ly") || 
                            value.contains(".tk") || value.contains(".ml")) {
                            threats.add("🚨 Hidden URL in EXIF metadata: ${tag}")
                            android.util.Log.d("Steganography", "EXIF threat: $tag = $value")
                        }
                        // Check if contains suspicious base64-like data
                        else if (value.matches(Regex("^[A-Za-z0-9+/=]{50,}$"))) {
                            threats.add("⚠️ Suspicious encoded data in EXIF: ${tag}")
                        }
                    }
                }
                
                inputStream.close()
            }
        } catch (e: Exception) {
            android.util.Log.e("Steganography", "Error checking EXIF", e)
        }
        
        return threats
    }
    
    /**
     * Detect LSB (Least Significant Bit) steganography
     * Checks if least significant bits show unusual patterns
     */
    private fun detectLSBSteganography(bitmap: Bitmap): Boolean {
        try {
            // Sample pixels to check LSB patterns
            val width = bitmap.width
            val height = bitmap.height
            
            // Method 1: Chi-Square test for LSB randomness
            var evenRed = 0
            var oddRed = 0
            var evenGreen = 0
            var oddGreen = 0
            var evenBlue = 0
            var oddBlue = 0
            var totalSampled = 0
            
            // Sample every 8th pixel for performance
            for (x in 0 until width step 8) {
                for (y in 0 until height step 8) {
                    if (x < width && y < height) {
                        val pixel = bitmap.getPixel(x, y)
                        
                        val r = android.graphics.Color.red(pixel)
                        val g = android.graphics.Color.green(pixel)
                        val b = android.graphics.Color.blue(pixel)
                        
                        // Count even/odd LSBs
                        if ((r and 1) == 0) evenRed++ else oddRed++
                        if ((g and 1) == 0) evenGreen++ else oddGreen++
                        if ((b and 1) == 0) evenBlue++ else oddBlue++
                        
                        totalSampled++
                    }
                }
            }
            
            // Calculate deviation from 50/50 distribution
            // Natural images have ~50% even, 50% odd LSBs
            // Steganography creates imbalance
            val redRatio = kotlin.math.abs(evenRed.toFloat() / totalSampled - 0.5f)
            val greenRatio = kotlin.math.abs(evenGreen.toFloat() / totalSampled - 0.5f)
            val blueRatio = kotlin.math.abs(evenBlue.toFloat() / totalSampled - 0.5f)
            
            val avgDeviation = (redRatio + greenRatio + blueRatio) / 3.0f
            
            android.util.Log.d("Steganography", "LSB Distribution Analysis:")
            android.util.Log.d("Steganography", "  Red:   Even=$evenRed, Odd=$oddRed, Deviation=$redRatio")
            android.util.Log.d("Steganography", "  Green: Even=$evenGreen, Odd=$oddGreen, Deviation=$greenRatio")
            android.util.Log.d("Steganography", "  Blue:  Even=$evenBlue, Odd=$oddBlue, Deviation=$blueRatio")
            android.util.Log.d("Steganography", "  Average Deviation: $avgDeviation")
            
            // Method 2: Check for high-frequency changes in adjacent pixels
            var adjacentChanges = 0
            var adjacentChecks = 0
            
            for (x in 0 until width - 1 step 10) {
                for (y in 0 until height - 1 step 10) {
                    if (x + 1 < width && y + 1 < height) {
                        val pixel1 = bitmap.getPixel(x, y)
                        val pixel2 = bitmap.getPixel(x + 1, y)
                        
                        val r1 = android.graphics.Color.red(pixel1)
                        val r2 = android.graphics.Color.red(pixel2)
                        
                        // Check if LSB changes between adjacent pixels
                        if ((r1 and 1) != (r2 and 1)) {
                            adjacentChanges++
                        }
                        adjacentChecks++
                    }
                }
            }
            
            val changeRatio = if (adjacentChecks > 0) adjacentChanges.toFloat() / adjacentChecks else 0f
            android.util.Log.d("Steganography", "  Adjacent LSB changes: $changeRatio")
            
            // Detection criteria (made more strict to reduce false positives):
            // 1. Average deviation > 0.20 (significant imbalance) OR
            // 2. Adjacent change ratio > 0.65 (too much noise)
            val isDetected = avgDeviation > 0.20f || changeRatio > 0.65f
            
            if (isDetected) {
                android.util.Log.d("Steganography", "✓ LSB STEGANOGRAPHY DETECTED!")
            }
            
            return isDetected
            
        } catch (e: Exception) {
            android.util.Log.e("Steganography", "Error in LSB detection", e)
            return false
        }
    }
    
    /**
     * Check if file size is unusually large for image dimensions
     */
    private fun checkFileSizeAnomaly(imageUri: Uri, bitmap: Bitmap): Boolean {
        try {
            val fileDescriptor = context.contentResolver.openFileDescriptor(imageUri, "r")
            if (fileDescriptor != null) {
                val fileSize = fileDescriptor.statSize
                fileDescriptor.close()
                
                val pixels = bitmap.width * bitmap.height
                val expectedSize = pixels * 3 // Rough estimate: 3 bytes per pixel
                
                // If file is more than 3x expected size, suspicious
                val ratio = fileSize.toFloat() / expectedSize
                android.util.Log.d("Steganography", "File size ratio: $ratio (${fileSize}/${expectedSize})")
                
                return ratio > 3.0f
            }
        } catch (e: Exception) {
            android.util.Log.e("Steganography", "Error checking file size", e)
        }
        return false
    }
    
    /**
     * Check for unusual pixel distribution patterns
     */
    private fun checkPixelPatternAnomaly(bitmap: Bitmap): Boolean {
        try {
            // Sample colors and check for unnatural distribution
            val colorCounts = mutableMapOf<Int, Int>()
            var totalSampled = 0
            
            // Sample every 15th pixel
            for (x in 0 until bitmap.width step 15) {
                for (y in 0 until bitmap.height step 15) {
                    if (x < bitmap.width && y < bitmap.height) {
                        val pixel = bitmap.getPixel(x, y)
                        val simplifiedColor = (pixel and 0xF0F0F0) // Simplify color
                        colorCounts[simplifiedColor] = (colorCounts[simplifiedColor] ?: 0) + 1
                        totalSampled++
                    }
                }
            }
            
            // If too many unique colors (> 80% unique), might have hidden data
            val uniqueRatio = colorCounts.size.toFloat() / totalSampled
            android.util.Log.d("Steganography", "Color diversity: $uniqueRatio")
            
            return uniqueRatio > 0.8f
            
        } catch (e: Exception) {
            android.util.Log.e("Steganography", "Error in pixel pattern check", e)
            return false
        }
    }
    
    /**
     * Combine OCR and steganography results
     */
    private fun combineAnalysisResults(
        ocrResult: ImageAnalysisResult,
        stegoResult: SteganographyResult
    ): ImageAnalysisResult {
        val combinedScore = ocrResult.score + stegoResult.score
        val combinedThreats = ocrResult.threats + stegoResult.threats
        val isSuspicious = ocrResult.isSuspicious || stegoResult.hasSteganography
        
        return ImageAnalysisResult(
            isSuspicious = isSuspicious,
            score = combinedScore,
            detectedText = ocrResult.detectedText,
            threats = combinedThreats,
            severity = when {
                combinedScore >= 100 -> SeverityLevel.CRITICAL
                combinedScore >= 80 -> SeverityLevel.HIGH
                combinedScore >= 50 -> SeverityLevel.MEDIUM
                else -> SeverityLevel.LOW
            }
        )
    }
}

data class ImageAnalysisResult(
    val isSuspicious: Boolean,
    val score: Int,
    val detectedText: String,
    val threats: List<String>,
    val severity: SeverityLevel
)

data class SteganographyResult(
    val hasSteganography: Boolean,
    val score: Int,
    val threats: List<String>
)
