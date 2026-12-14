package nl.lrvdlinden.weekdot.core;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Quick Add recognition (1.1.2), without AI. Finds the date, time, place, title and notes in a typed sentence or in a
 * pasted message ("Hoi allemaal! Zaterdag de 20e om 3 uur de verjaardag van oma, bij tante Ria in Deventer").
 * Knows Dutch, English, German, French and Spanish words. The same rules are in QuickAddParser.swift; keep both equal.
 */
public final class QuickParse {

    public static final class Result {
        public String title = "";
        public String location = "";
        public String notes = "";
        public String emoji = "";
        public LocalDateTime start;
        public LocalDateTime end;
        public boolean allDay;
        /** False when no date or time was recognised (the caller uses its own start). */
        public boolean found;
    }

    private QuickParse() {}

    private static final String L = "(?<![\\p{L}\\p{N}])";
    private static final String R = "(?![\\p{L}\\p{N}])";
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final char MASK = '\u0001';

    // ------------------------------------------------------------------ words

    private static final Map<String, Integer> WEEKDAYS = new HashMap<>();
    private static final Map<String, Integer> MONTHS = new HashMap<>();

    private static void wd(int day, String... names) { for (String n : names) WEEKDAYS.put(n, day); }
    private static void mo(int m, String... names) { for (String n : names) MONTHS.put(n, m); }

    static {
        wd(1, "monday", "maandag", "montag", "lundi", "lunes");
        wd(2, "tuesday", "dinsdag", "dienstag", "mardi", "martes");
        wd(3, "wednesday", "woensdag", "mittwoch", "mercredi", "miércoles", "miercoles");
        wd(4, "thursday", "donderdag", "donnerstag", "jeudi", "jueves");
        wd(5, "friday", "vrijdag", "freitag", "vendredi", "viernes");
        wd(6, "saturday", "zaterdag", "samstag", "sonnabend", "samedi", "sábado", "sabado");
        wd(7, "sunday", "zondag", "sonntag", "dimanche", "domingo");
        mo(1, "january", "januari", "januar", "jänner", "janvier", "enero", "jan");
        mo(2, "february", "februari", "februar", "février", "fevrier", "febrero", "feb", "febr");
        mo(3, "march", "maart", "märz", "maerz", "mars", "marzo", "mar", "mrt", "mär");
        mo(4, "april", "avril", "abril", "apr", "avr");
        mo(5, "may", "mei", "mai", "mayo");
        mo(6, "june", "juni", "juin", "junio", "jun");
        mo(7, "july", "juli", "juillet", "julio", "jul");
        mo(8, "august", "augustus", "août", "aout", "agosto", "aug");
        mo(9, "september", "septembre", "septiembre", "setiembre", "sep", "sept");
        mo(10, "october", "oktober", "octobre", "octubre", "oct", "okt");
        mo(11, "november", "novembre", "noviembre", "nov");
        mo(12, "december", "dezember", "décembre", "decembre", "diciembre", "dec", "dez", "déc", "dic");
    }

    private static final Map<String, Integer> SHORT_WEEKDAYS = new HashMap<>();
    static {
        String[][] s = {
            {"1", "ma", "mon", "mo", "lun"}, {"2", "di", "tue", "tues", "mar"}, {"3", "wo", "wed", "mi", "mer", "mié"},
            {"4", "do", "thu", "thur", "thurs", "jeu", "jue"}, {"5", "vr", "fri", "fr", "ven", "vie"},
            {"6", "za", "sat", "sa", "sam", "sáb"}, {"7", "zo", "sun", "so", "dim", "dom"},
        };
        for (String[] row : s) for (int i = 1; i < row.length; i++) SHORT_WEEKDAYS.put(row[i], Integer.parseInt(row[0]));
    }

    private static String alternation(java.util.Set<String> words) {
        List<String> list = new ArrayList<>(words);
        list.sort((a, b) -> b.length() - a.length());
        StringBuilder sb = new StringBuilder();
        for (String w : list) { if (sb.length() > 0) sb.append('|'); sb.append(Pattern.quote(w)); }
        return sb.toString();
    }

    // ------------------------------------------------------------------ patterns

