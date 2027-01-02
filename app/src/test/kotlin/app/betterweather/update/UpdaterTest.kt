package app.betterweather.update

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import app.betterweather.ui.theme.BetterWeatherTheme
import app.betterweather.ui.theme.ThemeChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class UpdaterTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val json = """
        {"published_at":"2026-12-16T07:27:49Z",
         "body":"Version 1.0.0, built from main at 613a5e8.\n\nversionCode: 57",
         "assets":[{"name":"BetterWeather-1.0.0.apk","size":10276000,
           "browser_download_url":"https://github.com/patschgoo/BetterWeather/releases/download/latest/BetterWeather-1.0.0.apk"}]}
    """.trimIndent()

    private val release = Release("1.0.0", 57, Instant.parse("2026-12-16T07:27:49Z"),
        "https://github.com/patschgoo/BetterWeather/releases/download/latest/BetterWeather-1.0.0.apk", 10276000)

    @Test fun readsTheLatestRelease() {
        assertEquals(release, Updater.parse(json))
    }

    @Test fun olderReleasesWithoutABuildNumberAreIgnored() {
        assertNull(Updater.parse(json.replace("versionCode: 57", "")))
        assertNull(Updater.parse("""{"body":"versionCode: 3","assets":[]}"""))
    }

    @Test fun rendersBannerSettingsRowsAndDownload() {
        rule.setContent {
            BetterWeatherTheme(ThemeChoice.DARK_GREY) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.width(390.dp)) {
                        UpdateBannerCard(release, {}, {})
                        AppUpdatesRows(UpdateState.Available(release), 0L, true, {}, {}, {})
                        DownloadContent(UpdateState.Downloading(release, 6_400_000, 10_276_000)) {}
                        DownloadContent(UpdateState.Downloading(release, 1, 1), installing = true) {}
                    }
                }
            }
        }
        rule.onNodeWithText("New version ready").assertExists()
        rule.onNodeWithText("Version ${app.betterweather.BuildConfig.VERSION_NAME} → 1.0.0 is ready").assertExists()
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        File(File("build/screenshots").apply { mkdirs() }, "update-parts.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun aFoundUpdateIsStillThereAfterTheAppWasClosed() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        Updater.remember(context, release)
        assertEquals(release, Updater.found(context, installed = 56))
        assertNull("installed meanwhile", Updater.found(context, installed = 57))
        Updater.remember(context, null)
        assertNull(Updater.found(context, installed = 1))
    }
}
