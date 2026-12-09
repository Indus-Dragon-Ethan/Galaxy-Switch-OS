package com.galaxyswitchos.com

import android.view.InputDevice
import android.view.KeyEvent
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class ControlPanelShortcutTest {
    private val instrumentation get()=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
    private fun checkGesture(block: (HomeModeGesture,java.util.concurrent.atomic.AtomicInteger,java.util.concurrent.atomic.AtomicInteger,java.util.concurrent.atomic.AtomicInteger)->Unit) {
        val short=java.util.concurrent.atomic.AtomicInteger();val long=java.util.concurrent.atomic.AtomicInteger();val double=java.util.concurrent.atomic.AtomicInteger()
        lateinit var gesture:HomeModeGesture
        instrumentation.runOnMainSync {gesture=HomeModeGesture(android.os.Handler(android.os.Looper.getMainLooper()),{short.incrementAndGet()},{long.incrementAndGet()},{double.incrementAndGet()})}
        try {block(gesture,short,long,double)} finally {instrumentation.runOnMainSync {gesture.reset()}}
    }
    private fun event(gesture:HomeModeGesture,action:Int,time:Long,repeat:Int=0,flags:Int=0) {
        instrumentation.runOnMainSync {assertTrue(gesture.handle(KeyEvent(time,time,action,KeyEvent.KEYCODE_BUTTON_MODE,repeat,0,-1,0,flags,InputDevice.SOURCE_GAMEPAD)))}
    }
    @Test fun shortPulseWaitsForReleaseAndDoesNotRepeat()=checkGesture {gesture,short,long,double ->
        val t=android.os.SystemClock.uptimeMillis()
        event(gesture,KeyEvent.ACTION_DOWN,t)
        assertEquals(0,short.get())
        event(gesture,KeyEvent.ACTION_DOWN,t+20,repeat=1)
        event(gesture,KeyEvent.ACTION_UP,t+60)
        android.os.SystemClock.sleep(480)
        assertEquals(1,short.get());assertEquals(0,long.get());assertEquals(0,double.get())
    }
    @Test fun holdFiresOnceWhileHeldAndNeverOpensTheShortActionOnRelease()=checkGesture {gesture,short,long,double ->
        val t=android.os.SystemClock.uptimeMillis()
        event(gesture,KeyEvent.ACTION_DOWN,t)
        android.os.SystemClock.sleep(550)
        assertEquals(1,long.get())
        event(gesture,KeyEvent.ACTION_DOWN,t+560,repeat=2)
        event(gesture,KeyEvent.ACTION_UP,t+600)
        android.os.SystemClock.sleep(480)
        assertEquals(0,short.get());assertEquals(1,long.get());assertEquals(0,double.get())
    }
    @Test fun doublePulseIsReservedWithoutOpeningTheShortAction()=checkGesture {gesture,short,long,double ->
        val t=android.os.SystemClock.uptimeMillis()
        event(gesture,KeyEvent.ACTION_DOWN,t);event(gesture,KeyEvent.ACTION_UP,t+30)
        event(gesture,KeyEvent.ACTION_DOWN,t+100);event(gesture,KeyEvent.ACTION_UP,t+140)
        event(gesture,KeyEvent.ACTION_DOWN,t+250);event(gesture,KeyEvent.ACTION_UP,t+290)
        event(gesture,KeyEvent.ACTION_DOWN,t+400);event(gesture,KeyEvent.ACTION_UP,t+440)
        android.os.SystemClock.sleep(480)
        assertEquals(0,short.get());assertEquals(0,long.get());assertEquals(1,double.get())
    }
    @Test fun canceledPulseDoesNothingAndOnlyControllerHomeIsRecognized()=checkGesture {gesture,short,long,double ->
        val t=android.os.SystemClock.uptimeMillis()
        event(gesture,KeyEvent.ACTION_DOWN,t);event(gesture,KeyEvent.ACTION_UP,t+40,flags=KeyEvent.FLAG_CANCELED)
        android.os.SystemClock.sleep(480)
        assertEquals(0,short.get());assertEquals(0,long.get());assertEquals(0,double.get())
        assertTrue(isHomeModeButton(KeyEvent(t,t,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_HOME,0,0,-1,0,0,InputDevice.SOURCE_GAMEPAD)))
        assertFalse(isHomeModeButton(KeyEvent(t,t,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_HOME,0,0,-1,0,0,InputDevice.SOURCE_KEYBOARD)))
        assertFalse(isHomeModeButton(KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BUTTON_START)))
    }

    @Test fun disconnectWithoutAnAccessibilityConnectionDoesNotCrash() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val service=GlobalControlPanelService()
            android.content.ContextWrapper::class.java.getDeclaredMethod("attachBaseContext",android.content.Context::class.java)
                .apply {isAccessible=true}.invoke(service,androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext)
            service.onUnbind(android.content.Intent())
            service.onDestroy()
        }
    }
}