    /** today / tomorrow / the day after, with Dutch compounds that also say the part of the day. */
    private static final String[][] RELATIVE = {
        {"morgenochtend", "1", "m"}, {"morgenmiddag", "1", "a"}, {"morgenavond", "1", "e"},
        {"vanochtend", "0", "m"}, {"vanmorgen", "0", "m"}, {"vanmiddag", "0", "a"}, {"vanavond", "0", "e"},
        {"tonight", "0", "e"}, {"this evening", "0", "e"}, {"this afternoon", "0", "a"}, {"this morning", "0", "m"},
        {"heute abend", "0", "e"}, {"heute nachmittag", "0", "a"}, {"heute morgen", "0", "m"}, {"ce soir", "0", "e"},
        {"tomorrow morning", "1", "m"}, {"tomorrow afternoon", "1", "a"}, {"tomorrow evening", "1", "e"},
        {"morgen früh", "1", "m"}, {"morgen abend", "1", "e"}, {"morgen nachmittag", "1", "a"},
        {"day after tomorrow", "2", ""}, {"overmorgen", "2", ""}, {"übermorgen", "2", ""}, {"uebermorgen", "2", ""},
        {"après-demain", "2", ""}, {"apres-demain", "2", ""}, {"pasado mañana", "2", ""},
        {"today", "0", ""}, {"vandaag", "0", ""}, {"heute", "0", ""}, {"aujourd'hui", "0", ""}, {"hoy", "0", ""},
        {"tomorrow", "1", ""}, {"morgen", "1", ""}, {"demain", "1", ""}, {"mañana", "1", ""},
    };
    private static final Pattern RELATIVE_P;
    static {
        StringBuilder sb = new StringBuilder();
        List<String[]> rel = new ArrayList<>(java.util.Arrays.asList(RELATIVE));
        rel.sort((a, b) -> b[0].length() - a[0].length());
        for (String[] r : rel) { if (sb.length() > 0) sb.append('|'); sb.append(Pattern.quote(r[0])); }
        RELATIVE_P = Pattern.compile(L + "(" + sb + ")" + R, FLAGS);
    }

    private static final String MONTH_ALT = alternation(MONTHS.keySet());
    private static final String ORD = "(?:e|ste|de|th|st|nd|rd|er)";
    private static final String YEAR = "(?:,?\\s+(?:de\\s+)?(\\d{4}))?";
    /** 20 december, 20e december, 20. Dezember, 1er janvier, 20 de diciembre (de 2026) */
    private static final Pattern DAY_MONTH = Pattern.compile(
        L + "(?:(?:on|op|am|le|el)\\s+)?(?:(?:de|the|den)\\s+)?(\\d{1,2})(?:" + ORD + "|\\.)?\\s*(?:de\\s+|of\\s+)?(" + MONTH_ALT + ")\\.?" + YEAR + R, FLAGS);
    /** December 20th, Dec 20, 2026 */
    private static final Pattern MONTH_DAY = Pattern.compile(
        L + "(" + MONTH_ALT + ")\\.?\\s+(?:the\\s+)?(\\d{1,2})(?:st|nd|rd|th)?" + YEAR + R, FLAGS);
    /** 20-12, 20/12, 20.12., 20-12-2026 */
    private static final Pattern NUMERIC = Pattern.compile(
        L + "(\\d{1,2})([-/.])(\\d{1,2})(?:\\2(\\d{4}|\\d{2}))?(\\.)?(?![\\p{N}:])", FLAGS);
    /** de 20e, the 20th, on the 20th, am 20. */
    private static final Pattern DAY_ONLY = Pattern.compile(
        L + "(?:(?:(?:on|op|le|el)\\s+)?(?:de|the|den)\\s+)?(\\d{1,2})" + ORD + R + "|" + L + "(?:den|am)\\s+(\\d{1,2})\\.", FLAGS);
    private static final String NEXT_WORDS = "next|volgende|nächsten|nächste|naechsten|naechste";
    private static final String NEAR_WORDS = "on|op|am|le|el|this|deze|coming|komende|aanstaande|diesen|kommenden|ce";
    private static final String PART_SUFFIX = "(ochtend|middag|avond|nacht|morgen|vormittag|nachmittag|abend)?";
    private static final Pattern WEEKDAY = Pattern.compile(
        L + "(?:(" + NEXT_WORDS + "|" + NEAR_WORDS + "|el próximo|el proximo|próximo|proximo)\\s+)?(" + alternation(WEEKDAYS.keySet()) + ")"
            + PART_SUFFIX + "(?:\\s+(a\\.s\\.|aanstaande|prochain|próximo|proximo|que viene))?" + R + "(?:\\s*,)?", FLAGS);
    private static final Pattern WEEKDAY_SHORT = Pattern.compile(
        L + "(" + alternation(SHORT_WEEKDAYS.keySet()) + ")\\.?(?=\\s*\\d)", FLAGS);

