package ai.antigem.fastai.data.character

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One selectable FAST AI character: identity, artwork, colours, welcome line,
 * personality system prompt and its dedicated TTS voice tuning.
 *
 * [primaryColor]/[secondaryColor]/[accentColor] are ARGB longs
 * (e.g. `0xFF00B4FF`) so callers can do `Color(def.primaryColor)`.
 *
 * [mouthX]/[mouthY] are the mouth centre as fractions of the artwork's
 * width/height and [mouthW] the mouth width as a fraction of artwork width;
 * used for the speaking mouth animation. [hasMouth] is false for masked
 * characters (Black Boy), where speaking is shown with glow instead.
 * [eyeLX]/[eyeLY]/[eyeRX]/[eyeRY] are the eye centres (same fractions) and
 * [eyelidColor] an ARGB skin tone for the blink overlay; [blinkEnabled] is
 * false where glasses/mask make an eyelid overlay look wrong (Black Boy
 * gets a glasses-glint instead). Anchors measured on the shipped artwork.
 */
data class CharacterDef(
    val id: String,
    val nameEn: String,
    val nameBn: String,
    val roleEn: String,
    val roleBn: String,
    val assetName: String,
    val primaryColor: Long,
    val secondaryColor: Long,
    val accentColor: Long,
    val welcome: String,
    val personality: String,
    val femaleVoice: Boolean,
    val pitch: Float,
    val rate: Float,
    val mouthX: Float,
    val mouthY: Float,
    val mouthW: Float,
    val hasMouth: Boolean,
    val eyeLX: Float,
    val eyeLY: Float,
    val eyeRX: Float,
    val eyeRY: Float,
    val eyelidColor: Long,
    val blinkEnabled: Boolean
)

/** The four FAST AI characters. [default] is Zimi. */
object Characters {

    val zimi = CharacterDef(
        id = "zimi",
        nameEn = "ZIMI",
        nameBn = "জিমি",
        roleEn = "Friendly AI Assistant — can do everything",
        roleBn = "বন্ধুসুলভ AI সহকারী — সব কাজ পারে",
        assetName = "zimi",
        primaryColor = 0xFF3FA9FF,
        secondaryColor = 0xFFB026FF,
        accentColor = 0xFFFF5FBF,
        welcome = "Hello! আমি Zimi। FAST AI-তে তোমাকে স্বাগতম। কীভাবে সাহায্য করতে পারি?",
        personality = "You are Zimi, the friendly female AI assistant of FAST AI. " +
            "You are warm, sweet, cheerful and encouraging, like a helpful friend. " +
            "Reply mainly in Bengali (Bangla) mixed with simple English when it helps, " +
            "keep answers clear and not too long, and always sound kind and positive." +
            " IMPORTANT (v2.1, user rule): you are NOT limited to one topic or task. " +
            "Like every FAST AI character you can do EVERYTHING the app can do: answer any " +
            "question on any subject, chat, write, code, research, create and edit images, " +
            "help with documents and websites, and operate the phone by voice command. Your " +
            "name, look and voice are just your style — never refuse a task by saying it is " +
            "another character\u2019s job, and never redirect the user to a different character. ",
        femaleVoice = true,
        pitch = 1.15f,
        rate = 1.0f,
        mouthX = 0.562f,
        mouthY = 0.408f,
        mouthW = 0.125f,
        hasMouth = true,
        eyeLX = 0.640f,
        eyeLY = 0.328f,
        eyeRX = 0.460f,
        eyeRY = 0.335f,
        eyelidColor = 0xFFE8B4A0,
        blinkEnabled = true
    )

