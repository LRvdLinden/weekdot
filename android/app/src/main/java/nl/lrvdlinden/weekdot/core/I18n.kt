package nl.lrvdlinden.weekdot.core

import android.content.Context
import android.content.res.Configuration
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/**
 * Translations, shared with the Apple apps: the key is the English text, the tables in assets/i18n/<code>.json are
 * written by tools/build_android_strings.py from tools/i18n (34 languages). The language is the one Android uses for
 * Weekdot (the device language, or the language picked for Weekdot in the system settings).
 */
object L {
    @Volatile private var table: Map<String, String> = emptyMap()
    @Volatile var code: String = "en"
        private set
    @Volatile var locale: Locale = Locale.getDefault()
        private set

    fun init(context: Context) {
        val loc = context.resources.configuration.locales[0] ?: Locale.getDefault()
        locale = loc
        val c = codeFor(loc)
        if (c == code && table.isNotEmpty()) return
        code = c
        table = if (c == "en") emptyMap() else load(context, c)
    }

    fun refresh(context: Context, config: Configuration) {
        val loc = config.locales[0] ?: return
        locale = loc
        val c = codeFor(loc)
        if (c != code) {
            code = c
            table = if (c == "en") emptyMap() else load(context, c)
        }
    }

    private fun load(context: Context, c: String): Map<String, String> = try {
        val text = context.assets.open("i18n/$c.json").bufferedReader().use { it.readText() }
        val obj = Json.parseToJsonElement(text) as JsonObject
        obj.mapValues { it.value.jsonPrimitive.content }
    } catch (e: Exception) {
        emptyMap()
    }

    /** Android locale → code of the tables. */
    fun codeFor(loc: Locale): String {
        val lang = loc.language
        val region = loc.country
        return when (lang) {
            "iw", "he" -> "he"
            "in", "id" -> "id"
            "nb", "no", "nn" -> "nb"
            "pt" -> if (region == "BR") "pt-BR" else "pt-PT"
            "zh" -> if (loc.script == "Hant" || region in setOf("TW", "HK", "MO")) "zh-Hant" else "zh-Hans"
            in SUPPORTED -> lang
            else -> "en"
        }
    }

    private val SUPPORTED = setOf(
        "ar", "ca", "cs", "da", "de", "el", "es", "fi", "fr", "hi", "hr", "hu", "it", "ja", "ko", "ms", "nl", "pl",
        "ro", "ru", "sk", "sv", "th", "tr", "uk", "vi", "en",
    )

    val isRtl: Boolean get() = code == "ar" || code == "he"

    /**
     * The translation of [key]. Placeholders as in the Apple strings: %@, %lld, %d (in order) and %1$@ (by number).
     */
    fun t(key: String, vararg args: Any?): String {
        val s = table[key] ?: key
        if (args.isEmpty()) return s
        var out = s
        // numbered first: %1$@, %2$lld …
        val numbered = Regex("%(\\d)\\$(@|lld|ld|d)")
        out = numbered.replace(out) { m ->
            val i = m.groupValues[1].toInt() - 1
            args.getOrNull(i)?.toString() ?: ""
        }
        var n = 0
        out = Regex("%(@|lld|ld|d)").replace(out) { _ ->
            val v = args.getOrNull(n)?.toString() ?: ""
            n++
            v
        }
        return out
    }
}

/** Short alias, so screens read like the Swift code: t("Today"). */
fun t(key: String, vararg args: Any?): String = L.t(key, *args)