    private static final String PRE = "(?:(?:om|at|um|à|a las|a la|vers|rond|around|tegen|van|vanaf|from|von|ab)\\s+)?";
    private static final String AMPM = "(?:\\s*([ap])\\.?\\s?m\\.?(?![\\p{L}]))";
    private static final Pattern TIME_COLON = Pattern.compile(
        L + PRE + "(\\d{1,2})[:.](\\d{2})(?![\\p{N}])" + AMPM + "?(?:\\s*(?:uur|u|h|uhr)" + R + ")?", FLAGS);
    private static final Pattern TIME_UNIT = Pattern.compile(
        L + PRE + "(\\d{1,2})\\s*(?:uur|u|h|uhr|heures?)(?:\\s*(\\d{2}))?" + R, FLAGS);
    private static final Pattern TIME_AMPM = Pattern.compile(L + PRE + "(\\d{1,2})" + AMPM, FLAGS);
    private static final Pattern TIME_HALF = Pattern.compile(L + "(?:om\\s+)?half\\s+(\\d{1,2})" + R + "(?:\\s*(?:uur|u)" + R + ")?", FLAGS);
    private static final Pattern TIME_BARE = Pattern.compile(
        L + "(?:om|at|um|à|a las|a la|vers|rond|around|tegen)\\s+(\\d{1,2})(?![\\p{L}\\p{N}]|[:.]\\d)", FLAGS);
    /** van 3 tot 5, from 3 to 5, tussen 3 en 5 */
    private static final Pattern TIME_RANGE_WORD = Pattern.compile(
        L + "(?:van|from|von|vanaf|tussen|between)\\s+(\\d{1,2})(?:[:.](\\d{2}))?(?=\\s*(?:-|–|—|tot|to|until|till|bis|en|and)\\s*\\d)", FLAGS);
    /** 3-5pm, 10-12 uur */
    private static final Pattern TIME_RANGE_UNIT = Pattern.compile(
        L + "(\\d{1,2})(?:[:.](\\d{2}))?(?=\\s*(?:-|–|—)\\s*\\d{1,2}(?:[:.]\\d{2})?\\s*(?:[ap]\\.?\\s?m|uur|u|h|uhr)(?![\\p{L}]))", FLAGS);
    private static final Pattern NEXT_WEEK = Pattern.compile(
        L + "(volgende week|next week|nächste woche|naechste woche|la semaine prochaine|semaine prochaine|la próxima semana|la semana que viene)" + R, FLAGS);
    private static final Pattern RANGE_END = Pattern.compile(
        "\\s*(?:-|–|—|tot|to|until|till|t/m|bis|à|hasta|en|and)\\s*(\\d{1,2})(?:[:.h](\\d{2}))?" + AMPM + "?(?:\\s*(?:uur|u|h|uhr)" + R + ")?(?![\\p{N}])", FLAGS);
    private static final Pattern PART = Pattern.compile(
        L + "(?:(?:'s|in de|in the|am|le|la|por la|en la|de la|tussen de)\\s*)?('?s?avonds?|evening|abends?|soir|noche|'?s?middags?|afternoon|nachmittags?|après-midi|apres-midi|tarde|'?s?ochtends?|morning|morgens|vormittags?|matin)" + R, FLAGS);

