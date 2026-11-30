package com.aislebyte.mira

import android.accessibilityservice.AccessibilityService
import android.content.pm.ShortcutManager
import android.graphics.*
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.avatar.FileAvatarAssetStore
import com.aislebyte.mira.shortcut.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in OS pinning test on an emulator, using an isolated shortcut ID and synthetic image. */
@RunWith(AndroidJUnit4::class)
class HomeShortcutPlatformTest {
    @get:Rule val onboarding=CompletedAvatarOnboardingRule()
    private val fixtureSuffix=java.util.UUID.randomUUID().toString().take(6)
    private val fixtureLabel="MIRA test $fixtureSuffix"
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val automation get()=instrumentation.uiAutomation
    private fun nodes():List<AccessibilityNodeInfo> {
        val root=automation.rootInActiveWindow ?: return emptyList()
        val result=mutableListOf<AccessibilityNodeInfo>();val queue=java.util.ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while(queue.isNotEmpty()) {
            val node=queue.removeFirst();result+=node
            for(i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return result
    }
    private fun waitFor(message:String,condition:()->Boolean) {
        val deadline=SystemClock.uptimeMillis()+15_000
        while(SystemClock.uptimeMillis()<deadline) { if(condition()) return;SystemClock.sleep(150) }
        fail(message)
    }
    // Launcher GPU resampling can round edge/badge channels by 1/255 between otherwise identical frames.
    private fun sameIcon(a:IntArray?,b:IntArray?):Boolean {
        if(a==null || b==null || a.size!=b.size) return false
        return a.indices.all { i -> listOf(0,8,16,24).all { shift ->
            kotlin.math.abs(((a[i] ushr shift) and 255)-((b[i] ushr shift) and 255))<=2
        } }
    }
    private fun stablePixels():IntArray {
        var previous:IntArray?=null;var repeats=0
        waitFor("Home icon did not settle") {
            val current=iconPixels()
            if(sameIcon(current,previous)) repeats++ else repeats=0
            previous=current
            repeats>=5
        }
        return requireNotNull(previous)
    }
    private fun click(node:AccessibilityNodeInfo):Boolean {
        var current:AccessibilityNodeInfo?=node
        repeat(6) {
            val target=current ?: return false
            if(target.isClickable) return target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            current=target.parent
        }
        return false
    }
    private fun fixtureNode()=nodes().firstOrNull {
        it.isVisibleToUser && (it.text?.toString()==fixtureLabel || it.contentDescription?.toString()==fixtureLabel)
    }
    private fun iconPixels(snapshot:String?=null):IntArray? {
        val node=fixtureNode() ?: return null
        val bounds=Rect();node.getBoundsInScreen(bounds)
        if(bounds.width()<8 || bounds.height()<8) return null
        val screenshot=automation.takeScreenshot() ?: return null
        val software=screenshot.copy(Bitmap.Config.ARGB_8888,false);screenshot.recycle()
        return try {
            val side=(bounds.width()/2).coerceAtLeast(1)
            val left=bounds.left+bounds.width()/4;val top=bounds.top+bounds.width()/4
            if(left<0 || top<0 || left+side>software.width || top+side>software.height) null else {
                if(snapshot!=null) {
                    val crop=Bitmap.createBitmap(software,left,top,side,side)
                    java.io.File(instrumentation.targetContext.cacheDir,"shortcut-$snapshot.png").outputStream().use {crop.compress(Bitmap.CompressFormat.PNG,100,it)}
                    crop.recycle()
                }
                val pixels=IntArray(side*side);software.getPixels(pixels,0,side,left,top,side,side);pixels
            }
        } finally {software.recycle()}
    }
    @Test fun actualLauncherConfirmsPinsChangesRestoresAndOpensMira()=runBlocking {
        assumeTrue("Requires verifyHomeShortcutPin=true on the controlled emulator",
            InstrumentationRegistry.getArguments().getString("verifyHomeShortcutPin")=="true")
        assumeTrue("Never put synthetic shortcut fixtures on a personal phone",Build.MODEL.contains("sdk_gphone"))
        val context=instrumentation.targetContext
        val manager=context.getSystemService(ShortcutManager::class.java)
        assumeTrue(manager.isRequestPinShortcutSupported)
        val id="mira-shortcut-verification-$fixtureSuffix"
        assumeTrue("Preserve any existing fixture",manager.pinnedShortcuts.none{it.id==id && it.isEnabled})
        val bitmap=Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap);canvas.drawColor(Color.rgb(110,170,195))
        val paint=Paint().apply{color=Color.rgb(255,210,175)};canvas.drawCircle(48f,42f,29f,paint)
        val image=FileAvatarAssetStore.fromBitmap(bitmap);bitmap.recycle()
        val dark=Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888)
        Canvas(dark).apply {drawColor(Color.rgb(20,8,12));drawCircle(48f,48f,20f,Paint().apply{color=Color.WHITE})}
        val eerie=FileAvatarAssetStore.fromBitmap(dark);dark.recycle()
        // A stored horror portrait replaces the filtered copy of the face while the glitch lasts.
        val port=AndroidHomeShortcutPort(context,{image},id,fixtureLabel,horror={listOf(eerie)})
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                assertTrue(port.requestPin())
                waitFor("Native launcher confirmation was not displayed") {
                    nodes().filter { node -> node.isVisibleToUser && node.text?.toString()?.trim()?.lowercase() in
                        setOf("add to home screen","add","홈 화면에 추가","추가") }.any(::click)
                }
                waitFor("Launcher never confirmed that the shortcut was pinned") {
                    manager.pinnedShortcuts.any{it.id==id && it.isEnabled}
                }
                assertTrue(automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME))
                var normal:IntArray?=null
                waitFor("Pinned shortcut did not appear on the home screen") {normal=iconPixels();normal!=null}
                normal=stablePixels();assertTrue(sameIcon(normal,iconPixels("normal")))
                assertTrue(port.update(HomeIconLook.FRACTURE))
                waitFor("Launcher did not display the changed bitmap") {iconPixels()?.let{!sameIcon(it,normal)}==true}
                assertFalse(sameIcon(normal,stablePixels()));iconPixels("glitch");assertTrue(port.update(HomeIconLook.NORMAL))
                try {waitFor("Launcher did not restore the original bitmap") {sameIcon(iconPixels(),normal)}} finally {iconPixels("restored")}
                assertTrue(click(requireNotNull(fixtureNode())))
                waitFor("Tapping the personalized shortcut did not open MIRA") {
                    automation.rootInActiveWindow?.packageName?.toString()==context.packageName
                }
                instrumentation.sendStatus(0,Bundle().apply {
                    putBoolean("native_pin_confirmation_verified",true)
                    putBoolean("native_icon_bitmap_change_verified",true)
                    putBoolean("native_icon_bitmap_restore_verified",true)
                    putBoolean("native_shortcut_launch_verified",true)
                    putBoolean("synthetic_avatar_fixture",true)
                    putInt("screenshot_channel_tolerance",2)
                    putBoolean("cloud_model_called",false)
                })
            }
        } finally {
            manager.disableShortcuts(listOf(id),"Verification fixture completed")
            port.clearRecovery()
        }
    }
}
