package nl.lrvdlinden.weekdot.core


/** Video-call services Weekdot recognises in an event (location or notes), as in the Apple app. */
enum class ConferenceService(val displayName: String, val brandHex: String, val patterns: List<String>) {
    TEAMS("Microsoft Teams", "#5B5FC7", listOf("teams.microsoft.com/l/meetup-join", "teams.live.com/meet", "teams.microsoft.com/meet", "teams.live.com/l/meetup-join")),
    MEET("Google Meet", "#00832D", listOf("meet.google.com/")),
    ZOOM("Zoom", "#0B5CFF", listOf("zoom.us/j/", "zoom.us/my/", "zoom.us/w/", "zoom.us/s/", "zoomgov.com/j/", "zoom.com/j/")),
    FACETIME("FaceTime", "#30B94D", listOf("facetime.apple.com/join")),
    WEBEX("Webex", "#0A7FC2", listOf("webex.com/meet", "webex.com/join", "webex.com/wbxmjs", ".webex.com/")),
    WHATSAPP("WhatsApp", "#128C7E", listOf("call.whatsapp.com/", "chat.whatsapp.com/")),
    GOTO("GoTo Meeting", "#E5751F", listOf("meet.goto.com/", "global.gotomeeting.com/join", "gotomeet.me/", "app.gotomeeting.com/")),
    JITSI("Jitsi Meet", "#1D76BA", listOf("meet.jit.si/", "8x8.vc/")),
    WHEREBY("Whereby", "#5B3FD9", listOf("whereby.com/")),
    SLACK("Slack Huddle", "#4A154B", listOf("app.slack.com/huddle", "slack.com/huddle")),
    CHIME("Amazon Chime", "#0073BB", listOf("chime.aws/")),
    RINGCENTRAL("RingCentral", "#F57C00", listOf("meetings.ringcentral.com/j", "v.ringcentral.com/join")),
    BLUEJEANS("BlueJeans", "#0071CE", listOf("bluejeans.com/")),
    LIFESIZE("Lifesize", "#0077C8", listOf("call.lifesizecloud.com/")),
    DIALPAD("Dialpad", "#7C52FF", listOf("meetings.dialpad.com/", "dialpad.com/join")),
    GATHER("Gather", "#5B5BD6", listOf("app.gather.town/")),
    DISCORD("Discord", "#5865F2", listOf("discord.gg/", "discord.com/channels/")),
    SIGNAL("Signal", "#3A76F0", listOf("signal.group/", "signal.link/call")),
    TELEGRAM("Telegram", "#1E8BC3", listOf("t.me/call/"));

    val color: Int get() = ColorX.parse(brandHex)
    /** The key the Homey app knows ("teams", "meet", …). */
    val homeyKey: String get() = when (this) { GOTO -> "gotomeeting"; else -> name.lowercase() }
}

data class Conference(val service: ConferenceService, val url: String, val dialIn: String?) {
    companion object {
        /** The Join button shows from 10 minutes before the start until the end. */
        const val JOIN_LEAD_MS = 10 * 60 * 1000L
        fun isJoinable(start: Long, end: Long, now: Long = System.currentTimeMillis()) =
            now >= start - JOIN_LEAD_MS && now <= maxOf(end, start + 15 * 60 * 1000L)
    }
}

object ConferenceDetector {
    private val link = Regex("""(?i)\b((?:https?://|www\.)[^\s<>"')\]]+)""")

    fun detect(location: String?, notes: String?): Conference? {
        for (text in listOf(location, notes)) {
            if (text.isNullOrBlank()) continue
            for (m in link.findAll(text)) {
                var url = m.value.trimEnd('.', ',', ';')
                if (!url.startsWith("http", true)) url = "https://$url"
                val s = service(url) ?: continue
                return Conference(s, url, dialIn(notes))
            }
        }
        return null
    }

    fun service(url: String): ConferenceService? {
        // plain Kotlin (no android.net.Uri), so it also runs in unit tests
        val rest = url.substringAfter("://", url)
        val host = rest.substringBefore('/').substringBefore('?').substringBefore('#').substringAfter('@')
        val path = rest.substring(host.length).substringBefore('?').substringBefore('#')
        val s = (host + path).lowercase()
        for (svc in ConferenceService.values()) {
            if (svc.patterns.any { s.contains(it) }) {
                if (svc == ConferenceService.MEET && path.length < 4) continue
                return svc
            }
        }
        return null
    }

    /** "+31 20 123 4567,,123456789#" style dial-in from the notes. */
    fun dialIn(notes: String?): String? {
        if (notes.isNullOrBlank()) return null
        Regex("""\+\d[\d ]{6,18}\d,,+[\d*]+#?""").find(notes)?.let { return it.value.replace(" ", "") }
        val phone = Regex("""\+\d[\d \-()]{6,20}\d""").find(notes) ?: return null
        val pin = Regex("""(?i)(pin|id|code|conference|meeting|vergadering|toegang)[^\d\n]{0,25}([\d ]{4,16}\d)\s*#?""").find(notes) ?: return null
        val digits = pin.groupValues[2].filter { it.isDigit() }
        return phone.value.filter { it.isDigit() || it == '+' } + ",," + digits + "#"
    }
}