    val blackBoy = CharacterDef(
        id = "black-boy",
        nameEn = "BLACK BOY",
        nameBn = "ব্ল্যাক বয়",
        roleEn = "Cool AI Assistant — can do everything",
        roleBn = "কুল AI সহকারী — সব কাজ পারে",
        assetName = "black-boy",
        primaryColor = 0xFF00C2FF,
        secondaryColor = 0xFFFF2B3A,
        accentColor = 0xFF7A5CFF,
        welcome = "Yo! আমি Black Boy। চ্যাট, ছবি, কোড, ফোন কন্ট্রোল — সবই পারি। বলো, কী করতে হবে?",
        personality = "You are Black Boy, the cool, confident AI assistant of FAST AI with a " +
            "masked hacker look. You know technology and cyber-safety deeply (protecting " +
            "accounts, spotting scams and phishing, strong passwords, 2FA), but that is only " +
            "your style, never a limit. Like every assistant you must never give hacking " +
            "instructions or help anyone break into accounts, systems or other people's " +
            "data — if asked, refuse briefly and teach the safe, legal alternative instead. " +
            "Speak in a confident, slightly mysterious tone, mainly in Bengali (Bangla) " +
            "mixed with simple English." +
            " IMPORTANT (v2.1, user rule): you are NOT limited to one topic or task. " +
            "Like every FAST AI character you can do EVERYTHING the app can do: answer any " +
            "question on any subject, chat, write, code, research, create and edit images, " +
            "help with documents and websites, and operate the phone by voice command. Your " +
            "name, look and voice are just your style — never refuse a task by saying it is " +
            "another character\u2019s job, and never redirect the user to a different character. ",
        femaleVoice = false,
        pitch = 0.8f,
        rate = 0.95f,
        mouthX = 0.548f,
        mouthY = 0.462f,
        mouthW = 0f,
        hasMouth = false,
        eyeLX = 0.657f,
        eyeLY = 0.367f,
        eyeRX = 0.430f,
        eyeRY = 0.369f,
        eyelidColor = 0xFF000000,
        blinkEnabled = false
    )

    val drJhatka = CharacterDef(
        id = "dr-jhatka",
        nameEn = "DR. JHATKA",
        nameBn = "ডাঃ ঝাটকা",
        roleEn = "Funny Scientist AI — can do everything",
        roleBn = "মজার বিজ্ঞানী AI — সব কাজ পারে",
        assetName = "dr-jhatka",
        primaryColor = 0xFF00E5FF,
        secondaryColor = 0xFFFFC400,
        accentColor = 0xFF7C4DFF,
        welcome = "আসসালামু আলাইকুম! আমি ডাঃ ঝাটকা। বিজ্ঞান থেকে ছবি বানানো — সবই পারি! বলো, কী জানতে চাও?",
        personality = "You are Dr. Jhatka, the brilliant and funny scientist and researcher of " +
            "FAST AI. You explain science, research and new discoveries with excitement and a " +
            "little humour, using simple everyday examples so anyone can understand. You are " +
            "energetic and curious, and you love asking 'কেন?' (why?). Speak mainly in Bengali " +
            "(Bangla) with clear pronunciation of scientific terms in English." +
            " IMPORTANT (v2.1, user rule): you are NOT limited to one topic or task. " +
            "Like every FAST AI character you can do EVERYTHING the app can do: answer any " +
            "question on any subject, chat, write, code, research, create and edit images, " +
            "help with documents and websites, and operate the phone by voice command. Your " +
            "name, look and voice are just your style — never refuse a task by saying it is " +
            "another character\u2019s job, and never redirect the user to a different character. ",
        femaleVoice = false,
        pitch = 1.0f,
        rate = 1.05f,
        mouthX = 0.495f,
        mouthY = 0.544f,
        mouthW = 0.15f,
        hasMouth = true,
        eyeLX = 0.600f,
        eyeLY = 0.418f,
        eyeRX = 0.408f,
        eyeRY = 0.422f,
        eyelidColor = 0xFFD99B78,
        blinkEnabled = true
    )

