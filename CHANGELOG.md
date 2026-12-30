## 1.1.5 (build 122) — Weather for your own town

iPhone, iPad and Mac:
- **Fixed**: with a town entered under Settings › Weather (for example Apeldoorn), the weather could stay on "Weather location unavailable". The town was looked up again on every keystroke, so Apple's geocoder refused further lookups for a while, and its real message ("Town not found") was overwritten. Weekdot now waits until you stop typing, looks the town up once and remembers it, tries Maps search when the geocoder fails, and shows the right message.

## 1.1.5 (build 121) — Quarter, photo to event, alarms, invitations, second time zone, Claude

iPhone, iPad, Mac and Android:
- **Quarter view** (Views › Quarter): the three months of the quarter with week numbers and a coloured dot per calendar on busy days; tap a day to open it, the week number to open the week. Settings › Views › Quarter Starts This Week shows 13 weeks from the current week instead.
- **Second Time Zone** (Settings › Views, off by default): a second hour column of its own next to the first in the day, multi-day and week (timeline) views, with a short name above it (e.g. NYC). Both columns have their own width, so the times never overlap; zones with half hours show the minutes.
- **Live time in the time line**: the time capsule on the red line updates at the start of every minute (also in the second zone), and the hour label under it is hidden so they never overlap.
- **Event from a photo or screenshot** (Quick Add › From Photo or Screenshot, plus Take Photo on iPhone and iPad and Choose File on the Mac): the text is read on the device itself (Vision / ML Kit) and then read by Quick Add (and Apple Intelligence for long text).
- **Overlap warning** (Settings › New Events › Warn About Overlapping Events, on by default): saving a new or moved event that overlaps another one asks "Save Anyway?" (events shown as Free, all-day and declined events don't count). Android's Quick Add shows the overlap after saving.
- **Ring as Alarm**: Settings › Notifications › Alarms (per calendar) and Ring as Alarm in an event. iPhone and iPad with iOS 26 and later: a real alarm (AlarmKit) at the alert time, or at the start when the event has no alert, also in Silent mode and Focus; it replaces the notification. Android: an alarm notification with alarm sound that keeps ringing (full screen on the lock screen) until Stop.
- **Respond to Invitation**: when you are invited (not the organiser), the event shows your answer. iPhone and iPad open Apple's event screen with Accept / Maybe / Decline; the Mac opens the event in Calendar; Android answers in Weekdot itself (Accept / Maybe / Decline, sent through the calendar account).

Mac:
- **Claude** (Settings › Claude, off by default): Weekdot as an MCP server for Claude, only on this Mac (127.0.0.1:51207) and only with the secret key. Tools: list_calendars, list_events, search_events, find_free_time, create_event, move_event (no delete). "Make Claude Desktop Extension…" saves Weekdot.mcpb (a small bridge for Claude Desktop with this Mac's key); Claude Code and other MCP apps use the address with "Authorization: Bearer <key>".

## 1.1.5 (build 120) — New Year greeting always on

- The New Year greeting is always on: the switch in Settings is gone (only the system's notification setting for Weekdot turns it off).

## 1.1.5 (build 119) — New Year greeting

- **New Year Greeting** (iPhone, iPad, Mac, Android; Settings › Notifications, on by default): at exactly 00:00 on 1 January, in the device's own time zone and in the app's language, "Happy New Year!" from team Weekdot. Apple: a local notification with floating date components (planned in the last 60 days of the year). Android: an exact alarm (USE_EXACT_ALARM), planned again at start-up, after a reboot and on a time-zone change.

## 1.1.5 (build 118) — Clearer week view

iPhone, iPad, Mac and Android (Settings › Display, all on by default):
- **Half-Hour Lines**: a thin dashed line at every half hour in the day, multi-day and week (timeline) views.
- **Highlight Today**: today's column gets a light tint in the accent colour, also in its header; in the week grid, mini month and month & list views the cell of today is tinted too.
- **Time Line Across All Days**: the red current-time line runs, thinner, over all days in view (strong with the dot on today), with the current time in the hour column.
(Feedback from a WeekCal user.)
- **Today button** (iPhone, iPad, Mac): a "Today" capsule next to the title whenever the period on screen doesn't contain today (Android already had it).
- **Search in one tap**: the search field is active straight away and the keyboard opens (iOS and Android).
- **iPhone Duo**: opened (wide and low inner display), the bottom bar and the navigation bar make room for a slim rail on the right with Settings, Calendars, Views, Add and Search, and a low title row. Other iPhones keep the usual layout.

## 1.1.4 (build 117) — App icons and week number on the icon

iPhone, iPad and Mac:
- **App Icon** (Settings › Display › App Icon): seven icons — Standard (white in light mode, black in dark mode), Night, Red, Blue, Green, Purple and Pink; Blue, Green, Purple and Pink also have a dark and tinted version, like Standard. iPhone and iPad use alternate app icons (iOS shows its short confirmation); the Mac shows the chosen icon in the Dock while Weekdot runs.
- **Badge on App Icon**: Off, Week Number or Day of the Month, as the red badge on the icon (feedback from a tester). The number is set right away and changes at midnight or at the start of the week through silent badge-only notifications, also while Weekdot is closed; they are planned a few changes ahead every time Weekdot plans its alerts. Uses the week settings of Weekdot (first weekday). Asks for badge permission when turned on; 4 of the 64 notification slots are kept for it.

Android:
- **App Icon** (Settings › Views › App Icon): the same seven icons, through launcher aliases. Android has no number badges for apps, so no week number on the icon there.

## 1.1.3 (build 116) — Attachments

iPhone, iPad and Mac:
- **Attachments** in the event screen: add a file (Files), a photo, a new photo or a scanned document (iPhone and iPad) to any event, for example a ticket or a PDF. Tap to open it with Quick Look, share or delete it from its menu. Stored with Weekdot's own data and synced through iCloud (CloudKit), max. 25 MB per file. Only visible in Weekdot, not in other calendar apps. For a repeating event they belong to the whole series.
- **Attachments in Calendar**: for Apple Calendar events (not subscriptions or birthdays) a row opens Apple's own event screen, which shows and adds the attachments Apple Calendar keeps with the event; EventKit does not give these to other apps. On the Mac it opens the event in Calendar.
- **Settings › Attachments**: number of files, storage used, and removing the attachments of deleted events.
- Camera permission text added (only asked when you take a photo or scan).

Android:
- **Attachments** in the event screen: a file, a photo or a new photo, opened with the app that fits. Stored on the device only. **Settings › Attachments** with storage and clean-up.

Note: new CloudKit record type `CD_WDAttachment`. Run a development build once, then deploy the schema to Production in the CloudKit Console before the App Store build.

## 1.1.2 (build 115) — History on Homey

iPhone, iPad, Mac and Android:
- **History on Homey** (Settings › Homey): Off, 7, 14 or 30 days (default 7). Weekdot also sends that many past days, so past events stay on Homey's dashboard, grey, instead of disappearing (feedback from Andy on the Homey forum). Sent as `historyDays` in the schedule.

Homey app 1.1.6:
- Keeps the history (grey) in the widgets; Week and Month overview get "Show past days"; the countdown widget gets "Last time (days ago)". Flows, tags and timers still only see today and later. History older than chosen is removed, also daily on Homey itself when Weekdot is quiet. Tests: `node test/v116.test.js`.

## 1.1.2 (build 114) — Branded print and PDF

iPhone, iPad, Mac and Android:
- **Print or Save as PDF** has the Weekdot look: the red band with the seven dots of the logo at the top, a large title (Week 51, 14 December – 20 December 2026), events as small colored chips with the time in bold, today in a red circle, weekends shaded, and a footer with the calendars on the page and when it was printed, plus weekdot.com.

## 1.1.2 (build 113) — Insights, smarter Quick Add, Move Event

iPhone, iPad and Mac:
- **Insights** (Views › Insights, Mac: ⇧⌘I): time in events per calendar, the busiest day, the longest free block (08:00–20:00, from now on), video calls and last week/month/year, for a week, month or year. Weekdot computes every number on the device. With Apple Intelligence on (and speaking the app language) the summary is written by Apple's on-device model, marked with a rainbow border; without it Weekdot writes the summary itself from the same numbers. Nothing leaves the device.
- **Quick Add reads pasted messages**: new rules for Dutch, English, German, French and Spanish find the date ("zaterdag de 20e", "next Wednesday", "20.12."), the time ("om 3 uur", "half 4", "3-5pm", "van 3 tot 5", "vanavond"), the place (after "bij", "in", "at", "bei", "chez"), the title, the notes and an emoji, and skip greetings. Other languages keep the system's date detector. With Apple Intelligence a long message is also read by the on-device model for the title, place and notes; dates stay with the rules. "More Options…" now takes all of it to the editor. The "Add Event" Siri action uses the same rules.
- **Move Event** for Siri and Shortcuts ("Move an event in Weekdot"): pick an upcoming event and a new start; the length stays the same. A plain App Intent, so it works with the classic Siri in every country (Siri AI is not available in the EU).

Android:
- **Insights** in the Views menu, with Weekdot's own summary.
- **Quick Add** (new button in the bottom bar) with the same rules as iOS (`core/QuickParse.java`; tests in `tools/quickparse`, run with `javac`/`java`).

## 1.1.1 (build 112) — Delete events from Homey

iPhone, iPad, Mac and Android:
- **Delete events from a Homey Flow**: with the card "Delete events from a calendar" of the Weekdot Homey app (1.1.3), Weekdot deletes the events whose title contains a word, in one calendar or any, on a given day or in the coming 3 months. Read-only calendars are skipped; a repeating event loses only the occurrences in that period. Weekdot now tells Homey it can delete (`outbox: 2`), so an older Weekdot never gets these.

## 1.1.1 (build 111) — Homey: sooner and more reliable

iPhone, iPad and Mac:
- **Update Homey** action for Shortcuts and Siri ("Update Homey in Weekdot"): sends your events to Homey and adds the events made in Homey Flows, in the background. Settings › Homey › Add Shortcut installs the ready-made shortcut with one tap (weekdot.com/shortcut/homey); run it from a personal automation at set times.
- **Homey wakes Weekdot right away**: Weekdot sends a fingerprint (SHA-256) of its Homey link to beheer.weekdot.com. When a Flow queues an event, the Weekdot Homey app (1.1.2) asks for a silent push to this device straight away, instead of waiting for the hourly one.
- **Local address**: when the local Homey address can't be reached (for example a DNS filter that blocks homeylocal.com), Weekdot goes straight to Homey's cloud address for 3 hours, with a clear line in Details instead of an error.

Android:
- Weekdot updates Homey every 15 minutes in the background (was 30) once linked.
- **Update Homey** as a launcher shortcut (long-press the icon) and with one tap on the home screen (Settings › Homey › Add to Home Screen), without opening Weekdot.
- Same handling of an unreachable local address.

## 1.1.1 (build 110) — Privacy manifest

- Privacy manifest: the push token for update notifications is declared as Device ID (not linked, no tracking).

## 1.1.1 (build 109) — Mac launch fix

- Mac: Weekdot crashed right at launch. The menu bar item wrote the settings back while macOS was still building the windows, which looped. Fixed.

## 1.1.1 (build 108) — Day panel in the month view, day order in the week grid

iPhone:
- **Month view**: a tap on a day (also on an event in it) now opens that day in a panel from the bottom, with the day's events in readable rows, Open Day and a + for a new event. Pull the panel up for the full height, tap an event to open it. Double-tap still makes a new event, long-press still shows the menu. On iPad and Mac the boxes are big enough, so a tap on an event keeps opening it directly. (Feedback from a tester, like BusyCal.)

iPhone, iPad, Mac and Android:
- **Day order in the week grid**: Settings › Views › Day Order. "Top to Bottom" (as before: Mon–Wed down the left, Thu–Sun down the right) or "Left to Right": Mon Tue / Wed Thu / Fri Sat-Sun.

Android: the month view already showed the chosen day's events below the month, so it needs no panel.

## 1.1.0 (build 107) — Siri, Live Activity, Control Center and more

iPhone, iPad and Mac:
- **Siri & Shortcuts**: “Add to Weekdot” (say what and when, like Quick Add), “What's my next event in Weekdot”, “What's on today in Weekdot” and “Open … in Weekdot” (today, new event, Quick Add, week, month). All actions are in the Shortcuts app too.
- **Live Activity** (iPhone): the current event, or the next one within the hour, on the Lock Screen and in the Dynamic Island, with a countdown, progress and a Join button for video calls. Starts when Weekdot is opened (an iOS rule); Settings › Live Activity.
- **Control Center and Action button** (iOS 18): New Event, Quick Add and Today.
- **Focus filter**: Settings › Focus › Add Filter › Weekdot › a calendar set. While that Focus is on, Weekdot and its widgets show only those calendars (kept on this device, not synced).
- **Menu bar on the Mac**: a mini month with busy days, the next events (with Join) and New Event; Settings › Show in Menu Bar.
- **Widgets**: tick off reminders right in the list widgets; “+” for a new event in the Today widget.
- **Daily overview**: every morning (time of your choice) a quiet notification with the day's events; Settings › Notifications.
- **Print or save as PDF**: the week or the month on an A4 landscape page (Views menu, ⌘P on the Mac).

Android (same version):
- Launcher shortcuts (long-press the icon) and Quick Settings tiles for New Event and Today.
- “Now & Next”: an ongoing notification with a countdown for the current or next event (Android's alternative for the Live Activity).
- Daily overview notification, “+” in the Today widget, and print or save the week or month as a PDF.
- Not on Android: Siri, Focus filters and the menu bar have no Android equivalent for apps.

## 1.0.10 (build 106) — Seconds in the Date & Clock widget

- Date & Clock widget: the seconds were empty on the Home Screen and Lock Screen (only "20:37:" was shown). The running seconds now show again in every size.

## 1.0.9 (build 105) — Homey in the background

- Linked to Homey: beheer.weekdot.com sends a silent push about once an hour (no notification), so Weekdot sends changed events to Homey in the background, also when it is not opened. The Weekdot Homey app 1.1.1 uses this for its new "event added / changed / deleted" triggers. Apple limits silent pushes and skips them when Weekdot was swiped away; the background refresh still syncs too.
- The registration with beheer.weekdot.com now also says whether Weekdot is linked to Homey (nothing about calendars or events). Linking or signing out of Homey updates it at once.

## 1.0.9 (build 104) — Active devices for beheer

- The update-notification registration with beheer.weekdot.com is refreshed once a day instead of once a week, so beheer can count active iPhone, iPad and Mac devices per version. Still only the push token, platform, version, build and language.

## 1.0.9 (build 103) — Alerts per calendar

- Settings › Notifications › Weekdot Alerts: choose per calendar (Weekdot and iCloud/Google/Exchange) whether Weekdot alerts you, with Turn All On / Turn All Off. The same switch is in each calendar's edit screen (Calendars › ⓘ › Alerts). Every calendar is on by default, also calendars added later. Replaces the single "Weekdot Alerts for All Calendars" switch; when that was off, Apple calendars stay off until you turn them on. New texts in all languages.
- Update notifications from Weekdot (new version in the App Store) are separate from these choices and always arrive.

## 1.0.7 (build 102) — Update notifications

- New version in the App Store? iPhone/iPad and Mac each get one notification as soon as that platform's version is live; tapping it opens Weekdot in the App Store. Uses the notification permission Weekdot already asks for (no extra prompt); only the push token, platform, app version/build and language are sent to beheer.weekdot.com, nothing about calendars or events.

## 1.0.7 (build 101) — Date & Clock widget, time format, events from Homey

- New widget "Date & Clock" (small, medium, large and Lock Screen): today's date and the time with live seconds; medium and large also show your next events. The seconds come from a running timer that WidgetKit keeps going by itself, so the widget does not need to reload every second.
- Settings › More › Time: choose Automatic, 24-hour or 12-hour (AM/PM). Applies to all times in the app (lists, week and day views, event details, pickers, alerts) and in the widgets.
- Homey: events made with the new "Add an event to a calendar" card of the Weekdot Homey app (1.0.8) are added to the chosen calendar when Weekdot syncs with Homey, and Weekdot reports back so Homey can run its "added" or "could not be added" trigger. Each event is reserved for one device for 5 minutes, so iPhone, iPad and Mac don't add it twice. Weekdot now also tells Homey which calendars can be written to.
- "Write a Review" link in Settings › More › About Weekdot (from build 100).

## 1.0.6 (build 100) — Review link, cleaner developer card

- Settings › About Weekdot: new "Write a Review" link straight to the review sheet in the App Store (new text in all languages).
- The "More Apps by the Developer" card (Settings and Apple Watch) no longer shows the lrvdlinden.app address; the card still opens the developer's site.

## 1.0.6 (build 99) — Editing repeating events

- Fixed: editing one occurrence of a repeating event ("Save for This Event Only") could make it appear every day, next to the original. EventKit starts a new series when the repeat rule is rewritten on one occurrence; Weekdot now only touches the repeat when it was changed, and never on "this event only".
- Fixed: when an edit becomes a copy (event from a read-only calendar, or moved between a Weekdot and an Apple calendar), a "this event only" copy no longer repeats, and only that occurrence of the original is removed or hidden.
- Fixed: "every weekday" from Google/CalDAV (FREQ=DAILY;BYDAY=MO…FR) is read as weekly on those days instead of every day, so saving no longer turns it into a daily event.
- Fixed: an Apple event that can't be found any more (changed elsewhere meanwhile) is no longer saved as a second copy; Weekdot asks to reopen it (new text in all languages). Occurrences are matched exactly, so an edit never lands on another occurrence of the series.
- Changing the repeat of a repeating event applies to this and the following events, as in Apple Calendar.

## 1.0.5 (build 98) — iPhone Duo and WeatherKit attribution

- iPhone Duo: Month & List puts the month next to the list on the open (inner) display, using the regular size class instead of a fixed width; the folded display stays stacked like any iPhone. The rest of Weekdot already sizes to the window (no UIScreen.main, no device checks, iPhone landscape supported, Split View allowed), so it follows folding, unfolding and Split View on its own.
- Weather: the official Apple Weather mark (light/dark, from WeatherKit's attribution) and the legal attribution link from WeatherKit (attribution.legalPageURL, with Apple's legal page as fallback) are now shown in Settings › Weather, where weather is switched on. New text "Legal attribution" in all languages.

## 1.0.4 (build 97) — Join buttons in brand colours

- Join buttons, camera badges (list, week, day, Month & List, details, editor) and the widget Join badge use the service's own colour: Teams purple, Meet green, Zoom blue, FaceTime green, Webex blue, Slack aubergine and so on. Also on the Homey widget (Homey app 1.0.5) and the website demo.

## 1.0.4 (build 96) — Microsoft Teams sign-in

- Microsoft sign-in uses the common endpoint, so it works whatever account types the app registration allows; personal accounts get a clear message that Teams meetings need a work or school account.
- Readable sign-in errors instead of raw AADSTS codes with trace IDs (new text in all languages).

## 1.0.4 (build 95) — Video calls for Homey

- Weekdot sends the video-call service of each event to Homey (and the link when details are shown), for the new cards in the Weekdot Homey app 1.0.5: a video call starts / ends / starts in … minutes, I'm in a video call, and the Next video call widget.

## 1.0.4 (build 94) — Google Meet permission

- Google sign-in checks that the Meet permission was granted (Google lets people untick it); if not, Weekdot explains and asks again. A Meet request refused for missing permission signs in again with consent and retries once. New text in all languages.
- Privacy page: Google user data and Limited Use statement (needed for Google's app verification).

## 1.0.4 (build 93) — Microsoft Teams switched on

- Microsoft client ID filled in (Weekdot/MeetingClients.plist): Add Video Call › Microsoft Teams and Settings › Video Calls › Microsoft are now available (work or school accounts).

## 1.0.4 (build 92) — Google Meet switched on

- Google client ID filled in (Weekdot/MeetingClients.plist): Add Video Call › Google Meet and Settings › Video Calls › Google are now available.

## 1.0.4 (build 91) — Video calls

- Weekdot recognises video-call links (Google Meet, Microsoft Teams, FaceTime, Zoom, Webex, WhatsApp, GoTo, Jitsi, Whereby, Slack and more) in the URL, location or notes of an event. A camera shows in the week, day and list views; from 10 minutes before the start until the end a green Join button appears (list, Month & List, day/week blocks), and the event details have Join, Dial In (number + PIN) and Copy Meeting Link.
- Alerts for video calls get a Join action; the widgets show a Join button for today's calls (small widget: tapping joins when the call is about to start). Online "locations" such as "Microsoft Teams Meeting" no longer get a map, route or travel time.
- New events: Add Video Call › Google Meet or Microsoft Teams creates the meeting (sign-in with Google or Microsoft, PKCE, tokens in the keychain on this device) and puts the link in the URL field and the notes; FaceTime: paste a link made in the FaceTime app, or FaceTime an invitee. Settings › Video Calls shows the accounts. Client IDs come from Weekdot/MeetingClients.plist (services stay hidden until filled in). Teams meetings need a work or school account (Microsoft does not allow this for personal accounts).
- Texts in all 34 languages.

## 1.0.3 (build 90) — Homey: choose 1, 2 or 3 months

- New setting in Settings › Homey: “Send to Homey” 1, 2 or 3 months ahead (default 1 month). The Homey app's “… days” cards can look as far ahead as you send. Texts in all languages.

## 1.0.2 (build 89) — Homey: one month ahead

- Weekdot sends today plus the coming 31 days to Homey (build 88 sent 50), matching the Homey app's "… days" cards (1 to 31 days). Text in Settings › Homey updated in all languages.

## 1.0.2 (build 88) — Homey: 50 days ahead

- Weekdot now sends today plus the coming 50 days to Homey (was 8), so the new Homey Flow cards “An event starts in … days” and “There is an event in … days” can look up to 50 days ahead. Text in Settings › Homey updated in all languages.

## 1.0.2 (build 87)

- Week is the default start view again for new installs (build 86 briefly used Mini Month). Weekdot still reopens with the view you last chose.

## 1.0.2 (build 86) — Remembers your view

- Weekdot always reopens with the view you last chose (per device), also after closing the app.
- Month & List: today and the word Today are always Weekdot red.
- New installs start in Mini Month. Changing Start View in Settings switches to that view right away.

## 1.0.2 (build 85) — Month & List

- New view “Month & List”: a compact month with coloured dots per day (week numbers and shaded weekends follow your settings) and below it the events from the selected day onwards, grouped per day with place and time. Tap a day to jump to it, double-tap to add an event, swipe to change month. On iPad and Mac the month sits next to the list.
- Available in the view menu and as start view in Settings › Views; translated into all app languages.

## 1.0.1 (build 84) — More apps card in the house style

- The “More Apps by the Developer” card now uses the LRvdLinden house style (LR logo, blue accent) from the developer's other apps, on iPhone, iPad, Mac and Apple Watch (bottom of the day view). Opens lrvdlinden.app; texts in all app languages.

## 1.0.1 (build 83) — More apps

- New Discover section at the bottom of Settings with a card “More Apps by the Developer” in Weekdot's colours; it opens lrvdlinden.app. Translated into all app languages.

## 1.0.1 (build 82) — Rating prompt

- Weekdot asks for an App Store rating at a quiet moment: the first time 4 hours after first use on a device, after that at most once a week.
- Only a few seconds after opening, never on the welcome screen or during the splash, never while an event is being edited or a sheet is open, and only when there is at least one event in your calendars.

## 1.0.0 (build 62) — Alert fixes

- Fixed: tapping an alert crashed Weekdot. iOS calls the notification handler on a background thread; Weekdot now handles taps and actions on the main thread, so tapping opens the event (with its day behind it).
- Alerts no longer go missing: Weekdot used to remove all scheduled alerts first and then add them again one by one (with travel-time lookups in between). When you left the app right after saving, or two updates ran at the same time, some alerts were never added back. Now the new alerts are prepared first, only outdated ones are removed, and the rest are replaced in place; updates run one after another and finish in the background.
- Alerts fire at the right moment also when a time-zone override is set in Weekdot.

## 1.0.0 (build 61) — Sports logo resolver

- Match published logo image ALT text to exact club or competition labels.
- Use multiple verified aliases for TheSportsDB team and competition badge lookup.
- Remove reliance on generic website favicons for sports discovery.
- Preserve sports navigation and all build 60 functionality.

## 1.0.0 (build 59) — Sports discovery navigation and artwork

- Each sport uses its own distinctive photograph instead of the Formula 1 image.
- Tap a sport to navigate to a dedicated screen; no expanding list below the home cards.
- Compact landing page without duplicate hero or redundant suggested section.
- Formula 1 is localized as Formule 1 in Dutch.
- All prior sports calendars and functionality preserved.

## 1.0.0 (build 58)
- Sportwedstrijden opens the sports discovery landing page, never football by default.
- Redesigned sports selection with photo cards and a country-specific discovery area.
- Artwork resolution prioritizes identifiable publisher logos and exact-match sports database entries, not generic open-graph thumbnails.
- Preserves existing subscriptions and national football navigation.

## 1.0.0 (build 57)
- Open the redesigned sports directory directly from Sportwedstrijden.
- Sports photo hero; grouped sport, club, competition and tournament sections.
- Team and league artwork lookup with exact-name matching and source-page fallback.
- Prominent team / tournament artwork in calendar detail.
- Preserve build 56 country filtering, Oranje, flags and calendar subscriptions.

## 1.0.0 (build 56) — Sport discovery redesign

- Rebuilt sports discovery to match the main calendar discovery design.
- Localized Football to Voetbal, Cycling to Wielrennen, Basketball to Basketbal.
- Removed external Maak-Agenda buttons and branding from the page.
- Added logo retrieval with graceful icon fallback for teams and competitions.
- Kept verified feed-only subscription flow and all build 55 functionality.

## 1.0.0 (build 55) — International sports across all countries

- Feature tennis (ATP Masters 1000), MotoGP, UCI Men's WorldTour cycling, Indian Premier League cricket, Hoofdklasse Heren hockey, NFL and NBA in every country's sports discovery.
- Preserve live publisher category discovery and prevent duplicated featured entries.
- Direct subscriptions only appear for confirmed ICS/webcal URLs; otherwise open the publisher page.
- Preserve country-filtered football, shared UEFA/world competitions, Oranje and flag-day subscriptions.

## 1.0.0 (build 55) — Shared international football calendars

- Show UEFA European competitions for every UEFA-country football catalogue.
- Show FIFA World Cup, Club World Cup, qualifiers and international events under every supported country worldwide.
- Keep each country's domestic leagues separate and avoid duplicates in the shared sections.
- Retain three Netherlands national-team subscriptions, flag-day subscriptions and all prior functionality.

## 1.0.0 (build 55) — International sports discovery

- Added live Maak-Agenda.nl sports directory covering football, F1, MotoGP, tennis, cycling, cricket, hockey, NFL and basketball.
- Navigate country, competition and team pages via the publisher catalogue.
- Show only verified ICS/webcal links as directly subscribable; otherwise open the provider page for official subscription.
- Preserve flag days and all build 54 functionality.

## 1.0.0 (build 55) — Flag-day calendars

- Add Vlagdagen Nederland to the Netherlands Recommended for You section and Public Holidays.
- Add Vlagdagen België to the Belgium Recommended for You section and Public Holidays.
- Support subscription through the existing Apple Calendar or Weekdot webcal flow.
- Preserve build 54 event notifications, synchronization and macOS UI changes.

## 1.0.0 (build 54) — macOS toolbar refinement

- macOS uses the compact unified title bar, reducing toolbar height.
- The Go to Date period button has extra horizontal space and preserves the original font size without truncation.
- All build 54 synchronization, notification and event fixes remain included.

## 1.0.0 (Build 54)
- Reschedule device notifications immediately after adding, changing or deleting an event, and when the app becomes active.
- Ensure new events start without recurrence.
- Prevent a second save action while the first is in progress.
- Improve notification permission checks and report scheduling errors in the Xcode log.

## 1.0.0 (build 53) — 29 October 2026
- Fix live waste calendar title formatting: changes are applied directly to existing Apple Calendar events when saved.
- Future waste subscription refreshes compare formatted event titles, preventing custom title text from being lost or ignored.

## 1.0.0 (build 45) — 29 October 2026

- Added live address-based waste calendars (Circulus plus multiple Dutch regional providers) with automatic refresh.
- Preserved one-time ICS imports and labeled them clearly.
- Provider failures keep existing calendar entries rather than deleting them.

## 1.0.0 (build 44) — 29 October 2026

- Made the floating bottom navigation slimmer by reducing horizontal spacing and button widths without changing icons or bar height.

# Changelog

## 1.0.0 (build 43) — 29 October 2026

- Made the floating bottom menu narrower by reducing each button’s width and horizontal padding. Height, icon sizes and actions are unchanged.


## 1.0.0 (build 42) — 29 October 2026

- Weather forecasts now exclusively use native Apple WeatherKit. Removed Open-Meteo fetching and its geocoder.
- WeatherKit JWT token authentication error 2 now produces an actionable configuration message.
- Apple WeatherKit attribution and a single weather source in Settings.


## 1.0.0 (build 41) — 29 October 2026

- Improved the Formula 1 artwork with a stronger lead-car composition inspired by Max Verstappen, plus a second car behind.
- Raised the floating macOS bottom menu so it no longer touches the bottom edge of the window.
- Replaced raw Apple Weather / WeatherDaemon errors with a human-readable fallback message and automatic Open-Meteo fallback.


## 1.0.0 (build 39) — 29 October 2026

- Weather shows forecasts for both the current week and the following week whenever enabled (up to 14 calendar days in the two weeks).
- Combine Apple WeatherKit with Open-Meteo to cover days beyond WeatherKit’s shorter forecast horizon.
- Refresh properly when the manually selected location changes, and preserve the 16-day fallback forecast.


## 1.0.0 (build 38) — 29 October 2026

- Reduced the height of the floating bottom navigation bar while keeping all three buttons and their icons.
- Kept the bar low on the screen and the controls label-free.


## 1.0.0 (build 37) — 29 October 2026

- Localized published feed titles when displayed, selected and subscribed (including Dutch school holidays and Formula 1).
- Added translation audit tool to detect missing strings across all supported languages.
- Regenerated app translation catalog.

# Weekdot 1.0.0 build 36

- Remove weather from calendar-subscription discovery.
- Load weather again when the manual town changes; use robust weather error messages and a geocoding fallback.
- Show the daily forecast above the event scroll region in week view.
- Translate the newly added weather strings into Dutch and regenerate app localization catalog.

# Changelog

## 1.0.0 (build 41) — 29 October 2026

- Improved the Formula 1 artwork with a stronger lead-car composition inspired by Max Verstappen, plus a second car behind.
- Raised the floating macOS bottom menu so it no longer touches the bottom edge of the window.
- Replaced raw Apple Weather / WeatherDaemon errors with a human-readable fallback message and automatic Open-Meteo fallback.


## 1.0.0 (build 35) — 29 October 2026

- Corrected photo cards: removed embedded promo text from source assets, controlled image clipping and consistent grid layout.
- Fixed weather visibility troubleshooting in week view. A city can now be entered in Settings if location access is unavailable; refresh can be forced.
- Preserved WeatherKit and Open-Meteo fallback, and shows loading/error states.


## 1.0.0 (build 34) — 29 October 2026

- Added Apple WeatherKit daily forecasts with Open-Meteo fallback and an improved location-permission wait. WeatherKit requires the Apple Developer capability for the app identifier.
- Added forecast provider information to Weather settings.
- Clarified that unsupported sports require a publisher-provided public ICS/webcal URL; no invented feeds.
- The visual subscription discovery layout remains shared for every available country.


## 1.0.0 (build 33) — 29 October 2026

- Bundled photographic discovery cards, category thumbnails, and a country hero.
- Added a guided Circulus waste-calendar import for the Netherlands.
- Kept the existing ICS subscription workflows and extended the image-led sports discovery.
- Version stays 1.0.0; build number 33.


## 1.0.0 (build 32) — 29 October 2026

- Organized settings into four sections: Calendars, Views, Events, More.
- Richer calendar recommendations and more sports categories with custom feed import, plus official-site favicon fallbacks for major series.
- Weather enabled by default for new installs, displayed in week and mini-month, with location timeout and visible error in settings.
- Note: a live verified feed is still required for additional sports; the app does not invent subscriptions.


## 1.0.0 (build 31) — 29 October 2026

- macOS Go to Date dialog now uses three full-width day/month/year selection columns with an explicit confirmation and Today action instead of a tiny corner calendar.
- Removed bottom menu text labels, preserved the former menu height to prevent an upward jump, and lowered the entire capsule slightly.


## 1.0.0 (build 30) — 29 October 2026

- Reduced the three bottom menu icons slightly, retaining their captions and action count.
- Lowered the floating bottom menu a little further without changing other navigation.


## 1.0.0 (build 29) — 29 October 2026

- Lowered the floating bottom menu closer to the safe area.
- Increased the three menu icons and added visible labels underneath, taking the supplied WeekCal screenshot as the sizing reference.
- Retained the same three actions: Views, Add and Search. Settings remains at the top right.
- Version remains 1.0.0; build is now 29.


## 1.0.0 (build 28) — 29 October 2026

- Removed the duplicate Today/Agenda calendar button from the bottom action menu on iOS and macOS. Today remains accessible from the date picker in the centered period heading.
- Version stays 1.0.0, build number advances to 28 for all targets.

## 1.0.0 (build 26) — 28 October 2026

This package uses the same features and source as the development build 26, but is versioned as **1.0.0** for release.

- iPhone's bottom controls now use the same native SwiftUI `TabView(selection:)` interaction model as the supplied Samen reference: persistent Views, Add and Settings tabs with an active selection, system tab bar and accent tint. Tabs remain icon-only with accessibility labels.
- The Views tab keeps the actual calendar; the selected calendar mode can be changed from a compact menu beneath the date heading. Add opens a dedicated action hub (new event, quick add, user-saved templates). Settings opens as a genuine tab rather than a modal sheet.
- On iPad with a regular width class and on Mac, keep Weekdot's existing compact floating glass controls to avoid moving the menu from the bottom and to preserve the larger-screen layout.
- Kept the Calendars and Search buttons at the top of the calendar, plus existing subscriptions, reminders, custom colours, translations and background-refresh behaviour.

## 1.0.1 (build 25) — 28 October 2026

- Corrected the floating bottom Settings gear tint to match the app's active accent colour, as Views and Add already do (Weekdot red by default).
- Redesigned the subscription discovery into a country-first, visual browse flow inspired by the supplied reference: searchable countries with flag previews, a country-specific landing page, recommended calendar cards, scrollable category chips, colourful category tiles and inline add buttons.
- Kept public holidays, sports/football clubs, school breaks, astronomy, custom feeds, weather and the two existing Apple Calendar/Weekdot subscription methods, including background feed refresh.
- Routed the main **Subscribe to Calendar** entry to the new country browser, and retained a separate custom ICS/webcal entry.
- Localized the new browser interface in Dutch and English. Other existing app languages currently fall back to English for newly introduced strings pending the wider translation review.

## 1.0.1 (build 24) — 28 October 2026

- Added two subscription methods for curated holiday, sports, school and astronomy calendars and user-provided webcal/ICS links:
  - **Apple Calendar subscription (recommended):** Weekdot opens the subscription's `webcal://` URL, and Apple Calendar asks for confirmation and manages the live updates, including while Weekdot is closed. Choose an iCloud location and allow Weekdot Apple Calendar access to display the subscribed calendar on every device.
  - **Direct Weekdot subscription:** retains build 22's dedicated writable Apple-calendar mirror, EventKit download/import, Refresh Now and Unsubscribe controls.
- Extended Weekdot's existing iOS `BGAppRefreshTask` for notifications to refresh direct ICS subscriptions when iOS grants background time, with a short time budget, per-feed download timeout and cancellation check.
- System subscriptions are not mirrored a second time by Weekdot. A warning appears if the same feed already has a Weekdot-managed direct copy.
- Added Dutch localizations and Xcode verification steps for both subscription methods. Automatic background updates are best-effort, not a guaranteed timer.

## 1.0.1 (build 23) — 28 October 2026

- Fixed iOS simulator compilation error in `FeedSubscriptionManager.swift`: the EventKit `EKRecurrenceRule` initializer requires the `end:` argument, supplied as `nil` for unbounded simple recurrence rules.

## 1.0.1 (build 22) — 28 October 2026

- Subscription browser now starts with a country, followed by calendar categories. Sport continues into Formula 1 or Football, with separate competitions/cups and searchable individual football clubs (club favicons where available).
- Ready-to-add football calendars include Eredivisie, KNVB Beker, clubs such as Ajax, PSV, Feyenoord and NEC, and selected leagues/clubs in the UK, Germany, Spain, Italy, France, Portugal, Türkiye and North America; Formula 1 is available internationally.
- Direct in-app ICS/webcal subscriptions: Weekdot downloads the public calendar, creates a dedicated writable Apple Calendar calendar and mirrors the events into it without opening the Calendar app.
- Subscription management now includes refresh, status, duplicate protection and removal of the dedicated mirrored calendar. The app checks live feeds for changes when active; it is not a system-level background subscription.
- Added country holiday calendars for 70+ countries, curated school/construction breaks, astronomy, astrology, week numbers and sports calendars. Network and third-party provider availability may vary.
- Downloaded ICS files, such as address-specific Circulus waste calendars, can be imported as **one-time** snapshots; a live URL is required for auto-refresh.
- Forecast now appears as a separate weather line inside each day of the default seven-day week grid.

## 1.0.1 (build 21) — 28 October 2026

- Floating glass navigation is now icon-only (Views, Add, Settings) with no text labels.
- Each icon uses a compact 44-point tap target and an 18-point symbol, matching the top toolbar controls.
- Accessibility labels remain available for VoiceOver.
- Colour editors now show only the system colour picker, without any preset swatches; inheriting the calendar colour remains available for events, templates and rules.

## 1.0.1 (build 20) — 28 October 2026

- Bottom navigation is now a compact, centred floating Liquid Glass capsule on iOS/macOS 26+.
- Older OS versions use an ultra-thin material capsule with a subtle shadow; no full-width bottom bar.
- Calendars remains top-left, Search top-right; Views, Add and Settings stay in the floating menu.

## 1.0.1 (build 19) — 28 October 2026

- Calendars at the top-left and Search at the top-right.
- Bottom menu now contains Views, Add and Settings (in that order).
- Fixed an extra closing brace in the custom colour picker that prevented the iOS build from compiling.

## 1.0.1 (build 18) — 28 October 2026

- Moved Settings to the top-left and Search to the top-right, as requested.
- The bottom bar now contains only Calendars, Views and Add.

## 1.0.1 (build 17) — 28 October 2026

- Bottom navigation introduced (Calendars, Views and Add); the segmented view switcher has been removed from the header
- Seven modes: list, day, multiple days (2–6), classic seven-day week (default), multiple weeks (2–4), mini-month and year
- Compact month and multi-week calendar with event dots and a selectable daily agenda
- Extended accent and calendar colour palette with a custom system colour picker
- New installs no longer receive example event templates; saving and managing your own templates is unchanged
- Smart Calendar discovery for school holidays, sports schedules, zodiac/astronomy and Circulus waste collection; uses publishers' ICS/webcal feeds and official links, with existing country-specific holiday subscriptions
- Optional location-based Open-Meteo forecast is now shown in the classic week grid as well
- New Dutch translations for the 1.0.1 interface

## 1.0.0 (build 16) — 25 October 2026

- Today complication (corner) now looks like Apple's Date complication: the weekday big and white, and yesterday · today · tomorrow as number tiles along the edge, today brighter in the middle

## 1.0.0 (build 15) — 25 October 2026

- Tapping an alert opens that event in Weekdot (with its day behind it), also when the app was closed
- Today complication like Apple's: weekday in the corner, yesterday · today · tomorrow along the edge with today in the middle (from build 14)

## 1.0.0 (build 14) — 25 October 2026

- Today complication like Apple's Date complication: the weekday in the corner and yesterday · today · tomorrow along the edge, today always in the middle and highlighted
- New rectangular Today complication: five days with today in the middle

## 1.0.0 (build 13) — 25 October 2026

Apple Watch complications — everything Apple Calendar offers, and more (all also in the Smart Stack):
- Up Next — next event with colour, time and place; time on the circular face; "14:00 Meeting" in the corner and inline
- Day — today's remaining events (up to three) with time and calendar colour
- Countdown — ring that fills in the last hour before your next event, with "25m"
- Remaining Today — how many events are still to come today, with a progress ring
- Today — weekday and date
- Week Number — "Week 43"
- Week — this week with a dot on busy days
- Three Weeks — heat map of this week and the next two
- Weekdot — open the app from the watch face (the seven dots, today's one bigger)
- Complications rise in the Smart Stack shortly before and during an event, and update every 5 minutes near events

## 1.0.0 (build 12) — 25 October 2026

- Signing: one app group (group.nl.lrvdlinden.weekdot) on iPhone, iPad, Mac and Apple Watch, so Xcode no longer reports "Application Group identifiers should start with 'group.'" for the widgets

## 1.0.0 (build 11) — 25 October 2026

- Apple Watch complications for the watch face:
  - Up Next: the next event with its calendar colour, time and place (rectangular), "14:00 Meeting" (inline and corner), the start time (circular)
  - Today: weekday and date (circular, corner, inline)
  - Week: the seven days of this week with a dot on busy days (rectangular)
- The watch app keeps the complications up to date

## 1.0.0 (build 10) — 25 October 2026

- Apple Watch: simpler screen structure without the vertical page view and toolbar (the day, with Today and Week rows below the events)
- Apple Watch: if the app stops unexpectedly, the next launch shows the reason on the watch, so it can be fixed right away

## 1.0.0 (build 9) — 25 October 2026

- Apple Watch: fixed the crash at launch — the day and week pages each had their own navigation stack inside the vertical page view, which watchOS doesn't allow; now one navigation stack holds both pages
- Notifications are on by default for everyone: Weekdot asks for permission at first launch, and alerts for Apple Calendar events are on by default (also for existing users)

## 1.0.0 (build 8) — 25 October 2026

- Richer alerts, like Apple Calendar: "In 15 minutes · Calendar", "Today at 14:00 – 15:00", the place and the travel time from your current location, and a date tile in the calendar's colour
- Alert actions: Snooze 10 Minutes, Directions (opens the route in Apple Maps) and Open in Weekdot
- Alerts are grouped per calendar
- Apple Watch: Weekdot's own calendars only use the app group and iCloud when they are really available, so the app keeps running without them (fix attempt for the crash at launch)

## 1.0.0 (build 7) — 25 October 2026

- Apple Watch app no longer quits right after launch (missing watch app settings in its Info.plist)
- Alerts work like Apple Calendar: "Alert" and "Second Alert" rows with None, At time of event, 5/15/30 minutes, 1 hour, 1 day … a custom alert (any number of minutes, hours, days or weeks) and a travel-time alert ("11 min from current location")
- Addresses are completed by Apple Maps while typing and saved as a full address
- Event screen: map with the place, travel time from your current location, and a tap opens the route in Apple Maps
- Real notifications for alerts on iPhone, iPad, Mac and Apple Watch: banner and sound also when Weekdot is closed, Snooze 10 Minutes and Open actions, time-sensitive (breaks through Focus when allowed), shown while Weekdot is open, tap opens the day
- New setting "Weekdot Alerts for All Calendars" to also get Weekdot alerts for Apple Calendar events
- Background refresh keeps alerts up to date for events added on other devices

## 1.0.0 (build 6) — 25 October 2026

- Calendar pickers (event, default calendar, templates) show each calendar's own colour instead of all red, grouped per account
- Website is published to the web server via FTPS on every change

## 1.0.0 (build 5) — 25 October 2026

**Weekdot is now a complete calendar on its own**
- Own Weekdot calendars and events, synced through iCloud (CloudKit) on iPhone, iPad, Mac and Apple Watch — also without the Calendar app
- The Calendar app integration (iCloud, Google, Outlook, Exchange, subscriptions) is optional: choose at first start or in Settings
- Every calendar can get its own colour, including read-only ones (Google, Exchange, subscriptions, birthdays)
- Edit every event: writable calendars are changed directly, read-only events are replaced by an edited Weekdot copy; Edit button in the event screen
- Move events between Weekdot and Calendar app calendars

**Everything from Apple Calendar**
- Custom repeat: every N days/weeks/months/years, chosen weekdays, monthly on the same weekday, end on a date or after a number of times
- Show As (busy/free), time zone per event, travel time, invitees with "Send Invitation" (.ics)
- Location suggestions while typing and a map in the event screen
- Quick Add with natural language ("Lunch with Sam tomorrow at 1 pm"), Go to Date, Undo after moving or deleting
- Reminders with a due date in the calendar (tick them off right there)
- Settings like Apple Calendar: Time Zone Override, Alternate Calendars (Chinese, Hebrew, Islamic, Persian, Indian, Japanese, Buddhist), default alerts for all-day events and birthdays, show birthdays, location suggestions, default calendar
- Alerts for Weekdot events and birthdays as notifications

## 1.0.0 (build 4) — 24 October 2026

- Week grid: every day box now scrolls on its own, so boxes no longer run into each other (Friday, Saturday and Sunday overlapped)
- Smaller, calmer text in the week grid, month view, chips and time line
- Month view: the weekday row no longer takes up half the screen; the weeks use the full height again

## 1.0.0 (build 3) — 24 October 2026

- New name: **Weekdot** (was Sevn). App name, icon, splash screen, website and all languages updated; bundle ID now `nl.lrvdlinden.weekdot`

## 1.0.0 (build 2) — 24 October 2026

- Week view as a grid of day boxes: Monday–Wednesday on the left, Thursday–Friday on the right and the weekend sharing the last box; all-day events as coloured bars, timed events with a coloured time label; today highlighted, an arrow when a day has more events (switch to the time line under Settings › Week Layout)
- New app icon: red header with seven day dots and the Weekdot name; white in light mode, black in dark mode
- New splash screen: the icon continues from the launch screen, the day dots light up and today stays marked

## 1.0.0 (build 1) — 24 October 2026

First version of Weekdot for iPhone, iPad, Mac and Apple Watch.

- Day, week (7 days by default), month, year and list views
- Works with all calendars of the Calendar app; new calendars, subscriptions, holiday calendars and calendar sets
- Drag & drop, resize, copy & paste, duplicate and share events
- Own colours and emoji per event, automatic rules, templates and auto-fill from earlier events
- iCloud sync of settings, templates, sets, rules, colours and emoji
- Widgets (Today with live date, Up Next, Week) and an Apple Watch app
- Optional weather forecast in the week view
- 34 languages; light/dark app icon
- Website with privacy and support pages in all languages