    private static final Pattern ABBREVIATION = Pattern.compile(
        L + "(dr|mr|mrs|ms|st|prof|ir|ing|mw|dhr|nr|ca|bv|evt|zgn|ong|vs|etc|jr|sr)$", FLAGS);
    private static final Pattern GREETING = Pattern.compile(
        "^(hoi|hi|hey|hallo|hello|hoihoi|dag|beste|lieve|dear|liebe|lieber|hola|salut|bonjour|goedemorgen|goedemiddag|goedenavond|good morning|good afternoon|guten tag|moi|yo|hee|heey)" + R, FLAGS);
    private static final Pattern LOCATION = Pattern.compile(
        L + "(bij|bei|chez|at|in|im|@)\\s+", FLAGS);
    private static final Pattern LOCATION_STOP = Pattern.compile(
        L + "(om|met|with|mit|avec|con|voor|for|für|pour|and|und|et|naar|to|from|vanaf)" + R, FLAGS);
    private static final Pattern LEAD_WORDS = Pattern.compile(
        "^(?:(?:en|and|und|et|y|op|on|am|om|at|is|zijn|we|wij|er|there|it's|het|de|een|the|a|an|der|die|das|le|la|les|el|los|las)\\s+)+", FLAGS);
    private static final Pattern TRAIL_WORDS = Pattern.compile(
        "(?:\\s+(?:en|and|und|et|y|op|on|am|om|at|van|from|vanaf|voor|for|de|het|the|is|zijn|in|bij|met|with|tot))+$", FLAGS);

    // ------------------------------------------------------------------ parsing

    private static final class Span {
        final int start, end;
        Span(int s, int e) { start = s; end = e; }
    }

    private static boolean free(boolean[] used, int s, int e) {
        for (int i = s; i < e; i++) if (used[i]) return false;
        return true;
    }

    private static void take(boolean[] used, List<Span> spans, int s, int e) {
        for (int i = s; i < e; i++) used[i] = true;
        spans.add(new Span(s, e));
    }

    /** First match of [p] in [s] that does not touch an already used part. */
    private static Matcher first(Pattern p, String s, boolean[] used) {
        Matcher m = p.matcher(s);
        while (m.find()) {
            if (m.end() > m.start() && free(used, m.start(), m.end())) return m;
        }
        return null;
    }

    private static boolean isEmoji(int cp) {
        return (cp >= 0x1F000 && cp <= 0x1FAFF) || (cp >= 0x2600 && cp <= 0x27BF) || (cp >= 0x2B00 && cp <= 0x2BFF)
            || cp == 0x200D || cp == 0xFE0F || cp == 0x20E3;
    }

    /**
     * @param monthFirst numeric dates as month/day (United States) instead of day/month.
     */
    public static Result parse(String text, LocalDateTime now, int durationMinutes, boolean monthFirst) {
        Result r = new Result();
        if (text == null) return r;
        // emoji: the first one becomes the event's emoji, all of them become a clause break
        StringBuilder sb = new StringBuilder();
        StringBuilder emoji = new StringBuilder();
        boolean inEmoji = false, emojiDone = false;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            int n = Character.charCount(cp);
            boolean skin = cp >= 0x1F3FB && cp <= 0x1F3FF;
            if (isEmoji(cp) || (inEmoji && skin)) {
                if (!emojiDone) emoji.appendCodePoint(cp);
                for (int k = 0; k < n; k++) sb.append(';');
                inEmoji = true;
            } else {
                if (inEmoji && emoji.length() > 0) emojiDone = true;
                inEmoji = false;
                sb.append(text, i, i + n);
            }
            i += n;
        }
        r.emoji = emoji.toString().replace("\u200D", "").isEmpty() ? "" : emoji.toString();
        String s = sb.toString().replace('\r', '\n');
        boolean[] used = new boolean[s.length()];
        List<Span> spans = new ArrayList<>();
        LocalDate today = now.toLocalDate();

