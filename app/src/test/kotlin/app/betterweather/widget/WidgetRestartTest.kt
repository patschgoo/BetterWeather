package app.betterweather.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** After a restart every widget is a spinner until the app draws it; these keep it from staying one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WidgetRestartTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() = WorkManagerTestInitHelper.initializeTestWorkManager(context)

    private fun place(): Int {
        val manager = AppWidgetManager.getInstance(context)
        shadowOf(manager).setAllowedToBindAppWidgets(true)
        manager.bindAppWidgetIdIfAllowed(7, ComponentName(context, ClockWidgetReceiver::class.java))
        return 7
    }

    private fun waiting(name: String) = WorkManager.getInstance(context).getWorkInfosForUniqueWork(name).get().any { it.state != WorkInfo.State.CANCELLED }

    @Test fun drawsSavedForecastWhileTheNetworkHangs() = runBlocking {
        val network = CompletableDeferred<String>()
        val (first, pending) = firstData { savedOnly -> if (savedOnly) "saved" else network.await() }
        assertEquals("saved", first)
        network.complete("fresh")
        assertEquals("fresh", pending!!.await())
    }

    @Test fun drawsFreshForecastWhenItIsQuick() = runBlocking {
        val (first, pending) = firstData { savedOnly -> if (savedOnly) "saved" else "fresh" }
        assertEquals("fresh", first)
        assertNull(pending)
    }

    @Test fun nothingSavedStillDraws() = runBlocking {
        val (first, _) = firstData<String?> { savedOnly -> if (savedOnly) null else awaitCancellation() }
        assertNull(first)
    }

    @Test fun drawWorkRunsAgainUntilEveryWidgetIsDrawn() = runTest {
        val id = place()
        val worker = { TestListenableWorkerBuilder<WidgetRefresh.DrawWorker>(context).build() }
        assertEquals(ListenableWorker.Result.retry(), worker().doWork())
        WidgetData.drew(id)
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
    }

    @Test fun restartDrawsAndReloads() {
        val boot = Intent(Intent.ACTION_BOOT_COMPLETED)
        WidgetRefresh.BootReceiver().onReceive(context, boot)
        assertTrue("no widget placed, nothing to do", !waiting("widget-refresh-draw"))
        place()
        WidgetRefresh.BootReceiver().onReceive(context, boot)
        listOf("widget-refresh-draw", "widget-refresh", "widget-refresh-now").forEach { assertTrue(it, waiting(it)) }
    }
}
