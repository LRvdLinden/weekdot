package nl.lrvdlinden.weekdot

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import nl.lrvdlinden.weekdot.core.Appearance
import nl.lrvdlinden.weekdot.core.ViewMode
import nl.lrvdlinden.weekdot.ui.MainScreen
import nl.lrvdlinden.weekdot.ui.SettingsScreen
import nl.lrvdlinden.weekdot.ui.WeekdotTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.test.core.app.ApplicationProvider

/** Renders the main screens to PNG (build/outputs/roborazzi) so the layout can be checked without a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class ScreensTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() { App.init(ApplicationProvider.getApplicationContext()) }

    private fun shot(name: String, view: ViewMode = ViewMode.WEEK, dark: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
        App.settings.update { it.copy(onboardingDone = true, lastView = view, appearance = if (dark) Appearance.DARK else Appearance.LIGHT, showWeather = false) }
        rule.setContent { WeekdotTheme(App.settings.value) { Box(Modifier.fillMaxSize()) { content() } } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screens/$name.png")
    }

    @Test fun week() = shot("week") { MainScreen(App.settings.value) }
    @Test fun weekDark() = shot("week-dark", dark = true) { MainScreen(App.settings.value) }
    @Test fun day() = shot("day", ViewMode.DAY) { MainScreen(App.settings.value) }
    @Test fun month() = shot("month", ViewMode.MONTH_LIST) { MainScreen(App.settings.value) }
    @Test fun year() = shot("year", ViewMode.YEAR) { MainScreen(App.settings.value) }
    @Test fun settings() = shot("settings") { SettingsScreen(App.settings.value) }
}