        // ---- dates
        int relDays = -1;
        String part = "";
        Matcher m = first(RELATIVE_P, s, used);
        if (m != null) {
            String w = m.group(1).toLowerCase(Locale.ROOT);
            for (String[] rel : RELATIVE) if (rel[0].equals(w)) { relDays = Integer.parseInt(rel[1]); part = rel[2]; break; }
            take(used, spans, m.start(), m.end());
        }
        int day = -1, month = -1, year = -1;
        m = first(DAY_MONTH, s, used);
        if (m != null && MONTHS.containsKey(m.group(2).toLowerCase(Locale.ROOT))) {
            day = Integer.parseInt(m.group(1)); month = MONTHS.get(m.group(2).toLowerCase(Locale.ROOT));
            if (m.group(3) != null) year = Integer.parseInt(m.group(3));
            take(used, spans, m.start(), m.end());
        } else {
            m = first(MONTH_DAY, s, used);
            if (m != null && MONTHS.containsKey(m.group(1).toLowerCase(Locale.ROOT))) {
                month = MONTHS.get(m.group(1).toLowerCase(Locale.ROOT)); day = Integer.parseInt(m.group(2));
                if (m.group(3) != null) year = Integer.parseInt(m.group(3));
                take(used, spans, m.start(), m.end());
            }
        }
        if (day < 0) {
            Matcher nm = NUMERIC.matcher(s);
            while (nm.find()) {
                if (!free(used, nm.start(), nm.end())) continue;
                String sep = nm.group(2);
                boolean hasYear = nm.group(4) != null;
                if (sep.equals(".") && !hasYear && nm.group(5) == null) continue;      // 15.30 is a time
                String after = s.substring(nm.end());
                if (after.matches("(?is)^\\s*(uur|u|h|uhr|am|pm)(?![\\p{L}]).*")) continue;   // 10-12 uur is a range
                String before = s.substring(0, nm.start()).toLowerCase(Locale.ROOT);
                if (sep.equals("-") && before.matches("(?s).*(van|from|von|om|at)\\s+$")) continue;
                int a = Integer.parseInt(nm.group(1)), b = Integer.parseInt(nm.group(3));
                int d = monthFirst ? b : a, mo = monthFirst ? a : b;
                if (mo < 1 || mo > 12 || d < 1 || d > 31) continue;
                day = d; month = mo;
                if (hasYear) { year = Integer.parseInt(nm.group(4)); if (year < 100) year += 2000; }
                int end = nm.end();
                if (nm.group(5) != null && !hasYear) end = nm.end(); // keep the trailing dot of 20.12.
                take(used, spans, nm.start(), end);
                break;
            }
        }
        if (day < 0) {
            m = first(DAY_ONLY, s, used);
            if (m != null) {
                String g = m.group(1) != null ? m.group(1) : m.group(2);
                int d = Integer.parseInt(g);
                if (d >= 1 && d <= 31) { day = d; take(used, spans, m.start(), m.end()); }
            }
        }
        int weekday = -1;
        boolean next = false, nextWeek = false;
        m = first(NEXT_WEEK, s, used);
        if (m != null) { nextWeek = true; take(used, spans, m.start(), m.end()); }
        m = first(WEEKDAY, s, used);
        if (m != null) {
            weekday = WEEKDAYS.get(m.group(2).toLowerCase(Locale.ROOT));
            String mod = m.group(1) == null ? "" : m.group(1).toLowerCase(Locale.ROOT);
            next = mod.matches(NEXT_WORDS);
            if (m.group(3) != null && part.isEmpty()) part = partOf(m.group(3));
            take(used, spans, m.start(), m.end());
        } else {
            m = first(WEEKDAY_SHORT, s, used);
            if (m != null) {
                weekday = SHORT_WEEKDAYS.get(m.group(1).toLowerCase(Locale.ROOT));
                take(used, spans, m.start(), m.end());
            }
        }

