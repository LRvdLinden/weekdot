import nl.lrvdlinden.weekdot.core.QuickParse;
import java.time.LocalDateTime;

public class QuickParseTest {
    static int fail = 0, ok = 0;
    // now: Monday 14 December 2026, 16:00
    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 16, 0);

    static void t(String in, String start, String end, boolean allDay, String title, String loc, String notes) {
        t(in, start, end, allDay, title, loc, notes, false);
    }

    static void t(String in, String start, String end, boolean allDay, String title, String loc, String notes, boolean us) {
        QuickParse.Result r = QuickParse.parse(in, NOW, 60, us);
        String gs = r.start == null ? "-" : r.start.toString();
        String ge = r.end == null ? "-" : r.end.toString();
        boolean good = gs.equals(start) && (end == null || ge.equals(end)) && r.allDay == allDay && r.title.equals(title)
            && (loc == null || r.location.equals(loc)) && (notes == null || r.notes.equals(notes));
        if (good) ok++; else {
            fail++;
            System.out.println("FAIL: " + in.replace("\n", "\\n"));
            System.out.println("   got  start=" + gs + " end=" + ge + " allDay=" + r.allDay + " title=[" + r.title + "] loc=[" + r.location + "] notes=[" + r.notes.replace("\n", "\\n") + "] emoji=[" + r.emoji + "]");
            System.out.println("   want start=" + start + " end=" + end + " allDay=" + allDay + " title=[" + title + "] loc=[" + loc + "] notes=[" + notes + "]");
        }
    }

    public static void main(String[] a) {
        t("Hoi allemaal! Zaterdag de 20e om 3 uur de verjaardag van oma, bij tante Ria in Deventer 🎂 neem wat te drinken mee",
          "2026-12-20T15:00", null, false, "Verjaardag van oma", "Tante Ria in Deventer", "Neem wat te drinken mee");
        t("Lunch met Sam morgen om 13:00", "2026-12-15T13:00", "2026-12-15T14:00", false, "Lunch met Sam", "", "");
        t("Lunch with Tom next Wednesday at 12pm", "2026-12-16T12:00", null, false, "Lunch with Tom", "", "");
        t("Lunch with Tom next Wednesday at 12pm at Cafe Luca", "2026-12-16T12:00", null, false, "Lunch with Tom", "Cafe Luca", "");
        t("Tandarts in Apeldoorn vrijdag 9:30", "2026-12-18T09:30", null, false, "Tandarts", "Apeldoorn", "");
        t("Verjaardag oma 20 december", "2026-12-20T00:00", null, true, "Verjaardag oma", "", "");
        t("Etentje bij Loetje vrijdag 19:00", "2026-12-18T19:00", null, false, "Etentje", "Loetje", "");
        t("Kerstdiner 25-12 18:00-22:00", "2026-12-25T18:00", "2026-12-25T22:00", false, "Kerstdiner", "", "");
        t("Vergadering van 3 tot 5", "2026-12-14T15:00", "2026-12-14T17:00", false, "Vergadering", "", "");
        t("Meeting 3-5pm tomorrow", "2026-12-15T15:00", "2026-12-15T17:00", false, "Meeting", "", "");
        t("Zwemmen vanavond", "2026-12-14T19:00", null, false, "Zwemmen", "", "");
        t("Kapper morgenochtend half 10", "2026-12-15T09:30", null, false, "Kapper", "", "");
        t("Arzt am 22. Dezember um 10 Uhr", "2026-12-22T10:00", null, false, "Arzt", "", "");
        t("Termin Freitag 15 Uhr bei Dr. Müller", "2026-12-18T15:00", null, false, "Termin", "Dr. Müller", "");
        t("Dîner chez Paul samedi à 20h", "2026-12-19T20:00", null, false, "Dîner", "Paul", "");
        t("Cena con Ana el viernes a las 9 de la noche", "2026-12-18T21:00", null, false, "Cena con Ana", "", "");
        t("Oud en nieuw 31/12", "2026-12-31T00:00", null, true, "Oud en nieuw", "", "");
        t("Nieuwjaarsborrel 3 januari 16:00", "2027-01-03T16:00", null, false, "Nieuwjaarsborrel", "", "");
        t("Sollicitatie 5 jan", "2027-01-05T00:00", null, true, "Sollicitatie", "", "");
        t("Dentist December 28th at 2:30 pm", "2026-12-28T14:30", null, false, "Dentist", "", "");
        t("Dentist 12/28 2:30pm", "2026-12-28T14:30", null, false, "Dentist", "", "", true);
        t("Voetbaltraining donderdagavond", "2026-12-17T19:00", null, false, "Voetbaltraining", "", "");
        t("Bowlen za 19 dec 20:00", "2026-12-19T20:00", null, false, "Bowlen", "", "");
        t("Hey! Are you free on the 23rd? Drinks at The Anchor at 8 pm", "2026-12-23T20:00", null, false, "Drinks", "The Anchor", "Are you free");
        t("Boodschappen", "-", null, false, "Boodschappen", "", "");
        t("Afspraak 20.12. 14.30 uur", "2026-12-20T14:30", null, false, "Afspraak", "", "");
        t("Call met klant om 15.30", "2026-12-14T15:30", null, false, "Call met klant", "", "");
        t("Ontbijt om 8", "2026-12-15T08:00", null, false, "Ontbijt", "", "");
        t("Yoga maandag", "2026-12-14T00:00", null, true, "Yoga", "", "");
        t("Yoga volgende maandag", "2026-12-21T00:00", null, true, "Yoga", "", "");
        t("Beste buren,\nVolgende week zaterdag de 2e om 14:00 is de nieuwjaarsborrel in het Buurthuis.\nGraag een hapje meenemen!\nGroet, Léon",
          "2027-01-02T14:00", null, false, "Nieuwjaarsborrel", "Buurthuis", "Graag een hapje meenemen\nGroet, Léon");
        t("Borrel tussen 4 en 6", "2026-12-14T16:00", "2026-12-14T18:00", false, "Borrel", "", "");
        t("Etentje volgende week", "2026-12-21T00:00", null, true, "Etentje", "", "");
        t("Training 10-12 uur zaterdag", "2026-12-19T10:00", "2026-12-19T12:00", false, "Training", "", "");
        t("Afspraak met Dr. Jansen dinsdag 11:15", "2026-12-15T11:15", null, false, "Afspraak met Dr. Jansen", "", "");
        t("Bring a dish! Potluck Saturday 6pm at Lisa's place", "2026-12-19T18:00", null, false, "Potluck", "Lisa's place", "Bring a dish");
        t("Hardlopen 6:30 morgen", "2026-12-15T06:30", null, false, "Hardlopen", "", "");
        t("Film om 21.15 in Pathé", "2026-12-14T21:15", null, false, "Film", "Pathé", "");
        t("Bel mama", "-", null, false, "Bel mama", "", "");
        t("Lunch met 4 personen morgen", "2026-12-15T00:00", null, true, "Lunch met 4 personen", "", "");
        t("Kerstmarkt in de stad zaterdagmiddag", "2026-12-19T14:00", null, false, "Kerstmarkt in de stad", "", "");
        System.out.println(ok + " ok, " + fail + " failed");
    }
}
