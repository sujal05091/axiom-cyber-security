package com.example.axiom

import android.content.Context
import android.util.Log
import com.example.axiom.services.PhishingDetectionService

/**
 * Simple test class to verify phishing detection
 * Can be called from MainActivity to test detection logic
 */
object TestPhishingDetection {
    
    fun runTests(context: Context) {
        val service = PhishingDetectionService(context)
        
        Log.d("TestPhishing", "=== STARTING PHISHING DETECTION TESTS ===")
        Log.d("TestPhishing", "Threshold: 50+ = Phishing, <50 = Safe")
        Log.d("TestPhishing", "")
        
        // === LEGITIMATE SITES (Should be SAFE - Whitelisted) ===
        Log.d("TestPhishing", "--- LEGITIMATE DOMAINS (WHITELISTED) ---")
        testUrl(service, "https://www.google.com", expectedScore = 0, testName = "Google (trusted)", shouldBeSafe = true)
        testUrl(service, "google.com", expectedScore = 0, testName = "Google without protocol", shouldBeSafe = true)
        testUrl(service, "https://amazon.in", expectedScore = 0, testName = "Amazon India", shouldBeSafe = true)
        testUrl(service, "facebook.com", expectedScore = 0, testName = "Facebook", shouldBeSafe = true)
        testUrl(service, "youtube.com", expectedScore = 0, testName = "YouTube", shouldBeSafe = true)
        testUrl(service, "paytm.com", expectedScore = 0, testName = "Paytm", shouldBeSafe = true)
        testUrl(service, "flipkart.com", expectedScore = 0, testName = "Flipkart", shouldBeSafe = true)
        Log.d("TestPhishing", "")
        
        // === PHISHING LINKS (All should trigger alerts) ===
        Log.d("TestPhishing", "--- PHISHING LINKS (DANGEROUS) ---")
        
        // URL Shorteners (Score: 50, IS phishing - destination unknown)
        testUrl(service, "https://bit.ly/test123", expectedScore = 50, testName = "⚠️ bit.ly shortener (PHISHING)")
        testUrl(service, "http://tinyurl.com/abc", expectedScore = 55, testName = "⚠️ tinyurl shortener (PHISHING)")
        
        // Suspicious TLDs (Score: 55+, IS phishing - free scam domains)
        testUrl(service, "https://verify-account.tk", expectedScore = 55, testName = "⚠️ Suspicious .tk domain (PHISHING)")
        testUrl(service, "https://banking-alert.ml", expectedScore = 55, testName = "⚠️ Suspicious .ml domain (PHISHING)")
        testUrl(service, "https://secure-login.ga", expectedScore = 55, testName = "⚠️ Suspicious .ga domain (PHISHING)")
        
        // IP Address (Score: 60+, IS phishing - hiding identity)
        testUrl(service, "http://192.168.1.1/amaz0n-login", expectedScore = 65, testName = "⚠️ IP Address URL (PHISHING)")
        
        // Typosquatting (Score: 50+, IS phishing - brand impersonation)
        testUrl(service, "https://amaz0n.com", expectedScore = 50, testName = "⚠️ Typosquatting: amaz0n (PHISHING)")
        testUrl(service, "https://g00gle.com", expectedScore = 50, testName = "⚠️ Typosquatting: g00gle (PHISHING)")
        
        // Combined threats (Score: 100+, CRITICAL)
        testUrl(service, "http://faceb00k.tk", expectedScore = 100, testName = "🚨 CRITICAL: Typosquatting + Suspicious TLD")
        
        Log.d("TestPhishing", "")
        Log.d("TestPhishing", "=== ALL TESTS COMPLETE ===")
    }
    
    private fun testUrl(
        service: PhishingDetectionService,
        url: String,
        expectedScore: Int,
        testName: String,
        shouldBeSafe: Boolean = false
    ) {
        Log.d("TestPhishing", "\n--- Testing: $testName ---")
        Log.d("TestPhishing", "URL: $url")
        
        val result = service.analyzeLink(url)
        
        Log.d("TestPhishing", "Score: ${result.score} (Expected: ~$expectedScore)")
        Log.d("TestPhishing", "Is Phishing: ${result.isPhishing}")
        Log.d("TestPhishing", "Severity: ${result.severity}")
        Log.d("TestPhishing", "Threats (${result.threats.size}):")
        result.threats.forEach { threat ->
            Log.d("TestPhishing", "  - $threat")
        }
        
        val passed = if (shouldBeSafe) {
            result.score < 50 && !result.isPhishing
        } else {
            result.score >= 50 && result.isPhishing
        }
        
        Log.d("TestPhishing", "Result: ${if (passed) "✅ PASS" else "❌ FAIL"}")
    }
}