        // ---- time
        int hour = -1, minute = 0;
        boolean ampm = false;
        int timeEnd = -1;
        int kind = -1, bestStart = -1, bestEnd = -1;
        Pattern[] timePatterns = {TIME_COLON, TIME_UNIT, TIME_AMPM, TIME_HALF, TIME_BARE, TIME_RANGE_WORD, TIME_RANGE_UNIT};
        for (int k = 0; k < timePatterns.length; k++) {
            Matcher tm = timePatterns[k].matcher(s);
            while (tm.find()) {
                if (!free(used, tm.start(), tm.end())) continue;
                if (!validTime(k, tm)) continue;
                if (kind < 0 || tm.start() < bestStart || (tm.start() == bestStart && tm.end() > bestEnd)) {
                    kind = k; bestStart = tm.start(); bestEnd = tm.end();
                }
                break;
            }
        }
        Matcher best = kind < 0 ? null : copy(timePatterns[kind], s, bestStart);
        if (best != null) {
            switch (kind) {
                case 0: hour = Integer.parseInt(best.group(1)); minute = Integer.parseInt(best.group(2));
                    if (best.group(3) != null) { hour = applyAmPm(hour, best.group(3)); ampm = true; } break;
                case 1: hour = Integer.parseInt(best.group(1)); minute = best.group(2) == null ? 0 : Integer.parseInt(best.group(2)); break;
                case 2: hour = applyAmPm(Integer.parseInt(best.group(1)), best.group(2)); ampm = true; break;
                case 3: hour = Integer.parseInt(best.group(1)) - 1; minute = 30; if (hour < 0) hour = 23; break;
                case 5: case 6: hour = Integer.parseInt(best.group(1)); minute = best.group(2) == null ? 0 : Integer.parseInt(best.group(2)); break;
                default: hour = Integer.parseInt(best.group(1)); break;
            }
            timeEnd = best.end();
            take(used, spans, best.start(), best.end());
        }
        int endHour = -1, endMinute = 0;
        boolean endAmpm = false;
        if (hour >= 0) {
            Matcher em = RANGE_END.matcher(s);
            em.region(timeEnd, s.length());
            if (em.lookingAt() && free(used, em.start(), em.end())) {
                int eh = Integer.parseInt(em.group(1));
                int emin = em.group(2) == null ? 0 : Integer.parseInt(em.group(2));
                if (em.group(3) != null) { eh = applyAmPm(eh, em.group(3)); endAmpm = true; }
                if (eh <= 23 && emin <= 59) {
                    endHour = eh; endMinute = emin;
                    take(used, spans, em.start(), em.end());
                    if (!ampm && endAmpm && hour < 12 && hour + 12 <= endHour) { hour += 12; ampm = true; }
                    else if (!ampm && endAmpm) ampm = true;
                }
            }
        }
        if (part.isEmpty()) {
            m = first(PART, s, used);
            if (m != null) { part = partOf(m.group(1)); take(used, spans, m.start(), m.end()); }
        }
        if (hour >= 0 && !ampm) {
            if (hour < 12 && (part.equals("a") || part.equals("e"))) hour += 12;
            else if (part.isEmpty() && hour >= 1 && hour <= 6 && kind != 0) hour += 12;   // "om 3 uur" is in the afternoon, 6:30 stays
        }
        if (endHour >= 0 && !endAmpm && hour >= 0) {
            if (endHour < 12 && (endHour * 60 + endMinute) <= hour * 60 + minute && endHour + 12 <= 23) endHour += 12;
        }
        if (hour < 0 && !part.isEmpty()) hour = part.equals("m") ? 9 : part.equals("a") ? 14 : 19;

        // ---- resolve
        LocalDate date = null;
        if (day > 0 && month > 0) {
            int y = year > 0 ? year : today.getYear();
            date = safeDate(y, month, day);
            if (date != null && year < 0 && date.isBefore(today)) date = safeDate(y + 1, month, day);
        } else if (day > 0) {
            LocalDate first = null;
            for (int i = 0; i < 13 && (first == null || i < 2); i++) {
                LocalDate base = today.withDayOfMonth(1).plusMonths(i);
                LocalDate c = safeDate(base.getYear(), base.getMonthValue(), day);
                if (c == null || c.isBefore(today)) continue;
                if (first == null) first = c;
                if (weekday < 0 || c.getDayOfWeek().getValue() == weekday) { date = c; break; }
            }
            if (date == null) date = first;
        } else if (relDays >= 0) {
            date = today.plusDays(relDays);
        } else if (weekday > 0 && nextWeek) {
            date = today.minusDays(today.getDayOfWeek().getValue() - 1).plusDays(7 + weekday - 1);
        } else if (weekday > 0) {
            int diff = (weekday - today.getDayOfWeek().getValue() + 7) % 7;
            if (diff == 0 && next) diff = 7;
            date = today.plusDays(diff);
        } else if (nextWeek) {
            date = today.plusDays(7);
        }
        if (date == null && hour >= 0) {
            date = today;
            if (LocalTime.of(Math.min(hour, 23), Math.min(minute, 59)).isBefore(now.toLocalTime().minusHours(1)) && now.getHour() >= 1) date = today.plusDays(1);
        }
        r.found = date != null;
        if (date != null) {
            if (hour >= 0 && hour <= 23 && minute <= 59) {
                r.allDay = false;
                r.start = date.atTime(hour, minute);
                if (endHour >= 0) {
                    LocalDateTime e = date.atTime(endHour, endMinute);
                    if (!e.isAfter(r.start)) e = e.plusDays(1);
                    r.end = e;
                } else {
                    r.end = r.start.plusMinutes(Math.max(5, durationMinutes));
                }
            } else {
                r.allDay = true;
                r.start = date.atStartOfDay();
                r.end = r.start;
            }
        }

