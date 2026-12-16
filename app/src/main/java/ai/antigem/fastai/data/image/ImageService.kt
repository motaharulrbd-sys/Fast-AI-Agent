package ai.antigem.fastai.data.image

import android.content.Context
import android.graphics.Bitmap
import ai.antigem.fastai.data.local.SecureStorage
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * v1.9 Image Studio providers.
 *
 * - Cloudflare Workers AI (default, free): `@cf/black-forest-labs/flux-2-klein-4b`
 *   does BOTH generation and editing. Free plan = 10,000 neurons/day
 *   (resets 00:00 UTC = 06:00 Bangladesh), roughly 80-95 images/day at
 *   1024px. FLUX.2 requires multipart/form-data even for text-only prompts;
 *   edit reference images must be smaller than 512x512.
 *   Fallback for generation only: `@cf/black-forest-labs/flux-1-schnell`
 *   (JSON body, prompt+steps only) if the klein model is unavailable.
 * - Pollinations (free): OpenAI-compatible API at gen.pollinations.ai.
 *   Generation `black-forest-labs/flux.1-schnell` (0.002 pollen/image),
 *   editing `black-forest-labs/flux.2-klein-4b` (0.005 pollen/image) —
 *   both `paid_only=false` in the public catalogue, so free Quest Pollen
 *   can pay for them. Quest Pollen is a one-off starter balance, not daily.
 * - OpenAI (paid): existing DALL-E 3 generation path kept; editing via
 *   `gpt-image-1` on /v1/images/edits. Needs account credit.
 *
 * Keys come from the same encrypted per-account [SecureStorage] slots as
 * every other provider. Cloudflare's Account ID is stored in the slot's
 * customBaseUrl field, its API token in apiKey. Image-only slots stay
 * isEnabled=false so they can never be picked as a chat model.
 */

enum class ImageProviderChoice(val providerName: String, val label: String, val hintBn: String) {
    CLOUDFLARE("Cloudflare", "Cloudflare (ফ্রি) ⭐", "প্রতিদিন ~৮০-৯৫টা ফ্রি ছবি, তৈরি + এডিট"),
    POLLINATIONS("Pollinations", "Pollinations (ফ্রি)", "Quest Pollen দিয়ে তৈরি + এডিট"),
    OPENAI("OpenAI", "OpenAI (পেইড)", "DALL-E 3 — credit লাগবে")
}

data class GeneratedImage(
    val bytes: ByteArray,
    val mimeType: String,
    val providerLabel: String,
    val modelLabel: String
)

class ImageStudioException(message: String, val needsKey: Boolean = false) : Exception(message)

/** Pure Bengali error mapping — unit-testable, never shows raw bodies. */
object ImageErrors {

    fun missingKey(choice: ImageProviderChoice): String = when (choice) {
        ImageProviderChoice.CLOUDFLARE ->
            "Cloudflare-এর Account ID আর API Token বসানো নেই। Settings → API Keys-এ " +
                "\"Image — Cloudflare (free)\" কার্ডে দুটোই বসাও (ফ্রি, কার্ড লাগে না)।"
        ImageProviderChoice.POLLINATIONS ->
            "Pollinations key বসানো নেই। Settings → API Keys-এ \"Image — Pollinations (free)\" " +
                "কার্ডে sk_ key বসাও।"
        ImageProviderChoice.OPENAI ->
            "OpenAI key বসানো নেই। Settings → API Keys-এ OpenAI key বসাও " +
                "(এটা পেইড — ফ্রি চাইলে Cloudflare বেছে নাও)।"
    }

