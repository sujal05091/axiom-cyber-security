package com.example.axiom.services

import android.content.Context
import android.util.Log
import android.util.Patterns
import com.example.axiom.data.SeverityLevel
import com.example.axiom.data.ThreatLog
import com.example.axiom.data.ThreatType
import java.net.URL

class PhishingDetectionService(private val context: Context) {
    
    // Known phishing indicators
    private val suspiciousKeywords = listOf(
        "urgent", "verify", "suspended", "unusual activity", "confirm identity",
        "update payment", "account locked", "verify account", "click here now",
        "limited time", "expire", "unauthorized", "security alert", "prize",
        "winner", "claim now", "refund", "tax", "won", "congratulations"
    )
    
    private val urlShorteners = listOf(
        "bit.ly", "tinyurl.com", "goo.gl", "t.co", "ow.ly", "is.gd"
    )
    
    private val suspiciousTLDs = listOf(
        ".tk", ".ml", ".ga", ".cf", ".gq"
    )
    
    // Whitelist of trusted legitimate domains
    private val trustedDomains = listOf(
        // Popular services
        "google.com", "youtube.com", "gmail.com", "google.co.in",
        "facebook.com", "instagram.com", "whatsapp.com", "fb.com",
        "amazon.com", "amazon.in", "flipkart.com", "myntra.com",
        "twitter.com", "x.com", "linkedin.com",
        "microsoft.com", "office.com", "outlook.com", "live.com",
        "apple.com", "icloud.com",
        "github.com", "stackoverflow.com", "reddit.com",
        // Indian services
        "paytm.com", "phonepe.com", "gpay.com",
        "irctc.co.in", "makemytrip.com", "goibibo.com",
        "swiggy.com", "zomato.com", "blinkit.com",
        "hotstar.com", "netflix.com", "primevideo.com",
        // Government
        "gov.in", "nic.in", "india.gov.in",
        // Banks (major ones)
        "sbi.co.in", "hdfcbank.com", "icicibank.com",
        // Educational
        "edu", ".edu", ".ac.in"
    )
    
    fun analyzeLink(url: String): PhishingResult {
        Log.d("PhishingDetection", "Analyzing URL: $url")
        
        // Normalize URL - add protocol if missing
        val normalizedUrl = if (!url.startsWith("http://") && !url.startsWith("https://")) {
            "http://$url"
        } else {
            url
        }
        
        // CHECK WHITELIST FIRST - if domain is trusted, return safe immediately
        if (isTrustedDomain(normalizedUrl)) {
            Log.d("PhishingDetection", "WHITELISTED - Trusted domain detected")
            return PhishingResult(
                isPhishing = false,
                score = 0,
                threats = emptyList(),
                severity = SeverityLevel.LOW,
                recommendation = "Trusted domain - appears safe"
            )
        }
        
        val score = calculatePhishingScore(normalizedUrl)
        val isPhishing = score >= 50 // Raised threshold from 40 to 50 to reduce false positives
        val threats = mutableListOf<String>()
        
        Log.d("PhishingDetection", "Score: $score, isPhishing: $isPhishing")
        
        // Check for URL shorteners
        if (isUrlShortener(normalizedUrl)) {
            threats.add("URL shortener detected - destination unknown")
            Log.d("PhishingDetection", "URL shortener detected")
        }
        
        // Check for suspicious domains
        if (hasSuspiciousDomain(normalizedUrl)) {
            threats.add("Suspicious domain extension (.tk, .ml, .ga, etc.)")
            Log.d("PhishingDetection", "Suspicious domain detected")
        }
        
        // Check for IP address instead of domain
        if (isIPAddress(normalizedUrl)) {
            threats.add("Direct IP address used instead of domain name")
            Log.d("PhishingDetection", "IP address detected")
        }
        
        // Check for HTTP (not HTTPS)
        if (normalizedUrl.startsWith("http://") && !normalizedUrl.startsWith("https://")) {
            threats.add("Insecure connection (HTTP instead of HTTPS)")
            Log.d("PhishingDetection", "HTTP detected")
        }
        
        // Check for typosquatting
        if (hasTyposquatting(normalizedUrl)) {
            threats.add("Possible typosquatting - impersonating known brand")
            Log.d("PhishingDetection", "Typosquatting detected")
        }
        
        // Check for suspicious characters
        if (hasSuspiciousCharacters(normalizedUrl)) {
            threats.add("Contains suspicious characters or encoding")
            Log.d("PhishingDetection", "Suspicious characters detected")
        }
        
        val severity = when {
            score >= 80 -> SeverityLevel.CRITICAL
            score >= 65 -> SeverityLevel.HIGH
            score >= 50 -> SeverityLevel.MEDIUM
            else -> SeverityLevel.LOW
        }
        
        Log.d("PhishingDetection", "Final - Score: $score, Threats: ${threats.size}, Severity: $severity")
        
        return PhishingResult(
            isPhishing = isPhishing,
            score = score,
            threats = threats,
            severity = severity,
            recommendation = if (isPhishing) "DO NOT CLICK - Likely phishing attempt" 
                           else "Link appears relatively safe, but exercise caution"
        )
    }
    