        // ---- title, place and notes
        char[] masked = s.toCharArray();
        for (Span sp : spans) for (int i = sp.start; i < sp.end; i++) masked[i] = MASK;
        String ms = new String(masked);
        List<int[]> sentences = sentences(ms);
        int mainIndex = -1;
        int firstSpan = Integer.MAX_VALUE;
        for (Span sp : spans) firstSpan = Math.min(firstSpan, sp.start);
        if (bestStart >= 0) firstSpan = bestStart;   // a message: the sentence with the time is the event
        for (int i = 0; i < sentences.size(); i++) {
            int[] se = sentences.get(i);
            if (firstSpan >= se[0] && firstSpan < se[1]) { mainIndex = i; break; }
        }
        List<Integer> skip = new ArrayList<>();
        for (int i = 0; i < sentences.size(); i++) {
            int[] se = sentences.get(i);
            String t = ms.substring(se[0], se[1]).trim();
            if (i != mainIndex && (isGreeting(t) || !hasLetter(t))) skip.add(i);
        }
        if (mainIndex < 0) {
            for (int i = 0; i < sentences.size(); i++) if (!skip.contains(i)) { mainIndex = i; break; }
        }
        List<String> notes = new ArrayList<>();
        if (mainIndex >= 0) {
            int[] se = sentences.get(mainIndex);
            String main = ms.substring(se[0], se[1]);
            // place
            Matcher lm = LOCATION.matcher(main);
            while (lm.find()) {
                int from = lm.end();
                int to = from;
                while (to < main.length() && ",;:!?()\n\u0001".indexOf(main.charAt(to)) < 0) to++;
                String rest = main.substring(from, to);
                Matcher stop = LOCATION_STOP.matcher(rest);
                if (stop.find() && stop.start() > 0) rest = rest.substring(0, stop.start());
                String place = rest.trim();
                String trigger = lm.group(1).toLowerCase(Locale.ROOT);
                if (place.isEmpty() || !Character.isLetterOrDigit(place.codePointAt(0)) && !Character.isLetter(place.codePointAt(0))) continue;
                if (trigger.equals("in") || trigger.equals("im")) {
                    String bare = place.replaceFirst("(?i)^(de|het|der|die|das|the)\\s+", "");
                    if (bare.isEmpty() || !Character.isUpperCase(bare.codePointAt(0))) continue;
                }
                if (trigger.equals("at") && Character.isDigit(place.charAt(0))) continue;
                if (place.split("\\s+").length > 7) continue;
                if (trigger.equals("in") || trigger.equals("im") || trigger.equals("at"))
                    place = place.replaceFirst("(?i)^(de|het|der|die|das|dem|den)\\s+", "");
                r.location = capitalize(place);
                char[] mm = main.toCharArray();
                int placeEnd = from + rest.length();
                for (int i = lm.start(); i < placeEnd; i++) mm[i] = MASK;
                main = new String(mm);
                break;
            }
            List<String> chunks = new ArrayList<>();
            for (String c : main.split("[\u0001,;:()\n]+")) {
                String cleaned = clean(c);
                if (hasLetter(cleaned)) chunks.add(cleaned);
            }
            if (!chunks.isEmpty()) {
                r.title = capitalize(chunks.get(0));
                for (int i = 1; i < chunks.size(); i++) notes.add(capitalize(chunks.get(i)));
            }
        }
        for (int i = 0; i < sentences.size(); i++) {
            if (i == mainIndex || skip.contains(i)) continue;
            int[] se = sentences.get(i);
            String t = ms.substring(se[0], se[1]).replace(MASK, ' ').replace(";", " ").replaceAll("\\s+", " ").trim();
            t = TRAIL_WORDS.matcher(t).replaceFirst("");
            t = t.replaceAll("^[\\p{Punct}\\s]+|[\\s,;:]+$", "");
            if (hasLetter(t)) notes.add(capitalize(t));
        }
        r.notes = String.join("\n", notes);
        if (r.title.length() > 80) r.title = r.title.substring(0, 80).trim();
        return r;
    }

    private static Matcher copy(Pattern p, String s, int at) {
        Matcher m = p.matcher(s);
        m.find(at);
        return m;
    }

    private static boolean validTime(int kind, Matcher m) {
        try {
            int h = Integer.parseInt(m.group(1));
            switch (kind) {
                case 0: return h <= 23 && Integer.parseInt(m.group(2)) <= 59 && (m.group(3) == null || (h >= 1 && h <= 12));
                case 1: return h <= 23 && (m.group(2) == null || Integer.parseInt(m.group(2)) <= 59);
                case 2: return h >= 1 && h <= 12;
                case 3: return h >= 1 && h <= 24;
                case 5: case 6: return h <= 23 && (m.group(2) == null || Integer.parseInt(m.group(2)) <= 59);
                default: return h <= 23;
            }
        } catch (Exception e) {
            return false;
        }
    }

    private static int applyAmPm(int h, String ap) {
        boolean pm = ap.equalsIgnoreCase("p");
        if (h == 12) return pm ? 12 : 0;
        return pm ? h + 12 : h;
    }

    private static String partOf(String w) {
        String x = w.toLowerCase(Locale.ROOT).replace("'", "");
        if (x.startsWith("s") && !x.startsWith("soir")) x = x.substring(1);
        if (x.startsWith("avond") || x.startsWith("evening") || x.startsWith("abend") || x.startsWith("soir") || x.startsWith("noche") || x.startsWith("nacht")) return "e";
        if (x.startsWith("middag") || x.startsWith("afternoon") || x.startsWith("nachmittag") || x.startsWith("après") || x.startsWith("apres") || x.startsWith("tarde")) return "a";
        return "m";
    }

    private static LocalDate safeDate(int y, int m, int d) {
        try { return LocalDate.of(y, m, d); } catch (Exception e) { return null; }
    }

    private static List<int[]> sentences(String s) {
        List<int[]> out = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean brk = c == '\n' || c == '!' || c == '?';
            if (c == '.') {
                boolean prevDigit = i > 0 && Character.isDigit(s.charAt(i - 1));
                boolean nextDigit = i + 1 < s.length() && Character.isDigit(s.charAt(i + 1));
                boolean nextSpace = i + 1 >= s.length() || Character.isWhitespace(s.charAt(i + 1));
                brk = nextSpace && !(prevDigit && nextDigit);
                // a.s. / e.g.: a single letter before the dot is an abbreviation
                if (brk && i >= 1 && Character.isLetter(s.charAt(i - 1)) && (i < 2 || !Character.isLetter(s.charAt(i - 2)))) brk = false;
                if (brk && ABBREVIATION.matcher(s.substring(Math.max(0, i - 5), i)).find()) brk = false;
            }
            if (brk) {
                if (i > start) out.add(new int[]{start, i});
                start = i + 1;
            }
        }
        if (start < s.length()) out.add(new int[]{start, s.length()});
        return out;
    }

    private static boolean isGreeting(String t) {
        if (t.indexOf(MASK) >= 0) return false;
        String x = t.trim();
        if (!GREETING.matcher(x).find()) return false;
        return x.split("\\s+").length <= 4;
    }

    private static boolean hasLetter(String t) {
        for (int i = 0; i < t.length(); i++) if (Character.isLetter(t.charAt(i))) return true;
        return false;
    }

    private static String clean(String c) {
        String x = c.replace(MASK, ' ').replaceAll("\\s+", " ").trim();
        x = x.replaceAll("^[\\s\\-–—…\"'“”‘’.!?]+|[\\s\\-–—…\"'“”‘’.!?]+$", "");
        String before;
        do {
            before = x;
            x = LEAD_WORDS.matcher(x).replaceFirst("");
            if (x.trim().isEmpty()) x = before.replaceAll("^\\s+", "");
            x = TRAIL_WORDS.matcher(x).replaceFirst("");
            x = x.replaceAll("^[\\s\\-–—…\"'“”‘’.!?]+|[\\s\\-–—…\"'“”‘’.!?]+$", "").trim();
        } while (!x.equals(before) && !x.isEmpty());
        if (!hasLetter(x)) return "";
        return x;
    }

    private static String capitalize(String t) {
        if (t.isEmpty()) return t;
        int cp = t.codePointAt(0);
        return new String(Character.toChars(Character.toUpperCase(cp))) + t.substring(Character.charCount(cp));
    }
}