    fun friendly(
        choice: ImageProviderChoice,
        httpCode: Int?,
        body: String?,
        error: Throwable? = null
    ): String {
        val raw = (body ?: error?.message ?: "").lowercase()
        val serverMsg = extractServerMessage(body)
        return when {
            error is java.net.UnknownHostException ||
                error is java.net.ConnectException ||
                error is java.net.SocketTimeoutException ||
                raw.contains("unable to resolve host") ||
                raw.contains("failed to connect") ||
                raw.contains("timeout") ->
                "ইন্টারনেট সংযোগ পাওয়া যাচ্ছে না। নেটওয়ার্ক চেক করে আবার চেষ্টা করো।"

            // Cloudflare daily neuron quota (HTTP 429, error 3036).
            choice == ImageProviderChoice.CLOUDFLARE &&
                (httpCode == 429 || raw.contains("3036") || raw.contains("neuron")) ->
                "আজকের Cloudflare ফ্রি লিমিট (১০,০০০ neurons) শেষ। " +
                    "বাংলাদেশ সময় সকাল ৬টায় (UTC 00:00) আবার রিসেট হবে। " +
                    "ততক্ষণ Pollinations দিয়ে চেষ্টা করতে পারো।"

            // Pollinations balance / Quest Pollen problems (HTTP 402).
            choice == ImageProviderChoice.POLLINATIONS &&
                (httpCode == 402 || raw.contains("insufficient_balance") ||
                    raw.contains("quest_pollen") || raw.contains("key_budget_exhausted") ||
                    raw.contains("payment_required")) ->
                "Pollinations Pollen শেষ / এই মডেলে Quest Pollen চলছে না। " +
                    "enter.pollinations.ai-তে Quests করে ফ্রি Pollen নাও, " +
                    "অথবা Cloudflare (প্রতিদিন ফ্রি) ব্যবহার করো।"

            choice == ImageProviderChoice.POLLINATIONS && httpCode == 429 ->
                "Pollinations এখন ব্যস্ত / একসাথে অনেক request হচ্ছে। একটু পরে আবার চেষ্টা করো।"

            choice == ImageProviderChoice.OPENAI &&
                (raw.contains("insufficient_quota") || raw.contains("billing")) ->
                "OpenAI অ্যাকাউন্টে credit নেই, তাই ছবি হচ্ছে না। " +
                    "ফ্রি চাইলে Cloudflare বেছে নাও — প্রতিদিন ফ্রি ছবি পাবে।"

            httpCode == 401 || raw.contains("invalid_api_key") ||
                raw.contains("incorrect api key") || raw.contains("unauthorized") ||
                raw.contains("invalid api token") || raw.contains("authentication error") ->
                when (choice) {
                    ImageProviderChoice.CLOUDFLARE ->
                        "Cloudflare Token ঠিক নেই / বাতিল হয়েছে। Settings → API Keys-এ সঠিক " +
                            "Account ID আর Token আবার বসাও। Token বানানোর সময় permission " +
                            "\"Account → Workers AI → Read\" দিতে হবে।"
                    ImageProviderChoice.POLLINATIONS ->
                        "Pollinations key ঠিক নেই। sk_ দিয়ে শুরু হওয়া secret key বসাও " +
                            "(pk_ key দিয়ে ছবি হবে না)। Settings → API Keys-এ আবার বসাও।"
                    ImageProviderChoice.OPENAI ->
                        "OpenAI key ঠিক নেই / বাতিল হয়েছে। Settings → API Keys-এ সঠিক key বসাও।"
                }

            httpCode == 403 ->
                when (choice) {
                    ImageProviderChoice.CLOUDFLARE ->
                        "Cloudflare অনুমতি দিচ্ছে না (403)। Account ID ঠিক আছে কিনা দেখো, আর Token-এ " +
                            "\"Account → Workers AI → Read\" permission আছে কিনা নিশ্চিত হও।"
                    else ->
                        "${choice.providerName} অনুমতি দিচ্ছে না (403)। Key ঠিক আছে কিনা " +
                            "Settings → API Keys-এ যাচাই করো।"
                }

            isModelUnavailable(httpCode, raw) ->
                "${choice.providerName}-এর এই ছবির মডেলটা এখন পাওয়া যাচ্ছে না " +
                    "(মডেল বন্ধ/বদলে গেছে হতে পারে)। অন্য provider বেছে নাও, " +
                    "বা অ্যাপ আপডেট করো।"

            httpCode == 400 ->
                "Request ঠিকমতো যায়নি (400)। Prompt বদলে আবার চেষ্টা করো।" +
                    if (serverMsg != null) " সার্ভার বলছে: $serverMsg" else ""

            httpCode == 429 ->
                "${choice.providerName}-এর লিমিট এখন শেষ। কিছুক্ষণ পরে আবার চেষ্টা করো।"

            httpCode != null && httpCode >= 500 ->
                "${choice.providerName} সার্ভারে সমস্যা হচ্ছে ($httpCode)। একটু পরে আবার চেষ্টা করো।"

            else ->
                "${choice.providerName} থেকে ছবি আসেনি। আবার চেষ্টা করো।" +
                    if (serverMsg != null) " সার্ভার বলছে: $serverMsg" else ""
        }
    }

