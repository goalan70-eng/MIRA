package com.aislebyte.mira

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.mira.avatar.FileAvatarAssetStore
import com.aislebyte.mira.shortcut.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeIconRendererTest {
    @Test fun localLooksAreDistinctAndNeverModifyTheSelectedPng() {
        val source=Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(source);canvas.drawColor(Color.rgb(110,170,195))
        val paint=Paint().apply{color=Color.rgb(255,210,175)}
        canvas.drawCircle(48f,42f,29f,paint);paint.color=Color.BLACK
        canvas.drawCircle(38f,39f,3f,paint);canvas.drawCircle(58f,39f,3f,paint)
        val image=FileAvatarAssetStore.fromBitmap(source);source.recycle()
        val original=image.png.copyOf();val hashes=mutableSetOf<Int>()
        for(look in HomeIconLook.entries) {
            val rendered=HomeIconRenderer.render(image,look)
            assertEquals(256,rendered.width);assertEquals(256,rendered.height)
            val pixels=IntArray(256*256);rendered.getPixels(pixels,0,256,0,0,256,256)
            hashes+=pixels.contentHashCode();rendered.recycle()
            assertArrayEquals(original,image.png)
        }
        assertEquals("Each supported look must produce a different presentation",4,hashes.size)
    }
    @Test(expected=IllegalArgumentException::class) fun oversizedSourcesAreRejectedBeforeDecodingPixels() {
        val bitmap=Bitmap.createBitmap(1537,1,Bitmap.Config.ARGB_8888)
        val output=java.io.ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.PNG,100,output);bitmap.recycle()
        HomeIconRenderer.render(com.aislebyte.mira.avatar.AvatarImage(output.toByteArray()),HomeIconLook.NORMAL)
    }
}
