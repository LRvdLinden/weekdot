# Texts added in Weekdot for Homey 1.1.9 (13 languages: en nl de fr it sv no es da ru pl ko ar).
# Read by strings.py (extend) and generate.py.


def extend(S, C, R, W, T, CHANGELOG):
    # ---- settings: download buttons for the Weekdot app (above the More Apps card) ----
    R["stores.section"] = T("Weekdot app","Weekdot-app","Weekdot-App","App Weekdot","App Weekdot","Weekdot-appen","Weekdot-appen","App Weekdot","Weekdot-appen","Приложение Weekdot","Aplikacja Weekdot","Weekdot 앱","تطبيق Weekdot")
    R["stores.text"] = T(
        "The free Weekdot app for iPhone, iPad, Mac and Android sends your events to this Homey app.",
        "De gratis Weekdot-app voor iPhone, iPad, Mac en Android stuurt je afspraken naar deze Homey-app.",
        "Die kostenlose Weekdot-App für iPhone, iPad, Mac und Android sendet deine Termine an diese Homey-App.",
        "L’app gratuite Weekdot pour iPhone, iPad, Mac et Android envoie vos événements à cette app Homey.",
        "L’app gratuita Weekdot per iPhone, iPad, Mac e Android invia i tuoi eventi a questa app Homey.",
        "Den kostnadsfria Weekdot-appen för iPhone, iPad, Mac och Android skickar dina händelser till den här Homey-appen.",
        "Den gratis Weekdot-appen for iPhone, iPad, Mac og Android sender avtalene dine til denne Homey-appen.",
        "La app gratuita Weekdot para iPhone, iPad, Mac y Android envía tus eventos a esta app de Homey.",
        "Den gratis Weekdot-app til iPhone, iPad, Mac og Android sender dine begivenheder til denne Homey-app.",
        "Бесплатное приложение Weekdot для iPhone, iPad, Mac и Android отправляет ваши события в это приложение Homey.",
        "Darmowa aplikacja Weekdot na iPhone’a, iPada, Maca i Androida wysyła Twoje wydarzenia do tej aplikacji Homey.",
        "iPhone, iPad, Mac, Android용 무료 Weekdot 앱이 일정을 이 Homey 앱으로 보냅니다.",
        "يرسل تطبيق Weekdot المجاني لأجهزة iPhone وiPad وMac وAndroid أحداثك إلى تطبيق Homey هذا.")
    R["stores.apple_a11y"] = T("Download Weekdot on the App Store","Download Weekdot in de App Store","Weekdot im App Store laden","Télécharger Weekdot dans l’App Store","Scarica Weekdot dall’App Store","Hämta Weekdot i App Store","Last ned Weekdot fra App Store","Descargar Weekdot en el App Store","Hent Weekdot i App Store","Загрузить Weekdot в App Store","Pobierz Weekdot z App Store","App Store에서 Weekdot 다운로드","تنزيل Weekdot من App Store")
    R["stores.android_top"] = T("Download for","Download voor","Download für","Télécharger pour","Scarica per","Hämta för","Last ned for","Descargar para","Hent til","Загрузить для","Pobierz na","다운로드:","تنزيل لـ")
    R["stores.android_a11y"] = T("Download Weekdot for Android","Download Weekdot voor Android","Weekdot für Android laden","Télécharger Weekdot pour Android","Scarica Weekdot per Android","Hämta Weekdot för Android","Last ned Weekdot for Android","Descargar Weekdot para Android","Hent Weekdot til Android","Загрузить Weekdot для Android","Pobierz Weekdot na Androida","Android용 Weekdot 다운로드","تنزيل Weekdot لنظام Android")

    CHANGELOG["1.1.9"] = T(
        "Small improvements to the settings page.",
        "Kleine verbeteringen in de instellingenpagina.",
        "Kleine Verbesserungen auf der Einstellungsseite.",
        "Petites améliorations de la page des réglages.",
        "Piccoli miglioramenti nella pagina delle impostazioni.",
        "Små förbättringar på inställningssidan.",
        "Små forbedringer på innstillingssiden.",
        "Pequeñas mejoras en la página de ajustes.",
        "Små forbedringer på indstillingssiden.",
        "Небольшие улучшения на странице настроек.",
        "Drobne ulepszenia strony ustawień.",
        "설정 페이지를 조금 개선했습니다.",
        "تحسينات صغيرة على صفحة الإعدادات.")