    fun isModelUnavailable(httpCode: Int?, rawLower: String): Boolean =
        httpCode == 404 ||
            rawLower.contains("model_not_found") ||
            (rawLower.contains("model") && rawLower.contains("not found")) ||
            rawLower.contains("no such model") ||
            rawLower.contains("unknown model")

    /** Short human message out of a provider JSON error body, if any. */
    fun extractServerMessage(body: String?): String? {
        if (body.isNullOrBlank()) return null
        return try {
            val root = Gson().fromJson(body, JsonObject::class.java) ?: return null
            fun str(el: JsonElement?): String? =
                el?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
            val msg = when {
                root.has("error") && root.get("error").isJsonObject ->
                    str(root.getAsJsonObject("error").get("message"))
                root.has("errors") && root.get("errors").isJsonArray &&
                    root.getAsJsonArray("errors").size() > 0 ->
                    str(root.getAsJsonArray("errors")[0].asJsonObject.get("message"))
                else -> str(root.get("message")) ?: str(root.get("error"))
            }
            msg?.trim()?.take(160)
        } catch (_: Exception) {
            null
        }
    }
}

/** Pure response parsing — unit-testable. */
object ImageResponses {

    /**
     * Cloudflare may answer with raw image bytes or a JSON envelope whose
     * result carries base64 (`result.image`, or `result` itself as a string).
     * Returns image bytes, or null when the body is not an image payload.
     */
    fun cloudflareImageBytes(body: ByteArray, contentType: String?): ByteArray? {
        if (contentType?.startsWith("image/") == true && body.isNotEmpty()) return body
        val text = try {
            String(body, Charsets.UTF_8).trim()
        } catch (_: Exception) {
            return null
        }
        if (!text.startsWith("{")) {
            // Some models return a bare base64 string.
            return decodeBase64(text)
        }
        return try {
            val root = Gson().fromJson(text, JsonObject::class.java) ?: return null
            val result = root.get("result")
            val b64 = when {
                result != null && result.isJsonObject ->
                    result.asJsonObject.get("image")?.takeIf { it.isJsonPrimitive }?.asString
                result != null && result.isJsonPrimitive -> result.asString
                else -> root.get("image")?.takeIf { it.isJsonPrimitive }?.asString
            }
            b64?.let { decodeBase64(it) }
        } catch (_: Exception) {
            null
        }
    }

    /** OpenAI-compatible images response: (base64 bytes, url) — one may be null. */
    fun openAiCompatImage(json: String): Pair<ByteArray?, String?> {
        return try {
            val root = Gson().fromJson(json, JsonObject::class.java) ?: return null to null
            val data = root.getAsJsonArray("data") ?: return null to null
            if (data.size() == 0) return null to null
            val first = data[0].asJsonObject
            val b64 = first.get("b64_json")?.takeIf { it.isJsonPrimitive }?.asString
            val url = first.get("url")?.takeIf { it.isJsonPrimitive }?.asString
            (b64?.let { decodeBase64(it) }) to url?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null to null
        }
    }

