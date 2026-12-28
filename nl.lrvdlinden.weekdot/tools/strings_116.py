# Texts added in Weekdot for Homey 1.1.6 (13 languages: en nl de fr it sv no es da ru pl ko ar).
# Read by strings.py (extend) and generate.py.


def extend(S, C, R, W, T, CHANGELOG):
    # ---- widget settings ----
    W["ws_past"] = T("Show past days","Toon voorbije dagen","Vergangene Tage anzeigen","Afficher les jours passés","Mostra i giorni passati","Visa tidigare dagar","Vis tidligere dager","Mostrar días pasados","Vis tidligere dage","Показывать прошедшие дни","Pokaż minione dni","지난 날짜 표시","إظهار الأيام الماضية")
    W["ws_cd_mode"] = T("Show","Toon","Anzeigen","Afficher","Mostra","Visa","Vis","Mostrar","Vis","Показывать","Pokaż","표시","عرض")
    W["ws_cd_next"] = T("Next time (days to go)","Volgende keer (dagen te gaan)","Nächstes Mal (Tage bis dahin)","Prochaine fois (jours restants)","Prossima volta (giorni mancanti)","Nästa gång (dagar kvar)","Neste gang (dager igjen)","Próxima vez (días que faltan)","Næste gang (dage tilbage)","В следующий раз (дней осталось)","Następnym razem (dni do)","다음 번(남은 일수)","المرة القادمة (الأيام المتبقية)")
    W["ws_cd_last"] = T("Last time (days ago)","Laatste keer (dagen geleden)","Letztes Mal (Tage her)","Dernière fois (il y a … jours)","Ultima volta (giorni fa)","Senaste gången (dagar sedan)","Siste gang (dager siden)","Última vez (hace … días)","Sidste gang (dage siden)","В последний раз (дней назад)","Ostatnio (dni temu)","마지막(며칠 전)","آخر مرة (منذ أيام)")

    # ---- widget runtime ----
    R["widget.since_title"] = T("since __title__","sinds __title__","seit __title__","depuis __title__","da __title__","sedan __title__","siden __title__","desde __title__","siden __title__","после «__title__»","od __title__","__title__ 이후","منذ __title__")
    R["widget.last_none"] = T("No “__word__” in the last __n__ days","Geen “__word__” in de afgelopen __n__ dagen","Kein „__word__“ in den letzten __n__ Tagen","Aucun « __word__ » ces __n__ derniers jours","Nessun “__word__” negli ultimi __n__ giorni","Ingen ”__word__” de senaste __n__ dagarna","Ingen «__word__» de siste __n__ dagene","Ningún «__word__» en los últimos __n__ días","Ingen »__word__« de seneste __n__ dage","Нет «__word__» за последние __n__ дн.","Brak „__word__” w ostatnich __n__ dniach","최근 __n__일 동안 “__word__” 없음","لا يوجد «__word__» خلال آخر __n__ يومًا")
    R["widget.next_on"] = T("Next: __date__","Volgende: __date__","Nächstes: __date__","Prochain : __date__","Prossimo: __date__","Nästa: __date__","Neste: __date__","Próximo: __date__","Næste: __date__","Следующее: __date__","Następne: __date__","다음: __date__","التالي: __date__")
    R["widget.no_history"] = T(
        "Turn on History on Homey in Weekdot (Settings › Homey) to see past events.",
        "Zet Geschiedenis op Homey aan in Weekdot (Instellingen › Homey) om voorbije afspraken te zien.",
        "Schalte in Weekdot „Verlauf auf Homey“ ein (Einstellungen › Homey), um vergangene Termine zu sehen.",
        "Activez Historique sur Homey dans Weekdot (Réglages › Homey) pour voir les événements passés.",
        "Attiva Cronologia su Homey in Weekdot (Impostazioni › Homey) per vedere gli eventi passati.",
        "Slå på Historik på Homey i Weekdot (Inställningar › Homey) för att se tidigare händelser.",
        "Slå på Historikk på Homey i Weekdot (Innstillinger › Homey) for å se tidligere avtaler.",
        "Activa Historial en Homey en Weekdot (Ajustes › Homey) para ver eventos pasados.",
        "Slå Historik på Homey til i Weekdot (Indstillinger › Homey) for at se tidligere begivenheder.",
        "Включите «История на Homey» в Weekdot (Настройки › Homey), чтобы видеть прошедшие события.",
        "Włącz Historię na Homey w Weekdot (Ustawienia › Homey), aby zobaczyć minione wydarzenia.",
        "지난 일정을 보려면 Weekdot에서 Homey 기록을 켜세요(설정 › Homey).",
        "فعّل «السجل على Homey» في Weekdot (الإعدادات › Homey) لرؤية المواعيد الماضية.")

    CHANGELOG["1.1.6"] = T(
        "Past events stay on the dashboard: with History on Homey in Weekdot (7, 14 or 30 days) they show grey instead of disappearing. Week and month overviews can show past days, and the countdown widget can show the last time (“3 days ago”). Older history is removed automatically.",
        "Voorbije afspraken blijven op het dashboard: met Geschiedenis op Homey in Weekdot (7, 14 of 30 dagen) worden ze grijs in plaats van te verdwijnen. Week- en maandoverzicht kunnen voorbije dagen tonen en de aftelwidget kan de laatste keer laten zien (“3 dagen geleden”). Oudere geschiedenis verdwijnt vanzelf.",
        "Vergangene Termine bleiben auf dem Dashboard: Mit „Verlauf auf Homey“ in Weekdot (7, 14 oder 30 Tage) werden sie grau statt zu verschwinden. Wochen- und Monatsübersicht können vergangene Tage zeigen, und das Countdown-Widget kann das letzte Mal anzeigen („vor 3 Tagen“). Älterer Verlauf wird automatisch entfernt.",
        "Les événements passés restent sur le tableau de bord : avec Historique sur Homey dans Weekdot (7, 14 ou 30 jours), ils deviennent gris au lieu de disparaître. Les aperçus de la semaine et du mois peuvent afficher les jours passés, et le widget compte à rebours peut afficher la dernière fois (« il y a 3 jours »). L'historique plus ancien est supprimé automatiquement.",
        "Gli eventi passati restano sulla dashboard: con Cronologia su Homey in Weekdot (7, 14 o 30 giorni) diventano grigi invece di sparire. Le panoramiche di settimana e mese possono mostrare i giorni passati e il widget conto alla rovescia può mostrare l'ultima volta (“3 giorni fa”). La cronologia più vecchia viene rimossa automaticamente.",
        "Tidigare händelser stannar kvar på instrumentpanelen: med Historik på Homey i Weekdot (7, 14 eller 30 dagar) blir de grå i stället för att försvinna. Vecko- och månadsöversikten kan visa tidigare dagar och nedräkningswidgeten kan visa senaste gången (”för 3 dagar sedan”). Äldre historik tas bort automatiskt.",
        "Tidligere avtaler blir værende på dashbordet: med Historikk på Homey i Weekdot (7, 14 eller 30 dager) blir de grå i stedet for å forsvinne. Uke- og månedsoversikten kan vise tidligere dager, og nedtellingswidgeten kan vise siste gang («3 dager siden»). Eldre historikk fjernes automatisk.",
        "Los eventos pasados se quedan en el panel: con Historial en Homey en Weekdot (7, 14 o 30 días) se ven en gris en vez de desaparecer. Los resúmenes de semana y mes pueden mostrar los días pasados, y el widget de cuenta atrás puede mostrar la última vez («hace 3 días»). El historial más antiguo se elimina solo.",
        "Tidligere begivenheder bliver på dashboardet: med Historik på Homey i Weekdot (7, 14 eller 30 dage) bliver de grå i stedet for at forsvinde. Uge- og månedsoversigten kan vise tidligere dage, og nedtællingswidgetten kan vise sidste gang (»for 3 dage siden«). Ældre historik fjernes automatisk.",
        "Прошедшие события остаются на панели: с «Историей на Homey» в Weekdot (7, 14 или 30 дней) они становятся серыми, а не исчезают. Обзоры недели и месяца могут показывать прошедшие дни, а виджет обратного отсчёта — последний раз («3 дня назад»). Более старая история удаляется автоматически.",
        "Minione wydarzenia zostają na pulpicie: z Historią na Homey w Weekdot (7, 14 lub 30 dni) stają się szare zamiast znikać. Przegląd tygodnia i miesiąca może pokazywać minione dni, a widżet odliczania ostatni raz („3 dni temu”). Starsza historia jest usuwana automatycznie.",
        "지난 일정이 대시보드에 남습니다: Weekdot에서 Homey 기록(7, 14 또는 30일)을 켜면 사라지지 않고 회색으로 표시됩니다. 주간·월간 개요에 지난 날짜를 표시할 수 있고, 카운트다운 위젯은 마지막 시점(“3일 전”)을 보여 줄 수 있습니다. 오래된 기록은 자동으로 삭제됩니다.",
        "تبقى المواعيد الماضية على لوحة التحكم: مع «السجل على Homey» في Weekdot ‏(7 أو 14 أو 30 يومًا) تظهر رمادية بدلًا من أن تختفي. يمكن لنظرتي الأسبوع والشهر إظهار الأيام الماضية، ويمكن لأداة العد التنازلي إظهار آخر مرة («منذ 3 أيام»). يُحذف السجل الأقدم تلقائيًا.")

    CHANGELOG["1.1.7"] = T(
        "Fixed a typo in a Dutch message.",
        "Typfout in een Nederlandse melding verbeterd.",
        "Tippfehler in einer niederländischen Meldung behoben.",
        "Faute de frappe corrigée dans un message néerlandais.",
        "Corretto un errore di battitura in un messaggio olandese.",
        "Stavfel i ett nederländskt meddelande rättat.",
        "Skrivefeil i en nederlandsk melding rettet.",
        "Corregida una errata en un mensaje en neerlandés.",
        "Stavefejl i en nederlandsk besked rettet.",
        "Исправлена опечатка в сообщении на нидерландском.",
        "Poprawiono literówkę w niderlandzkim komunikacie.",
        "네덜란드어 메시지의 오타를 수정했습니다.",
        "تم تصحيح خطأ إملائي في رسالة باللغة الهولندية.")

    CHANGELOG["1.1.8"] = T(
        "The icons of the Weekdot status device and its values are shown correctly again.",
        "De iconen van het apparaat Weekdot-status en zijn waarden worden weer goed getoond.",
        "Die Symbole des Geräts Weekdot-Status und seiner Werte werden wieder richtig angezeigt.",
        "Les icônes de l'appareil Statut Weekdot et de ses valeurs s'affichent de nouveau correctement.",
        "Le icone del dispositivo Stato Weekdot e dei suoi valori vengono di nuovo mostrate correttamente.",
        "Ikonerna för enheten Weekdot-status och dess värden visas rätt igen.",
        "Ikonene for enheten Weekdot-status og verdiene vises riktig igjen.",
        "Los iconos del dispositivo Estado de Weekdot y de sus valores vuelven a mostrarse correctamente.",
        "Ikonerne for enheden Weekdot-status og dens værdier vises korrekt igen.",
        "Значки устройства «Статус Weekdot» и его значений снова отображаются правильно.",
        "Ikony urządzenia Status Weekdot i jego wartości znów wyświetlają się poprawnie.",
        "Weekdot 상태 기기와 그 값의 아이콘이 다시 올바르게 표시됩니다.",
        "تظهر أيقونات جهاز حالة Weekdot وقيمه بشكل صحيح مرة أخرى.")
