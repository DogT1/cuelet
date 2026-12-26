package com.tuvin.pixelautomations

import android.accessibilityservice.AccessibilityService
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.tuvin.pixelautomations.actions.AutoSend
import com.tuvin.pixelautomations.actions.Messaging
import com.tuvin.pixelautomations.engine.AppWatchService
import java.time.Duration
import kotlin.test.assertEquals
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAccessibilityService

/** Auto-send presses Send in the chat it was asked for, and nowhere else. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = App::class, shadows = [AutoSendTest.Screen::class])
class AutoSendTest {
    /** The window in front: Robolectric has no screen to read. */
    @Implements(AccessibilityService::class)
    class Screen : ShadowAccessibilityService() {
        @Implementation fun getRootInActiveWindow(): AccessibilityNodeInfo? = inFront

        companion object { var inFront: AccessibilityNodeInfo? = null }
    }

    private var presses = 0

    @After fun close() {
        AutoSend.clear()
        Screen.inFront = null
    }

    /** A window of [app] with a Send button in it is in front. */
    private fun show(app: String) {
        val send = AccessibilityNodeInfo().apply { packageName = app; contentDescription = "Send"; isClickable = true }
        shadowOf(send).setOnPerformActionListener { action, _ -> if (action == AccessibilityNodeInfo.ACTION_CLICK) presses++; true }
        Screen.inFront = AccessibilityNodeInfo().apply { packageName = app }.also { shadowOf(it).addChild(send) }
    }

    /** Send Location has opened Telegram with Auto-send, and the service hears of it. */
    private fun telegramOpens() {
        val service = Robolectric.setupService(AppWatchService::class.java)
        AutoSend.arm(Messaging.TELEGRAM)
        service.onAccessibilityEvent(AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = Messaging.TELEGRAM })
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
    }

    @Test fun sendIsPressedOnceInTheChat() {
        show(Messaging.TELEGRAM)
        telegramOpens()
        assertEquals(1, presses)
    }

    @Test fun nothingIsPressedInAnotherApp() {
        show("com.example.mail")
        telegramOpens()
        assertEquals(0, presses)
    }
}