    /** Pollinations /account/balance: a short balance label, if parseable. */
    fun pollinationsBalanceLabel(json: String): String? {
        return try {
            val root = Gson().fromJson(json, JsonObject::class.java) ?: return null
            fun num(obj: JsonObject, vararg keys: String): Double? {
                for (k in keys) {
                    val el = obj.get(k) ?: continue
                    if (el.isJsonPrimitive && el.asJsonPrimitive.isNumber) return el.asDouble
                    if (el.isJsonObject) {
                        num(el.asJsonObject, "balance", "amount", "pollen", "total")?.let { return it }
                    }
                }
                return null
            }
            val total = num(root, "balance", "pollen", "total", "totalBalance")
            val quest = num(root, "quest", "questPollen", "quest_balance")
            when {
                total != null && quest != null ->
                    "Pollen balance: ${trimNum(total)} (Quest: ${trimNum(quest)})"
                total != null -> "Pollen balance: ${trimNum(total)}"
                quest != null -> "Quest Pollen: ${trimNum(quest)}"
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun trimNum(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString()
        else String.format(java.util.Locale.US, "%.3f", v).trimEnd('0').trimEnd('.')

    fun decodeBase64(raw: String): ByteArray? {
        val clean = raw.trim()
            .substringAfter("base64,", raw.trim())
            .replace("\n", "").replace("\r", "").replace(" ", "")
        if (clean.length < 100) return null
        return try {
            java.util.Base64.getDecoder().decode(clean)
        } catch (_: Exception) {
            try {
                java.util.Base64.getMimeDecoder().decode(clean)
            } catch (_: Exception) {
                null
            }
        }
    }

    fun sniffMime(bytes: ByteArray): String = when {
        bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() -> "image/png"
        bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "image/jpeg"
        bytes.size >= 12 && String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "image/webp"
        else -> "image/png"
    }
}

class ImageService(context: Context) {

    private val secureStorage = SecureStorage(context)
    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    companion object {
        const val CF_KLEIN = "@cf/black-forest-labs/flux-2-klein-4b"
        const val CF_SCHNELL = "@cf/black-forest-labs/flux-1-schnell"
        const val POLLI_GEN_MODEL = "black-forest-labs/flux.1-schnell"
        const val POLLI_GEN_FALLBACK = "black-forest-labs/flux.2-klein-4b"
        const val POLLI_EDIT_MODEL = "black-forest-labs/flux.2-klein-4b"
        const val POLLI_EDIT_FALLBACK = "black-forest-labs/flux.1-kontext-pro"
    }

    fun hasKey(choice: ImageProviderChoice): Boolean = when (choice) {
        ImageProviderChoice.CLOUDFLARE -> {
            val cfg = secureStorage.getProviderConfig("Cloudflare")
            cfg != null && cfg.apiKey.isNotBlank() && cfg.customBaseUrl.isNotBlank()
        }
        ImageProviderChoice.POLLINATIONS ->
            secureStorage.getProviderConfig("Pollinations")?.apiKey?.isNotBlank() == true
        ImageProviderChoice.OPENAI ->
            secureStorage.getProviderConfig("OpenAI")?.apiKey?.isNotBlank() == true
    }

    suspend fun generate(
        choice: ImageProviderChoice,
        prompt: String,
        width: Int,
        height: Int
    ): Result<GeneratedImage> = withContext(Dispatchers.IO) {
        try {
            Result.success(
                when (choice) {
                    ImageProviderChoice.CLOUDFLARE -> cloudflare(prompt, width, height, editBitmap = null)
                    ImageProviderChoice.POLLINATIONS -> pollinationsGenerate(prompt, width, height)
                    ImageProviderChoice.OPENAI -> openAiGenerate(prompt, width, height)
                }
            )
        } catch (e: ImageStudioException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(ImageStudioException(ImageErrors.friendly(choice, null, null, e)))
        }
    }

    suspend fun edit(
        choice: ImageProviderChoice,
        prompt: String,
        source: Bitmap,
        width: Int,
        height: Int
    ): Result<GeneratedImage> = withContext(Dispatchers.IO) {
        try {
            Result.success(
                when (choice) {
                    ImageProviderChoice.CLOUDFLARE -> cloudflare(prompt, width, height, editBitmap = source)
                    ImageProviderChoice.POLLINATIONS -> pollinationsEdit(prompt, source, width, height)
                    ImageProviderChoice.OPENAI -> openAiEdit(prompt, source, width, height)
                }
            )
        } catch (e: ImageStudioException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(ImageStudioException(ImageErrors.friendly(choice, null, null, e)))
        }
    }

    // --- Cloudflare -------------------------------------------------------

    private fun cloudflareCredentials(): Pair<String, String> {
        val cfg = secureStorage.getProviderConfig("Cloudflare")
        val accountId = cfg?.customBaseUrl?.trim().orEmpty()
        val token = cfg?.apiKey?.trim().orEmpty()
        if (accountId.isBlank() || token.isBlank()) {
            throw ImageStudioException(
                ImageErrors.missingKey(ImageProviderChoice.CLOUDFLARE), needsKey = true
            )
        }
        return accountId to token
    }

    private fun cloudflare(
        prompt: String,
        width: Int,
        height: Int,
        editBitmap: Bitmap?
    ): GeneratedImage {
        val (accountId, token) = cloudflareCredentials()
        // Reference images must be <512x512; 480 keeps a safety margin.
        val refJpeg = editBitmap?.let { encodeJpeg(downscale(it, 480), quality = 88) }

        // Documented field is input_image_0..3; some live implementations
        // report plain input_image. Try documented first, retry once with
        // the other name on a field-shape 400 — never send both (unknown
        // fields are rejected outright).
        val fieldNames = if (refJpeg != null) listOf("input_image_0", "input_image") else listOf<String?>(null)
        var lastError: ImageStudioException? = null
        for ((index, field) in fieldNames.withIndex()) {
            val form = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("prompt", prompt)
                .addFormDataPart("width", width.toString())
                .addFormDataPart("height", height.toString())
            if (refJpeg != null && field != null) {
                form.addFormDataPart(
                    field, "reference.jpg",
                    refJpeg.toRequestBody("image/jpeg".toMediaType())
                )
            }
            val request = Request.Builder()
                .url("https://api.cloudflare.com/client/v4/accounts/$accountId/ai/run/$CF_KLEIN")
                .addHeader("Authorization", "Bearer $token")
                .post(form.build())
                .build()
            client.newCall(request).execute().use { response ->
                val bytes = response.body?.bytes() ?: ByteArray(0)
                if (response.isSuccessful) {
                    val image = ImageResponses.cloudflareImageBytes(
                        bytes, response.header("Content-Type")
                    ) ?: throw ImageStudioException(
                        "Cloudflare উত্তর দিয়েছে, কিন্তু ছবি পাওয়া যায়নি। আবার চেষ্টা করো।"
                    )
                    return GeneratedImage(
                        image, ImageResponses.sniffMime(image),
                        "Cloudflare", "FLUX.2 Klein 4B"
                    )
                }
                val bodyText = String(bytes, Charsets.UTF_8)
                val lower = bodyText.lowercase()
                // Klein unavailable → generation-only schnell fallback (JSON).
                if (editBitmap == null && ImageErrors.isModelUnavailable(response.code, lower)) {
                    return cloudflareSchnell(accountId, token, prompt)
                }
                val fieldShapeError = response.code == 400 &&
                    (lower.contains("input_image") || lower.contains("additional") ||
                        lower.contains("unevaluated") || lower.contains("multipart"))
                lastError = ImageStudioException(
                    ImageErrors.friendly(ImageProviderChoice.CLOUDFLARE, response.code, bodyText)
                )
                if (!(fieldShapeError && index < fieldNames.lastIndex)) {
                    throw lastError!!
                }
            }
        }
        throw lastError ?: ImageStudioException("Cloudflare থেকে ছবি আসেনি। আবার চেষ্টা করো।")
    }

    private fun cloudflareSchnell(accountId: String, token: String, prompt: String): GeneratedImage {
        // flux-1-schnell takes JSON and rejects fields beyond prompt/steps.
        val body = JsonObject().apply {
            addProperty("prompt", prompt)
            addProperty("steps", 4)
        }
        val request = Request.Builder()
            .url("https://api.cloudflare.com/client/v4/accounts/$accountId/ai/run/$CF_SCHNELL")
            .addHeader("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            val bytes = response.body?.bytes() ?: ByteArray(0)
            if (!response.isSuccessful) {
                throw ImageStudioException(
                    ImageErrors.friendly(
                        ImageProviderChoice.CLOUDFLARE, response.code,
                        String(bytes, Charsets.UTF_8)
                    )
                )
            }
            val image = ImageResponses.cloudflareImageBytes(bytes, response.header("Content-Type"))
                ?: throw ImageStudioException(
                    "Cloudflare উত্তর দিয়েছে, কিন্তু ছবি পাওয়া যায়নি। আবার চেষ্টা করো।"
                )
            return GeneratedImage(image, ImageResponses.sniffMime(image), "Cloudflare", "FLUX.1 Schnell")
        }
    }

    /**
     * Honest, quota-free verify: list Workers AI models for the account.
     * Needs the same Workers AI Read permission generation uses, and burns
     * no neurons.
     */
    suspend fun verifyCloudflare(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val (accountId, token) = cloudflareCredentials()
            val request = Request.Builder()
                .url(
                    "https://api.cloudflare.com/client/v4/accounts/$accountId" +
                        "/ai/models/search?task=Text-to-Image&per_page=5"
                )
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                val success = try {
                    gson.fromJson(bodyText, JsonObject::class.java)
                        ?.get("success")?.asBoolean == true
                } catch (_: Exception) {
                    false
                }
                if (response.isSuccessful && success) {
                    Result.success(
                        "Cloudflare ঠিক আছে ✓ প্রতিদিন ~৮০-৯৫টা ফ্রি ছবি (সকাল ৬টায় রিসেট)।"
                    )
                } else {
                    Result.failure(
                        ImageStudioException(
                            ImageErrors.friendly(
                                ImageProviderChoice.CLOUDFLARE, response.code, bodyText
                            )
                        )
                    )
                }
            }
        } catch (e: ImageStudioException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(
                ImageStudioException(
                    ImageErrors.friendly(ImageProviderChoice.CLOUDFLARE, null, null, e)
                )
            )
        }
    }

    // --- Pollinations -----------------------------------------------------

    private fun pollinationsKey(): String {
        val key = secureStorage.getProviderConfig("Pollinations")?.apiKey?.trim().orEmpty()
        if (key.isBlank()) {
            throw ImageStudioException(
                ImageErrors.missingKey(ImageProviderChoice.POLLINATIONS), needsKey = true
            )
        }
        return key
    }

    private fun pollinationsGenerate(prompt: String, width: Int, height: Int): GeneratedImage {
        val key = pollinationsKey()
        var model = POLLI_GEN_MODEL
        while (true) {
            val body = JsonObject().apply {
                addProperty("model", model)
                addProperty("prompt", prompt)
                addProperty("size", "${width}x${height}")
                addProperty("response_format", "b64_json")
            }
            val request = Request.Builder()
                .url("https://gen.pollinations.ai/v1/images/generations")
                .addHeader("Authorization", "Bearer $key")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val image = imageFromOpenAiCompat(bodyText, key)
                    return GeneratedImage(
                        image, ImageResponses.sniffMime(image), "Pollinations",
                        model.substringAfter('/')
                    )
                }
                if (model == POLLI_GEN_MODEL &&
                    ImageErrors.isModelUnavailable(response.code, bodyText.lowercase())
                ) {
                    model = POLLI_GEN_FALLBACK
                } else {
                    throw ImageStudioException(
                        ImageErrors.friendly(
                            ImageProviderChoice.POLLINATIONS, response.code, bodyText
                        )
                    )
                }
            }
        }
    }

