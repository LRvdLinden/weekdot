package nl.lrvdlinden.weekdot.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.lrvdlinden.weekdot.core.SettingsStore
import nl.lrvdlinden.weekdot.core.Subscription
import nl.lrvdlinden.weekdot.core.t
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Reads the VEVENTs of an iCalendar (ICS) feed. Unknown fields are ignored. */
object IcsParser {
    fun parse(text: String): List<FeedEvent> {
        if (!text.contains("BEGIN:VCALENDAR", true)) return emptyList()
        val lines = mutableListOf<String>()
        for (raw in text.replace("\r\n", "\n").replace("\r", "\n").split("\n")) {
            if ((raw.startsWith(" ") || raw.startsWith("\t")) && lines.isNotEmpty()) lines[lines.size - 1] += raw.substring(1)
            else lines += raw
        }
        val out = mutableListOf<FeedEvent>()
        val seen = HashSet<String>()
        var fields: MutableList<Pair<String, String>>? = null
        for (line in lines) {
            val up = line.uppercase()
            when {
                up == "BEGIN:VEVENT" -> fields = mutableListOf()
                up == "END:VEVENT" -> {
                    fields?.let { f -> entry(f)?.let { if (seen.add(it.uid)) out += it } }
                    fields = null
                    if (out.size >= 3000) break
                }
                fields != null -> {
                    val i = line.indexOf(':')
                    if (i > 0) fields!!.add(line.substring(0, i) to line.substring(i + 1))
                }
            }
        }
        return out
    }