    fun analyzeMessage(message: String): MessageThreatAnalysis {
        var suspicionScore = 0
        val foundKeywords = mutableListOf<String>()
        
        val lowerMessage = message.lowercase()
        
        // Check for phishing keywords
        suspiciousKeywords.forEach { keyword ->
            if (lowerMessage.contains(keyword.lowercase())) {
                suspicionScore += 10
                foundKeywords.add(keyword)
            }
        }
        
        // Check for URLs in message
        val urls = extractUrls(message)
        val urlAnalysis = urls.map { analyzeLink(it) }
        
        if (urlAnalysis.any { it.isPhishing }) {
            suspicionScore += 50
        }
        
        // Check for urgency indicators
        if (lowerMessage.contains("immediate") || lowerMessage.contains("urgent") ||
            lowerMessage.contains("now") || lowerMessage.contains("asap")) {
            suspicionScore += 15
        }
        
        // Check for monetary requests
        if (lowerMessage.contains("$") || lowerMessage.contains("payment") ||
            lowerMessage.contains("bank") || lowerMessage.contains("credit card")) {
            suspicionScore += 20
        }
        
        val isPhishing = suspicionScore >= 50 // Raised threshold to reduce false positives
        
        return MessageThreatAnalysis(
            isPhishing = isPhishing,
            score = suspicionScore,
            foundKeywords = foundKeywords,
            urls = urls,
            urlAnalysis = urlAnalysis,
            severity = when {
                suspicionScore >= 80 -> SeverityLevel.CRITICAL
                suspicionScore >= 65 -> SeverityLevel.HIGH
                suspicionScore >= 50 -> SeverityLevel.MEDIUM
                else -> SeverityLevel.LOW
            }
        )
    }
    
    private fun calculatePhishingScore(url: String): Int {
        var score = 0
        val lowerUrl = url.lowercase()
        
        Log.d("PhishingDetection", "Calculating score for: $url")
        
        // URL Shorteners - HIGH RISK (destination unknown, commonly used in phishing)
        if (isUrlShortener(url)) {
            score += 50
            Log.d("PhishingDetection", "  +50 for URL shortener (total: $score)")
        }
        
        // Suspicious TLDs - VERY HIGH RISK (free domains, commonly used in scams)
        if (hasSuspiciousDomain(url)) {
            score += 55
            Log.d("PhishingDetection", "  +55 for suspicious domain (total: $score)")
        }
        
        // IP Address instead of domain - CRITICAL RISK (hiding identity)
        if (isIPAddress(url)) {
            score += 60
            Log.d("PhishingDetection", "  +60 for IP address (total: $score)")
        }
        
        // HTTP instead of HTTPS - LOW RISK for non-financial sites
        if (!lowerUrl.startsWith("https://")) {
            score += 5
            Log.d("PhishingDetection", "  +5 for HTTP (total: $score)")
        }
        
        // Suspicious characters - MEDIUM RISK
        if (hasSuspiciousCharacters(url)) {
            score += 20
            Log.d("PhishingDetection", "  +20 for suspicious chars (total: $score)")
        }
        
        // Multiple subdomains - LOW RISK (many legit sites use subdomains)
        if (hasMultipleSubdomains(url)) {
            score += 5
            Log.d("PhishingDetection", "  +5 for multiple subdomains (total: $score)")
        }
        
        // Check for typosquatting (common brand misspellings) - CRITICAL RISK
        if (hasTyposquatting(url)) {
            score += 50
            Log.d("PhishingDetection", "  +50 for typosquatting (total: $score)")
        }
        
        Log.d("PhishingDetection", "Final score: $score")
        return score.coerceAtMost(100)
    }
    