    private fun pollinationsEdit(
        prompt: String,
        source: Bitmap,
        width: Int,
        height: Int
    ): GeneratedImage {
        val key = pollinationsKey()
        val jpeg = encodeJpeg(downscale(source, 1024), quality = 88)
        var model = POLLI_EDIT_MODEL
        while (true) {
            val form = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart(
                    "image", "photo.jpg",
                    jpeg.toRequestBody("image/jpeg".toMediaType())
                )
                .addFormDataPart("prompt", prompt)
                .addFormDataPart("model", model)
                .addFormDataPart("size", "${width}x${height}")
                .build()
            val request = Request.Builder()
                .url("https://gen.pollinations.ai/v1/images/edits")
                .addHeader("Authorization", "Bearer $key")
                .post(form)
                .build()
            client.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val image = imageFromOpenAiCompat(bodyText, key)
                    return GeneratedImage(
                        image, ImageResponses.sniffMime(image), "Pollinations",
                        model.substringAfter('/')
                    )
                }
                if (model == POLLI_EDIT_MODEL &&
                    ImageErrors.isModelUnavailable(response.code, bodyText.lowercase())
                ) {
                    model = POLLI_EDIT_FALLBACK
                } else {
                    throw ImageStudioException(
                        ImageErrors.friendly(
                            ImageProviderChoice.POLLINATIONS, response.code, bodyText
                        )
                    )
                }
            }
        }
    }

    /** Quota-free verify: account balance (also proves the sk_ key is real). */
    suspend fun verifyPollinations(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val key = pollinationsKey()
            val request = Request.Builder()
                .url("https://gen.pollinations.ai/account/balance")
                .addHeader("Authorization", "Bearer $key")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val balance = ImageResponses.pollinationsBalanceLabel(bodyText)
                    Result.success(
                        "Pollinations key ঠিক আছে ✓" +
                            if (balance != null) " $balance।" else ""
                    )
                } else {
                    Result.failure(
                        ImageStudioException(
                            ImageErrors.friendly(
                                ImageProviderChoice.POLLINATIONS, response.code, bodyText
                            )
                        )
                    )
                }
            }
        } catch (e: ImageStudioException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(
                ImageStudioException(
                    ImageErrors.friendly(ImageProviderChoice.POLLINATIONS, null, null, e)
                )
            )
        }
    }

    // --- OpenAI (paid) ----------------------------------------------------

    private fun openAiKey(): String {
        val key = secureStorage.getProviderConfig("OpenAI")?.apiKey?.trim().orEmpty()
        if (key.isBlank()) {
            throw ImageStudioException(
                ImageErrors.missingKey(ImageProviderChoice.OPENAI), needsKey = true
            )
        }
        return key
    }

    private fun openAiGenerate(prompt: String, width: Int, height: Int): GeneratedImage {
        val key = openAiKey()
        // DALL-E 3 sizes only.
        val size = when {
            width > height -> "1792x1024"
            height > width -> "1024x1792"
            else -> "1024x1024"
        }
        val body = JsonObject().apply {
            addProperty("model", "dall-e-3")
            addProperty("prompt", prompt)
            addProperty("n", 1)
            addProperty("size", size)
        }
        val request = Request.Builder()
            .url("https://api.openai.com/v1/images/generations")
            .addHeader("Authorization", "Bearer $key")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw ImageStudioException(
                    ImageErrors.friendly(ImageProviderChoice.OPENAI, response.code, bodyText)
                )
            }
            val image = imageFromOpenAiCompat(bodyText, null)
            return GeneratedImage(image, ImageResponses.sniffMime(image), "OpenAI", "DALL-E 3")
        }
    }

    private fun openAiEdit(
        prompt: String,
        source: Bitmap,
        width: Int,
        height: Int
    ): GeneratedImage {
        val key = openAiKey()
        val png = encodePng(downscale(source, 1024))
        val size = when {
            width > height -> "1536x1024"
            height > width -> "1024x1536"
            else -> "1024x1024"
        }
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart(
                "image", "photo.png",
                png.toRequestBody("image/png".toMediaType())
            )
            .addFormDataPart("prompt", prompt)
            .addFormDataPart("model", "gpt-image-1")
            .addFormDataPart("size", size)
            .build()
        val request = Request.Builder()
            .url("https://api.openai.com/v1/images/edits")
            .addHeader("Authorization", "Bearer $key")
            .post(form)
            .build()
        client.newCall(request).execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw ImageStudioException(
                    ImageErrors.friendly(ImageProviderChoice.OPENAI, response.code, bodyText)
                )
            }
            val image = imageFromOpenAiCompat(bodyText, null)
            return GeneratedImage(image, ImageResponses.sniffMime(image), "OpenAI", "GPT Image 1")
        }
    }

    // --- helpers ----------------------------------------------------------

    private fun imageFromOpenAiCompat(json: String, bearerKey: String?): ByteArray {
        val (b64Bytes, url) = ImageResponses.openAiCompatImage(json)
        if (b64Bytes != null && b64Bytes.isNotEmpty()) return b64Bytes
        if (!url.isNullOrBlank()) {
            val builder = Request.Builder().url(url).get()
            if (!bearerKey.isNullOrBlank()) {
                builder.addHeader("Authorization", "Bearer $bearerKey")
            }
            client.newCall(builder.build()).execute().use { response ->
                val bytes = response.body?.bytes()
                if (response.isSuccessful && bytes != null && bytes.isNotEmpty()) return bytes
            }
        }
        throw ImageStudioException("উত্তর এসেছে, কিন্তু ছবি পাওয়া যায়নি। আবার চেষ্টা করো।")
    }

    private fun downscale(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= maxDim) return bitmap
        val scale = maxDim.toFloat() / largest.toFloat()
        val w = maxOf(1, (bitmap.width * scale).toInt())
        val h = maxOf(1, (bitmap.height * scale).toInt())
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    private fun encodeJpeg(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        // JPEG has no alpha: flatten onto white so transparent PNGs don't
        // turn black.
        val flat = if (bitmap.hasAlpha()) {
            val copy = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(copy)
            canvas.drawColor(android.graphics.Color.WHITE)
            canvas.drawBitmap(bitmap, 0f, 0f, null)
            copy
        } else {
            bitmap
        }
        flat.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }

    private fun encodePng(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }
}
