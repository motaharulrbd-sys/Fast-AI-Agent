package ai.antigem.fastai.data.search

import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SearchResult(
    val title: String,
    val url: String,
    val snippet: String
)

class WebSearchService(
    // Tight timeouts on purpose: ChatRepository runs this search SEQUENTIALLY
    // before calling Gemini, so a slow DuckDuckGo response stalls the first
    // reply token by the full timeout (was 15s + 15s = up to 30s of dead
    // loading). Search grounding is a nice-to-have — if it cannot answer in
    // ~5s, skip it and let Gemini reply without grounding instead of making
    // the user wait. A failed/timed-out search already falls through to a
    // plain Gemini call in ChatRepository.
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()
) {
    private val gson = Gson()

    suspend fun search(query: String): Result<List<SearchResult>> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext Result.success(emptyList())

        try {
            val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
            val url = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Android; FastAI-Assistant/1.0)")
                .get()
                .build()

            val response = client.newCall(request).execute()
            val body = response.body?.string().orEmpty()

            if (!response.isSuccessful) {
                return@withContext Result.failure(Exception("Search failed with HTTP ${response.code}"))
            }

            val results = mutableListOf<SearchResult>()
            val json = gson.fromJson(body, JsonObject::class.java)

            // 1. Abstract / Instant answer
            val abstractText = json.get("AbstractText")?.asString.orEmpty()
            val abstractUrl = json.get("AbstractURL")?.asString.orEmpty()
            val heading = json.get("Heading")?.asString.orEmpty()
            if (abstractText.isNotBlank() && abstractUrl.isNotBlank()) {
                results.add(
                    SearchResult(
                        title = if (heading.isNotBlank()) heading else "Overview: $cleanQuery",
                        url = abstractUrl,
                        snippet = abstractText
                    )
                )
            }

            // 2. Related Topics
            val relatedTopics = json.getAsJsonArray("RelatedTopics")
            if (relatedTopics != null) {
                for (elem in relatedTopics) {
                    if (elem.isJsonObject) {
                        val topicObj = elem.asJsonObject
                        val text = topicObj.get("Text")?.asString.orEmpty()
                        val topicUrl = topicObj.get("FirstURL")?.asString.orEmpty()
                        if (text.isNotBlank() && topicUrl.isNotBlank()) {
                            val title = text.substringBefore(" - ").take(60)
                            results.add(SearchResult(title = title, url = topicUrl, snippet = text))
                        }
                    }
                    if (results.size >= 5) break
                }
            }

            // Fallback: If DDG has no instant answer, produce structured search link
            if (results.isEmpty()) {
                results.add(
                    SearchResult(
                        title = "Search Results for '$cleanQuery'",
                        url = "https://duckduckgo.com/?q=$encoded",
                        snippet = "Web search executed for query '$cleanQuery'. Live grounding retrieved 0 direct instant cards; sources provided via DuckDuckGo."
                    )
                )
            }

            Result.success(results)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