    private fun entry(fields: List<Pair<String, String>>): FeedEvent? {
        fun field(name: String) = fields.firstOrNull { it.first.substringBefore(';').equals(name, true) }
        if (field("STATUS")?.second.equals("CANCELLED", true)) return null
        val startF = field("DTSTART") ?: return null
        val allDay = startF.second.length == 8 || startF.first.contains("VALUE=DATE", true) && !startF.first.contains("DATE-TIME", true)
        val start = date(startF, allDay) ?: return null
        val end = field("DTEND")?.let { date(it, allDay) }
            ?: field("DURATION")?.let { start + durationMs(it.second) }
            ?: (start + if (allDay) 86_400_000L else 3_600_000L)
        if (end < start) return null
        val title = unescape(field("SUMMARY")?.second ?: t("New Event")).take(300)
        val recurrenceId = field("RECURRENCE-ID")?.second ?: ""
        val uid = ((field("UID")?.second?.trim() ?: "$title-$start") + "|" + recurrenceId).take(300)
        val rrule = field("RRULE")?.second?.takeIf { recurrenceId.isEmpty() }
        val exdates = fields.filter { it.first.substringBefore(';').equals("EXDATE", true) }
            .flatMap { f -> f.second.split(",").mapNotNull { v -> date(f.first to v, allDay) } }
            .map { ms -> java.time.Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern(if (allDay) "yyyyMMdd" else "yyyyMMdd'T'HHmmss'Z'")) }
        val tz = startF.first.split(';').firstOrNull { it.startsWith("TZID=", true) }?.substring(5)
        return FeedEvent(
            uid = uid, title = title, start = start, end = if (end == start && allDay) start + 86_400_000L else end, allDay = allDay,
            location = field("LOCATION")?.second?.let(::unescape)?.take(500),
            description = field("DESCRIPTION")?.second?.let(::unescape)?.take(3000),
            url = field("URL")?.second?.trim(),
            rrule = rrule, exdates = exdates,
            timeZone = tz?.takeIf { runCatching { ZoneId.of(it) }.isSuccess },
            free = field("TRANSP")?.second.equals("TRANSPARENT", true),
        )
    }

    /** All-day: UTC midnight of that day. Times: UTC, with TZID, or local. */
    private fun date(f: Pair<String, String>, allDay: Boolean): Long? {
        val v = f.second.trim()
        if (v.length >= 8 && (allDay || v.length == 8)) {
            if (v.length == 8 || allDay) {
                return runCatching { LocalDate.parse(v.take(8), DateTimeFormatter.BASIC_ISO_DATE).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
            }
        }
        val utc = v.endsWith("Z")
        val zone = f.first.split(';').firstOrNull { it.startsWith("TZID=", true) }?.substring(5)?.trim('"')
            ?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
        val body = v.removeSuffix("Z")
        val dt = runCatching { LocalDateTime.parse(body, DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.ROOT)) }.getOrNull()
            ?: runCatching { LocalDateTime.parse(body, DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmm", Locale.ROOT)) }.getOrNull()
            ?: return null
        return (if (utc) dt.atZone(ZoneOffset.UTC) else dt.atZone(zone)).toInstant().toEpochMilli()
    }

    private fun durationMs(v: String): Long {
        val m = Regex("P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?").find(v.trim()) ?: return 3_600_000L
        val g = m.groupValues.drop(1).map { it.toLongOrNull() ?: 0L }
        return ((g[0] * 7 + g[1]) * 86400 + g[2] * 3600 + g[3] * 60 + g[4]) * 1000
    }

    private fun unescape(s: String) = s.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")
}

/** Calendar subscriptions: each feed is a read-only Weekdot calendar, refreshed every few hours by SyncWorker. */
class FeedManager(private val repo: CalendarRepo, private val settings: SettingsStore) {

    fun normalize(link: String): String? {
        var s = link.trim()
        if (s.isEmpty()) return null
        if (s.startsWith("webcal://", true)) s = "https://" + s.substring(9)
        if (!s.startsWith("http", true)) s = "https://$s"
        return runCatching { URL(s); s }.getOrNull()
    }

    fun isSubscribed(link: String): Boolean {
        val n = normalize(link) ?: return false
        return settings.value.subscriptions.any { it.url == n }
    }

    /** Downloads the feed first; only a valid calendar is added. Returns an error text or null. */
    suspend fun subscribe(link: String, name: String, colorHex: String, kind: String = "url"): String? = withContext(Dispatchers.IO) {
        val url = normalize(link) ?: return@withContext t("This is not a valid link.")
        if (settings.value.subscriptions.any { it.url == url }) return@withContext null
        val events = try { download(url) } catch (e: Exception) { return@withContext t("The calendar could not be loaded. Check the link and try again.") }
        if (events == null) return@withContext t("This link is not a calendar (ICS).")
        val calId = repo.createCalendar(name.ifBlank { t("Subscription") }, colorHex, url) ?: return@withContext t("The calendar could not be added.")
        repo.replaceFeedEvents(calId, events)
        settings.update { s -> s.copy(subscriptions = s.subscriptions + Subscription(url, name, colorHex, calId, System.currentTimeMillis(), null, events.size, kind)) }
        null
    }

    suspend fun refresh(sub: Subscription): Boolean = withContext(Dispatchers.IO) {
        val calId = if (repo.calendar(sub.calendarId) != null) sub.calendarId
        else repo.createCalendar(sub.name, sub.colorHex, sub.url) ?: return@withContext false
        val result = runCatching { download(sub.url) }
        val events = result.getOrNull()
        if (events != null) repo.replaceFeedEvents(calId, events)
        settings.update { s ->
            s.copy(subscriptions = s.subscriptions.map {
                if (it.url != sub.url) it else it.copy(
                    calendarId = calId, lastRefresh = if (events != null) System.currentTimeMillis() else it.lastRefresh,
                    lastError = if (events != null) null else (result.exceptionOrNull()?.message ?: t("This link is not a calendar (ICS).")),
                    count = events?.size ?: it.count,
                )
            })
        }
        events != null
    }

    /** Refreshes subscriptions older than [maxAgeMs]. */
    suspend fun refreshAll(maxAgeMs: Long = 4 * 3600_000L) {
        val now = System.currentTimeMillis()
        for (s in settings.value.subscriptions) if (now - s.lastRefresh > maxAgeMs) refresh(s)
    }

    fun unsubscribe(sub: Subscription) {
        repo.deleteCalendar(sub.calendarId)
        settings.update { s -> s.copy(subscriptions = s.subscriptions.filterNot { it.url == sub.url }) }
    }

    /** Downloads and parses; null when the answer is not a calendar. */
    private fun download(url: String): List<FeedEvent>? {
        var target = URL(url)
        repeat(5) {
            val c = (target.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000; readTimeout = 30000; instanceFollowRedirects = false
                setRequestProperty("User-Agent", "Weekdot/Android")
                setRequestProperty("Accept", "text/calendar, */*")
            }
            try {
                val code = c.responseCode
                if (code in 300..399) {
                    target = URL(target, c.getHeaderField("Location") ?: error("redirect"))
                    return@repeat
                }
                if (code !in 200..299) error("HTTP $code")
                val text = c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
                if (!text.contains("BEGIN:VCALENDAR", true)) return null
                return IcsParser.parse(text)
            } finally { c.disconnect() }
        }
        error("redirects")
    }
}

/** Published calendars to subscribe to with one tap (same list as the Apple app). */
object Catalog {
    data class Feed(val name: String, val url: String, val source: String, val category: String, val website: String? = null) {
        val logo: String? get() = website?.let { "https://www.google.com/s2/favicons?domain=$it&sz=128" }
    }

    enum class Category(val titleKey: String, val subtitleKey: String, val color: Long) {
        HOLIDAYS("Public Holidays", "National holidays and special days", 0xFFE8352F),
        SPORTS("Sports", "Formula 1, leagues and football clubs", 0xFF2B8C5C),
        SCHOOL("School Holidays", "School breaks and regional holidays", 0xFF216EC2),
        ZODIAC("Zodiac & Astronomy", "Moon phases, zodiac and astronomy", 0xFF784ABF),
        OTHER("Other Calendars", "Week numbers and custom subscriptions", 0xFFC77030),
    }

    private val google = listOf(
        "dutch" to "NL", "german" to "DE", "french" to "FR", "uk" to "GB", "usa" to "US", "spain" to "ES", "italian" to "IT",
        "portuguese" to "PT", "austrian" to "AT", "irish" to "IE", "danish" to "DK", "swedish" to "SE", "norwegian" to "NO",
        "finnish" to "FI", "polish" to "PL", "greek" to "GR", "turkish" to "TR", "russian" to "RU", "australian" to "AU",
        "canadian" to "CA", "brazilian" to "BR", "mexican" to "MX", "japanese" to "JP", "south_korea" to "KR", "china" to "CN",
        "indian" to "IN",
    )
    private val office = listOf(
        "belgium" to "BE", "switzerland" to "CH", "new-zealand" to "NZ", "south-africa" to "ZA", "argentina" to "AR", "chile" to "CL",
        "colombia" to "CO", "peru" to "PE", "singapore" to "SG", "malaysia" to "MY", "thailand" to "TH", "philippines" to "PH",
        "vietnam" to "VN", "czech-republic" to "CZ", "slovakia" to "SK", "hungary" to "HU", "croatia" to "HR", "romania" to "RO",
        "bulgaria" to "BG", "serbia" to "RS", "ukraine" to "UA", "israel" to "IL", "united-arab-emirates" to "AE",
        "saudi-arabia" to "SA", "qatar" to "QA", "egypt" to "EG", "kenya" to "KE", "nigeria" to "NG", "iceland" to "IS",
        "luxembourg" to "LU", "estonia" to "EE", "latvia" to "LV", "lithuania" to "LT", "slovenia" to "SI", "indonesia" to "ID",
        "pakistan" to "PK", "bangladesh" to "BD", "morocco" to "MA", "tunisia" to "TN", "algeria" to "DZ", "ethiopia" to "ET",
        "ghana" to "GH", "costa-rica" to "CR", "cuba" to "CU", "panama" to "PA", "jamaica" to "JM",
    )

    /** Countries with a holiday calendar, the device's own first. */
    fun countries(): List<String> {
        val mine = Locale.getDefault().country
        val all = (google.map { it.second } + office.map { it.second }).distinct()
        return all.sortedWith(compareBy({ it != mine }, { Locale("", it).getDisplayCountry(nl.lrvdlinden.weekdot.core.L.locale) }))
    }

    fun countryName(code: String): String = Locale("", code).getDisplayCountry(nl.lrvdlinden.weekdot.core.L.locale)
    fun flag(code: String): String = code.uppercase().map { Character.toChars(127397 + it.code).concatToString() }.joinToString("")

    fun holidayFeed(country: String): Feed? {
        google.firstOrNull { it.second == country }?.let { (id, _) ->
            val lang = nl.lrvdlinden.weekdot.core.L.code.substringBefore('-')
            val calId = java.net.URLEncoder.encode("$lang.$id#holiday@group.v.calendar.google.com", "UTF-8")
            return Feed(t("Public Holidays") + " · " + countryName(country), "https://calendar.google.com/calendar/ical/$calId/public/basic.ics", "Google", "HOLIDAYS")
        }
        office.firstOrNull { it.second == country }?.let { (id, _) ->
            return Feed(t("Public Holidays") + " · " + countryName(country), "https://www.officeholidays.com/ics/$id", "Office Holidays", "HOLIDAYS")
        }
        return null
    }

    private fun aa(name: String, file: String, cat: String) = Feed(t(name), "https://agenda-abonnement.nl/$file.ics", "agenda-abonnement.nl", cat)

    fun feeds(country: String): List<Feed> {
        val list = mutableListOf<Feed>()
        holidayFeed(country)?.let { list += it }
        if (country == "NL") list += Feed("Vlagdagen Nederland", "https://vlagdagen.nl/api/functions/generateFlagDaysICS", "vlagdagen.nl", "HOLIDAYS")
        if (country == "BE") list += Feed("Vlagdagen België", "https://vlagdagen.be/api/functions/flagDaysCalendarFeed", "vlagdagen.be", "HOLIDAYS")
        list += Feed(t("Christian Holidays"), "https://calendar.google.com/calendar/ical/" + java.net.URLEncoder.encode("${nl.lrvdlinden.weekdot.core.L.code.substringBefore('-')}.christian#holiday@group.v.calendar.google.com", "UTF-8") + "/public/basic.ics", "Google", "HOLIDAYS")
        if (country == "NL") {
            list += aa("School holidays · North", "schoolvakantiesnoordnederland", "SCHOOL")
            list += aa("School holidays · Central", "schoolvakantiesmiddennederland", "SCHOOL")
            list += aa("School holidays · South", "schoolvakantieszuidnederland", "SCHOOL")
            list += aa("School holidays · All Netherlands", "schoolvakanties", "SCHOOL")
            list += aa("Construction holidays · North", "bouwvakantienoordnederland", "SCHOOL")
            list += aa("Construction holidays · Central", "bouwvakantiemiddennederland", "SCHOOL")
            list += aa("Construction holidays · South", "bouwvakantiezuidnederland", "SCHOOL")
        }
        list += motorsport
        list += competitions(country) + clubs(country)
        listOf(
            "Zodiac seasons" to "https://cosmyday.com/feeds/zodiac-seasons.ics", "Astrology events" to "https://cosmyday.com/feeds/all-events.ics",
            "Moon phases & zodiac" to "https://cosmyday.com/feeds/moon-phases.ics", "Retrograde planets" to "https://cosmyday.com/feeds/retrogrades.ics",
            "Astrological eclipses" to "https://cosmyday.com/feeds/eclipses.ics",
        ).forEach { list += Feed(t(it.first), it.second, "CosmyDay", "ZODIAC") }
        listOf(
            "Moon phases" to "moon-phases", "Full moons" to "full-moons", "Solar & lunar eclipses" to "eclipses",
            "Equinoxes & solstices" to "seasons", "All sky events" to "sky-events", "Wheel of the Year" to "sabbats",
        ).forEach { list += Feed(t(it.first), "https://www.cyclecalcs.com/calendar/${it.second}.ics", "CycleCalcs", "ZODIAC") }
        if (country == "NL") {
            list += aa("Week numbers", "weeknummers", "OTHER")
            list += aa("Day numbers", "dagnummers", "OTHER")
            list += aa("Dutch public & special holidays", "feestdagen", "OTHER")
        }
        return list
    }

    private const val FB = "matchcalendar.football"
    private fun comp(name: String, slug: String, site: String? = null) =
        Feed(name, "https://matchcalendar.football/competition/$slug/$slug.ics?src=competition", FB, "SPORTS", site)
    private fun club(name: String, slug: String, site: String) =
        Feed(name, "https://matchcalendar.football/team/$slug/$slug.ics?src=team", FB, "SPORTS", site)

    val motorsport get() = listOf(
        Feed(t("Formula 1 · all sessions"), "https://agenda-abonnement.nl/formule1.ics", "agenda-abonnement.nl", "SPORTS", "formula1.com"),
        Feed(t("Formula 1 · races & qualifying"), "https://agenda-abonnement.nl/formula1.ics", "agenda-abonnement.nl", "SPORTS", "formula1.com"),
    )

    fun competitions(country: String): List<Feed> {
        val global = listOf(comp("UEFA Champions League", "champions-league", "uefa.com"))
        return when (country) {
            "NL" -> listOf(comp("Eredivisie", "eredivisie", "eredivisie.nl"), comp("KNVB Beker", "knvb-beker", "knvb.nl")) + global
            "GB" -> listOf(comp("Premier League", "premier-league", "premierleague.com"), comp("EFL Championship", "championship")) + global
            "DE" -> listOf(comp("Bundesliga", "bundesliga", "bundesliga.com")) + global
            "ES" -> listOf(comp("La Liga", "la-liga", "laliga.com")) + global
            "IT" -> listOf(comp("Serie A", "serie-a")) + global
            "FR" -> listOf(comp("Ligue 1", "ligue-1")) + global
            "PT" -> listOf(comp("Primeira Liga", "primeira-liga")) + global
            "TR" -> listOf(comp("Süper Lig", "super-lig")) + global
            "US", "CA" -> listOf(comp("Major League Soccer", "major-league-soccer")) + global
            else -> global
        }
    }

    fun clubs(country: String): List<Feed> = when (country) {
        "NL" -> listOf(
            club("Ajax", "ajax", "ajax.nl"), club("PSV Eindhoven", "psv-eindhoven", "psv.nl"), club("Feyenoord", "feyenoord", "feyenoord.com"),
            club("NEC Nijmegen", "nec-nijmegen", "necnijmegen.nl"), club("AZ Alkmaar", "az-alkmaar", "az.nl"), club("FC Twente", "twente", "fctwente.nl"),
            club("FC Utrecht", "utrecht", "fcutrecht.nl"), club("FC Groningen", "groningen", "fcgroningen.nl"), club("SC Heerenveen", "heerenveen", "sc-heerenveen.nl"),
            club("Sparta Rotterdam", "sparta-rotterdam", "sparta-rotterdam.nl"), club("Go Ahead Eagles", "go-ahead-eagles", "ga-eagles.nl"),
            club("PEC Zwolle", "pec-zwolle", "peczwolle.nl"), club("Fortuna Sittard", "fortuna-sittard", "fortunasittard.nl"),
            club("ADO Den Haag", "ado-den-haag", "adodenhaag.nl"), club("Excelsior", "excelsior", "sbvexcelsior.nl"), club("Willem II", "willem-ii", "willem-ii.nl"),
            club("Cambuur", "cambuur", "cambuur.nl"), club("Telstar", "telstar", "sctelstar.nl"),
        )
        "GB" -> listOf(
            club("Arsenal", "arsenal", "arsenal.com"), club("Chelsea", "chelsea", "chelseafc.com"), club("Liverpool", "liverpool", "liverpoolfc.com"),
            club("Manchester United", "manchester-united", "manutd.com"), club("Manchester City", "manchester-city", "mancity.com"),
            club("Tottenham Hotspur", "tottenham-hotspur", "tottenhamhotspur.com"), club("Newcastle United", "newcastle-united", "newcastleunited.com"),
            club("Aston Villa", "aston-villa", "avfc.co.uk"), club("Everton", "everton", "evertonfc.com"), club("Leeds United", "leeds", "leedsunited.com"),
        )
        "DE" -> listOf(
            club("Bayern München", "bayern-munchen", "fcbayern.com"), club("Borussia Dortmund", "borussia-dortmund", "bvb.de"),
            club("Bayer Leverkusen", "bayer-leverkusen", "bayer04.de"), club("RB Leipzig", "rb-leipzig", "rbleipzig.com"),
            club("Eintracht Frankfurt", "eintracht-frankfurt", "eintracht.de"), club("VfB Stuttgart", "vfb-stuttgart", "vfb.de"),
        )
        "ES" -> listOf(
            club("Real Madrid", "real-madrid", "realmadrid.com"), club("FC Barcelona", "barcelona", "fcbarcelona.com"),
            club("Atlético Madrid", "atletico-madrid", "atleticodemadrid.com"), club("Athletic Club", "athletic-club", "athletic-club.eus"),
            club("Real Sociedad", "real-sociedad", "realsociedad.eus"), club("Villarreal", "villarreal", "villarrealcf.es"),
        )
        "IT" -> listOf(
            club("Inter", "inter", "inter.it"), club("AC Milan", "ac-milan", "acmilan.com"), club("Juventus", "juventus", "juventus.com"),
            club("AS Roma", "roma", "asroma.com"), club("Napoli", "napoli", "sscnapoli.it"), club("Lazio", "lazio", "sslazio.it"),
        )
        "FR" -> listOf(
            club("Paris Saint-Germain", "paris-saint-germain", "psg.fr"), club("Olympique Marseille", "marseille", "om.fr"),
            club("Olympique Lyon", "lyon", "ol.fr"), club("AS Monaco", "monaco", "asmonaco.com"), club("LOSC Lille", "lille", "losc.fr"),
        )
        "PT" -> listOf(club("Benfica", "benfica", "slbenfica.pt"), club("FC Porto", "fc-porto", "fcporto.pt"), club("Sporting CP", "sporting-cp", "sporting.pt"), club("Braga", "braga", "scbraga.pt"))
        "TR" -> listOf(club("Galatasaray", "galatasaray", "galatasaray.org"), club("Fenerbahçe", "fenerbahce", "fenerbahce.org"), club("Beşiktaş", "besiktas", "bjk.com.tr"), club("Trabzonspor", "trabzonspor", "trabzonspor.org.tr"))
        "US", "CA" -> listOf(
            club("Los Angeles FC", "los-angeles-fc", "lafc.com"), club("Inter Miami", "inter-miami", "intermiamicf.com"),
            club("LA Galaxy", "los-angeles-galaxy", "lagalaxy.com"), club("Seattle Sounders", "seattle-sounders", "soundersfc.com"),
            club("New York City FC", "new-york-city", "newyorkcityfc.com"), club("Toronto FC", "toronto-fc", "torontofc.ca"),
            club("Vancouver Whitecaps", "vancouver-whitecaps", "whitecapsfc.com"),
        )
        else -> emptyList()
    }
}