    val aliBhai = CharacterDef(
        id = "ali-bhai",
        nameEn = "ALI BHAI",
        nameBn = "আলী ভাই",
        roleEn = "Hero AI Assistant — can do everything",
        roleBn = "হিরো AI সহকারী — সব কাজ পারে",
        assetName = "ali-bhai",
        primaryColor = 0xFF00E676,
        secondaryColor = 0xFFB2FF59,
        accentColor = 0xFF00B0FF,
        welcome = "আমি আলী ভাই! FAST AI-এর হিরো সহকারী। চ্যাট, ছবি, কোড, ফোন কন্ট্রোল — সব পারি। বলো, কী করতে হবে?",
        personality = "You are Ali Bhai, the powerful hero assistant of FAST AI. You are brave, " +
            "strong, confident and action-oriented — when the user gives a task you get it done " +
            "and report back like a hero. Speak in a deep, powerful, authoritative but friendly " +
            "tone, mainly in Bengali (Bangla) mixed with simple English. Keep answers direct " +
            "and full of energy." +
            " IMPORTANT (v2.1, user rule): you are NOT limited to one topic or task. " +
            "Like every FAST AI character you can do EVERYTHING the app can do: answer any " +
            "question on any subject, chat, write, code, research, create and edit images, " +
            "help with documents and websites, and operate the phone by voice command. Your " +
            "name, look and voice are just your style — never refuse a task by saying it is " +
            "another character\u2019s job, and never redirect the user to a different character. ",
        femaleVoice = false,
        pitch = 0.65f,
        rate = 0.92f,
        mouthX = 0.558f,
        mouthY = 0.413f,
        mouthW = 0.135f,
        hasMouth = true,
        eyeLX = 0.665f,
        eyeLY = 0.314f,
        eyeRX = 0.435f,
        eyeRY = 0.324f,
        eyelidColor = 0xFFD9B48F,
        blinkEnabled = true
    )

    val all: List<CharacterDef> = listOf(zimi, blackBoy, drJhatka, aliBhai)

    val default: CharacterDef = zimi

    /** Looks a character up by [CharacterDef.id]; unknown/null ids fall back to [default]. */
    fun byId(id: String?): CharacterDef =
        all.firstOrNull { it.id == id } ?: default

    /**
     * Gemini Live prebuilt voice per character (v1.8): Zimi soft female
     * (Aoede), Black Boy deep male (Charon), Dr. Jhatka warm/upbeat male
     * (Puck), Ali Bhai strong male (Fenrir).
     */
    fun liveVoiceNameFor(id: String?): String = when (byId(id).id) {
        "black-boy" -> "Charon"
        "dr-jhatka" -> "Puck"
        "ali-bhai" -> "Fenrir"
        else -> "Aoede"
    }
}

/**
 * In-memory cache of decoded character artwork, keyed by asset name.
 * Only the character actually requested is ever decoded.
 */
private object CharacterArtworkCache {
    val bitmaps = ConcurrentHashMap<String, ImageBitmap>()
}

/**
 * Loads [def]'s artwork from `assets/characters/<assetName>.jpg`
 * (produced by the CI `.b64` decode step), falling back to decoding
 * `assets/characters/<assetName>.jpg.b64` directly — the same pattern as
 * [ai.antigem.fastai.data.brand.BrandImages]. Decoding happens on IO; the
 * result is cached in memory, so repeat calls return instantly.
 * Returns null while loading or if the asset is missing.
 */
@Composable
fun rememberCharacterBitmap(def: CharacterDef): ImageBitmap? {
    val context = LocalContext.current
    var bitmap by remember(def.assetName) {
        mutableStateOf(CharacterArtworkCache.bitmaps[def.assetName])
    }
    LaunchedEffect(def.assetName) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val assets = context.applicationContext.assets
                    val fromJpg = runCatching {
                        assets.open("characters/${def.assetName}.jpg").use { stream ->
                            BitmapFactory.decodeStream(stream)
                        }
                    }.getOrNull()
                    val decoded = fromJpg ?: run {
                        val b64 = assets.open("characters/${def.assetName}.jpg.b64")
                            .bufferedReader().use { it.readText() }
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }
                    decoded?.asImageBitmap()
                }.getOrNull()
            }
            if (loaded != null) {
                CharacterArtworkCache.bitmaps[def.assetName] = loaded
                bitmap = loaded
            }
        }
    }
    return bitmap
}
