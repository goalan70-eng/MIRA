package com.aislebyte.mira

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** Fixture for tests of existing chat features, not a bypass in production code. Restores the flag. */
class CompletedAvatarOnboardingRule(private val completed:Boolean=true):TestRule {
    override fun apply(base:Statement,description:Description)=object:Statement() {
        override fun evaluate() {
            val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MiraApplication
            val previous=runBlocking { app.avatarOnboardingStore.read() }
            runBlocking { app.avatarOnboardingStore.write(completed) }
            try { base.evaluate() } finally { runBlocking { app.avatarOnboardingStore.write(previous) } }
        }
    }
}
