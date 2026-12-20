package app.kapsula.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.kapsula.LaunchIntentParser
import app.kapsula.R
import app.kapsula.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuickNoteWidgetTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun createQuickNoteIntentTargetsMainActivityWithQuickNoteAction() {
        val intent = QuickNoteWidget.createQuickNoteIntent(context)
        assertEquals(LaunchIntentParser.ACTION_QUICK_NOTE, intent.action)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP) != 0)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0)
    }

    @Test
    fun createQuickNotePendingIntentWrapsQuickNoteIntent() {
        val pendingIntent = QuickNoteWidget.createQuickNotePendingIntent(context)
        assertNotNull(pendingIntent)

        val shadow = Shadows.shadowOf(pendingIntent)
        val savedIntent = shadow.savedIntent
        assertNotNull(savedIntent)
        assertEquals(LaunchIntentParser.ACTION_QUICK_NOTE, savedIntent.action)
        assertEquals(MainActivity::class.java.name, savedIntent.component?.className)
    }

    @Test
    fun onUpdateCompletesWithoutErrorForWidgetIds() {
        val manager = AppWidgetManager.getInstance(context)
        val shadowManager = Shadows.shadowOf(manager)
        val widgetId = shadowManager.createWidget(
            QuickNoteWidget::class.java,
            R.layout.widget_quick_note
        )
        val widget = QuickNoteWidget()
        widget.onUpdate(context, manager, intArrayOf(widgetId))
        val views = shadowManager.getViewFor(widgetId)
        assertNotNull(views)
    }
}