    private fun isUrlShortener(url: String): Boolean {
        return try {
            val host = URL(url).host.lowercase()
            urlShorteners.any { host.contains(it) }
        } catch (e: Exception) {
            urlShorteners.any { url.lowercase().contains(it) }
        }
    }
    
    private fun hasSuspiciousDomain(url: String): Boolean {
        return try {
            val host = URL(url).host.lowercase()
            suspiciousTLDs.any { host.endsWith(it) || host.contains(it) }
        } catch (e: Exception) {
            suspiciousTLDs.any { url.lowercase().contains(it) }
        }
    }
    
    private fun isIPAddress(url: String): Boolean {
        return try {
            val host = URL(url).host
            // Check if host is an IP address (contains digits and dots)
            val ipPattern = """\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}""".toRegex()
            ipPattern.matches(host) || Patterns.IP_ADDRESS.matcher(host).matches()
        } catch (e: Exception) {
            // Fallback: check if URL contains IP-like pattern
            val ipPattern = """\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}""".toRegex()
            ipPattern.containsMatchIn(url)
        }
    }
    
    private fun hasSuspiciousCharacters(url: String): Boolean {
        // Check for @ symbol, excessive hyphens, or Unicode characters
        return url.contains("@") || url.count { it == '-' } > 4 || 
               url.any { it.code > 127 }
    }
    
    private fun hasMultipleSubdomains(url: String): Boolean {
        return try {
            val host = URL(url).host
            host.count { it == '.' } > 2
        } catch (e: Exception) {
            false
        }
    }
    
    private fun isTrustedDomain(url: String): Boolean {
        return try {
            val host = URL(url).host.lowercase()
            // Check if host matches or ends with any trusted domain
            trustedDomains.any { trusted ->
                host == trusted || host.endsWith(".$trusted")
            }
        } catch (e: Exception) {
            // Fallback: check if URL contains trusted domain
            val lowerUrl = url.lowercase()
            trustedDomains.any { lowerUrl.contains(it) }
        }
    }
    
    private fun hasTyposquatting(url: String): Boolean {
        val lowerUrl = url.lowercase()
        val commonBrands = listOf(
            "google" to listOf("g00gle", "gooogle", "googl", "gogle"),
            "amazon" to listOf("amaz0n", "amazom", "arnaz0n", "amzon"),
            "facebook" to listOf("faceb00k", "facebok", "facbook"),
            "paypal" to listOf("paypa1", "paypai", "paypa", "paypall"),
            "microsoft" to listOf("micros0ft", "micro5oft", "microsft"),
            "whatsapp" to listOf("whatsap", "whatapp", "whatspp"),
            "instagram" to listOf("instagra", "instgram", "instaram")
        )
        
        return commonBrands.any { (_, typos) ->
            typos.any { lowerUrl.contains(it) }
        }
    }
    
    private fun extractUrls(text: String): List<String> {
        val urls = mutableListOf<String>()
        
        // Use Android's WEB_URL pattern (detects URLs with or without protocol)
        val matcher = Patterns.WEB_URL.matcher(text)
        while (matcher.find()) {
            matcher.group()?.let { urls.add(it) }
        }
        
        // Also detect short links without protocol using custom regex
        val shortLinkRegex = Regex("""\b(?:[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?\.)+[a-zA-Z]{2,}(?:/[^\s]*)?\b""")
        shortLinkRegex.findAll(text).forEach { match ->
            val url = match.value
            // Avoid duplicates and filter out email addresses
            if (!urls.contains(url) && !url.contains("@") && url.contains(".")) {
                urls.add(url)
            }
        }
        
        return urls.distinct()
    }
}

data class PhishingResult(
    val isPhishing: Boolean,
    val score: Int,
    val threats: List<String>,
    val severity: SeverityLevel,
    val recommendation: String
)

data class MessageThreatAnalysis(
    val isPhishing: Boolean,
    val score: Int,
    val foundKeywords: List<String>,
    val urls: List<String>,
    val urlAnalysis: List<PhishingResult>,
    val severity: SeverityLevel
)
