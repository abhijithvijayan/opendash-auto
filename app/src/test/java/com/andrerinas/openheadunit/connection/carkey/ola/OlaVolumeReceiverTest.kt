package com.andrerinas.openheadunit.connection.carkey.ola

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import android.view.KeyEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = android.app.Application::class)
class OlaVolumeReceiverTest {

    private val context = RuntimeEnvironment.getApplication()
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val sent = mutableListOf<Int>()
    private val receiver = OlaVolumeReceiver { _, key -> sent += key }

    @Before fun start() {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 6, 0)
        receiver.register(context)
    }

    @After fun stop() = receiver.unregister()

    private val volume get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)

    /** The music volume goes to [level], as Android tells every app. */
    private fun change(level: Int, afterMs: Long = 200) {
        shadowOf(Looper.getMainLooper()).idleFor(afterMs, TimeUnit.MILLISECONDS)
        val was = volume
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)
        context.sendBroadcast(
            Intent(OlaVolumeReceiver.VOLUME_CHANGED_ACTION)
                .putExtra(OlaVolumeReceiver.EXTRA_STREAM_TYPE, AudioManager.STREAM_MUSIC)
                .putExtra(OlaVolumeReceiver.EXTRA_PREV_VALUE, was)
                .putExtra(OlaVolumeReceiver.EXTRA_VALUE, level),
        )
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun quiet() = shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)

    @Test fun `a session leaves the volume where the rider had it`() {
        assertEquals(6, volume)
        change(9)
        receiver.unregister()
        assertEquals(9, volume)
    }

    @Test fun `levels set by the phone are never answered, so there is no loop`() {
        // What the phone set on a rider's Gen 1, 2026-12-25.
        for (level in listOf(1, 0, 8, 0, 6, 4, 3, 0)) {
            change(level, afterMs = 500)
            assertEquals(level, volume)
        }
        quiet()
        assertEquals(emptyList<Int>(), sent)
        assertEquals(0, volume)
    }

    @Test fun `a press is only volume`() {
        change(7)
        quiet()
        assertEquals(7, volume)
        assertEquals(emptyList<Int>(), sent)
    }

    @Test fun `three quick presses skip once and put the volume back`() {
        change(7); change(8); change(9)
        quiet()
        assertEquals(listOf(KeyEvent.KEYCODE_MEDIA_NEXT), sent)
        assertEquals(6, volume)
        change(5); change(4); change(3)
        quiet()
        assertEquals(listOf(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS), sent)
        assertEquals(6, volume)
    }

    @Test fun `a slider dragged across the volume skips nothing`() {
        for (level in 7..12) change(level, afterMs = 60)
        quiet()
        assertEquals(emptyList<Int>(), sent)
        assertEquals(12, volume)
    }
}
