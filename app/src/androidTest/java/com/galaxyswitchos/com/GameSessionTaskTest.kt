package com.galaxyswitchos.com

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class SessionFixtureActivity : Activity()

class GameSessionTaskTest {
    @Test fun externalGameUsesItsOwnTask() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val launcher = instrumentation.targetContext
        val fixture = instrumentation.context.packageName
        assertTrue(launchInstalledApp(launcher, fixture, game = true))
        val shell = instrumentation.uiAutomation
        fun shellText(command: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(
            shell.executeShellCommand(command)).bufferedReader().use { it.readText() }
        try {
            var found = false
            for (attempt in 0 until 30) {
                val activities = shellText("dumpsys activity activities")
                found = activities.lineSequence().any {
                    it.contains("Task{") && it.contains(fixture) && it.contains("type=standard")
                }
                if (found) break
                SystemClock.sleep(100)
            }
            assertTrue("Android must own a separate task for the external app", found)
        } finally {
            launcher.startActivity(Intent(launcher, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
