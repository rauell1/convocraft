package com.convocraft.app.ai

import com.convocraft.app.data.model.AttachmentItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class WebSearchResult(
    val title: String,
    val url: String,
    val snippet: String,
)

/**
 * Fetches web pages for link-based context and performs lightweight live web searches
 * without requiring any third-party search API keys.
 */
class WebContextFetcher {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(4, 3, TimeUnit.MINUTES))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        private const val MAX_HTML_BYTES = 512 * 1024
        private const val MAX_EXTRACTED_CHARS = 6_000
        private const val MIN_DIRECT_TEXT_CHARS = 120
    }

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.isNotBlank()) { "Enter a valid URL." }
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val uri = try {
            URI(withScheme)
        } catch (_: Exception) {
            throw IllegalArgumentException("That doesn't look like a valid URL.")
        }
        val scheme = uri.scheme?.lowercase()
        require(scheme == "http" || scheme == "https") { "Only http and https links are supported." }
        val host = uri.host?.lowercase()?.trim().orEmpty()
        require(host.isNotBlank() && host.contains('.')) { "Enter a full website address (for example, example.com)." }
        require(!isPrivateOrLocalHost(host)) { "Local or private network addresses cannot be crawled." }
        return uri.toASCIIString()
    }

    suspend fun crawlUrl(rawUrl: String): AttachmentItem.WebLinkAttachment = withContext(Dispatchers.IO) {
        val normalizedUrl = normalizeUrl(rawUrl)
        val uri = URI(normalizedUrl)
        val host = uri.host.orEmpty().removePrefix("www.")

        var title = ""
        var extracted = ""

        // 1. Direct HTML fetch (fast and private).
        val directHtml = fetchText(normalizedUrl)
        if (!directHtml.isNullOrBlank()) {
            title = extractTitle(directHtml)
            val metaDesc = extractMetaDescription(directHtml)
            val bodyText = htmlToReadableText(directHtml)
            extracted = buildString {
                if (metaDesc.isNotBlank()) {
                    append(metaDesc)
                    append("\n\n")
                }
                append(bodyText)
            }.trim().take(MAX_EXTRACTED_CHARS)
        }

        // 2. Fallback for JS-rendered pages if direct HTML yielded very little readable text.
        if (extracted.length < MIN_DIRECT_TEXT_CHARS) {
            val readerText = fetchText("https://r.jina.ai/$normalizedUrl", accept = "text/plain")
            if (!readerText.isNullOrBlank()) {
                val cleaned = normalizeWhitespace(readerText).take(MAX_EXTRACTED_CHARS)
                if (cleaned.length > extracted.length) {
                    if (title.isBlank()) {
                        title = cleaned.lineSequence()
                            .firstOrNull { it.startsWith("Title:", ignoreCase = true) }
                            ?.substringAfter(':')
                            ?.trim()
                            .orEmpty()
                    }
                    extracted = cleaned
                }
            }
        }

        if (extracted.isBlank()) {
            error("Couldn't extract readable content from $host. The site may block automated requests.")
        }

        val displayTitle = title.ifBlank { host }.take(80)
        AttachmentItem.WebLinkAttachment(
            displayName = displayTitle,
            url = normalizedUrl,
            host = host,
            extractedText = extracted,
        )
    }

    suspend fun searchWeb(query: String, maxResults: Int = 5): List<WebSearchResult> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim().take(200)
        if (cleanQuery.isBlank()) return@withContext emptyList()

        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val url = "https://html.duckduckgo.com/html/?q=$encoded"
        val html = fetchText(url) ?: return@withContext emptyList()
        parseDuckDuckGoHtml(html, maxResults)
    }

    private fun fetchText(url: String, accept: String = "text/html,application/xhtml+xml,text/plain;q=0.9"): String? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", accept)
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body ?: return null
                val bytes = body.byteStream().use { input ->
                    val buffer = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0
                    while (total < MAX_HTML_BYTES) {
                        val read = input.read(buffer, 0, minOf(buffer.size, MAX_HTML_BYTES - total))
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        total += read
                    }
                    out.toByteArray()
                }
                String(bytes, Charsets.UTF_8)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseDuckDuckGoHtml(html: String, maxResults: Int): List<WebSearchResult> {
        val results = mutableListOf<WebSearchResult>()
        val linkRegex = Regex(
            """<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>([\s\S]*?)</a>""",
            RegexOption.IGNORE_CASE,
        )
        val snippetRegex = Regex(
            """<(?:a|div|span)[^>]*class="[^"]*result__snippet[^"]*"[^>]*>([\s\S]*?)</(?:a|div|span)>""",
            RegexOption.IGNORE_CASE,
        )

        val links = linkRegex.findAll(html).toList()
        val snippets = snippetRegex.findAll(html).toList()

        for (i in links.indices) {
            if (results.size >= maxResults) break
            val rawHref = decodeHtmlEntities(links[i].groupValues[1])
            val resolvedUrl = resolveDuckDuckGoRedirect(rawHref)
            val title = normalizeWhitespace(stripTags(links[i].groupValues[2]))
            val snippet = snippets.getOrNull(i)?.groupValues?.getOrNull(1)
                ?.let { normalizeWhitespace(stripTags(it)) }
                .orEmpty()

            if (title.isNotBlank() && resolvedUrl.startsWith("http")) {
                results += WebSearchResult(
                    title = title.take(140),
                    url = resolvedUrl,
                    snippet = snippet.take(300),
                )
            }
        }
        return results
    }

    private fun resolveDuckDuckGoRedirect(href: String): String {
        val uddgIndex = href.indexOf("uddg=")
        if (uddgIndex >= 0) {
            val encoded = href.substring(uddgIndex + 5).substringBefore('&')
            return try {
                java.net.URLDecoder.decode(encoded, "UTF-8")
            } catch (_: Exception) {
                href
            }
        }
        return if (href.startsWith("//")) "https:$href" else href
    }

    private fun extractTitle(html: String): String {
        val match = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE).find(html)
        return match?.groupValues?.getOrNull(1)?.let { normalizeWhitespace(decodeHtmlEntities(it)) }.orEmpty()
    }

    private fun extractMetaDescription(html: String): String {
        val match = Regex(
            """<meta[^>]+name=["']description["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        ).find(html) ?: Regex(
            """<meta[^>]+content=["']([^"']+)["'][^>]+name=["']description["']""",
            RegexOption.IGNORE_CASE,
        ).find(html)
        return match?.groupValues?.getOrNull(1)?.let { normalizeWhitespace(decodeHtmlEntities(it)) }.orEmpty()
    }

    private fun htmlToReadableText(html: String): String {
        var cleaned = html
            .replace(Regex("""<!--[\s\S]*?-->"""), " ")
            .replace(Regex("""<script\b[^>]*>[\s\S]*?</script>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<style\b[^>]*>[\s\S]*?</style>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<noscript\b[^>]*>[\s\S]*?</noscript>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<svg\b[^>]*>[\s\S]*?</svg>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<(?:nav|footer)\b[^>]*>[\s\S]*?</(?:nav|footer)>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<(?:br|p|div|li|tr|h[1-6]|section|article)\b[^>]*>""", RegexOption.IGNORE_CASE), "\n")
        cleaned = stripTags(cleaned)
        return normalizeWhitespace(cleaned)
    }

    private fun stripTags(input: String): String {
        return decodeHtmlEntities(input.replace(Regex("""<[^>]+>"""), " "))
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("""&#(\d+);""")) { m ->
                m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: ""
            }
    }

    private fun normalizeWhitespace(input: String): String {
        return input
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex(""" *\n *"""), "\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    private fun isPrivateOrLocalHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) return true
        return try {
            val addr = InetAddress.getByName(host)
            addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress
        } catch (_: Exception) {
            false
        }
    }
}
