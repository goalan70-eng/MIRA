package com.aislebyte.mira.shortcut

import android.graphics.*
import androidx.core.graphics.createBitmap
import com.aislebyte.mira.avatar.AvatarImage

/** Creates a small, independent icon bitmap. Never mutates or persists the source portrait. */
object HomeIconRenderer {
    fun render(image:AvatarImage,look:HomeIconLook,size:Int=256):Bitmap {
        require(size in 64..512)
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(image.png,0,image.png.size,bounds)
        require(bounds.outWidth in 1..1536 && bounds.outHeight in 1..1536)
        val options=BitmapFactory.Options().apply {
            inScaled=false
            while(maxOf(bounds.outWidth,bounds.outHeight)/inSampleSize.coerceAtLeast(1)>512)
                inSampleSize=inSampleSize.coerceAtLeast(1)*2
        }
        val source=requireNotNull(BitmapFactory.decodeByteArray(image.png,0,image.png.size,options))
        val base=createBitmap(size,size,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(base);canvas.drawColor(Color.rgb(12,16,24))
        val inset=size*.08f
        val scale=minOf((size-2*inset)/source.width,(size-2*inset)/source.height)
        val width=source.width*scale;val height=source.height*scale
        canvas.drawBitmap(source,null,RectF((size-width)/2,(size-height)/2,(size+width)/2,(size+height)/2),Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        source.recycle()
        if(look==HomeIconLook.NORMAL) return base
        val output=base.copy(Bitmap.Config.ARGB_8888,true)
        val target=Canvas(output)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        when(look) {
            HomeIconLook.FRACTURE -> {
                paint.alpha=200
                paint.colorFilter=PorterDuffColorFilter(Color.rgb(115,178,194),PorterDuff.Mode.MULTIPLY)
                for((index,fraction) in listOf(.28f,.48f,.67f).withIndex()) {
                    val top=(size*fraction).toInt();val band=(size*.07f).toInt();val shift=if(index%2==0) size*.05f else -size*.04f
                    target.drawBitmap(base,Rect(0,top,size,top+band),RectF(shift,top.toFloat(),size+shift,(top+band).toFloat()),paint)
                }
            }
            HomeIconLook.ECHO -> {
                target.drawColor(Color.argb(65,0,0,18));paint.alpha=75
                paint.colorFilter=PorterDuffColorFilter(Color.rgb(137,173,198),PorterDuff.Mode.MULTIPLY)
                target.drawBitmap(base,size*.055f,0f,paint);target.drawBitmap(base,-size*.04f,0f,paint)
            }
            HomeIconLook.SIGNAL_LOSS -> {
                paint.colorFilter=ColorMatrixColorFilter(ColorMatrix().apply{setSaturation(0f)})
                target.drawBitmap(base,0f,0f,paint)
                paint.colorFilter=null;paint.color=Color.argb(90,8,12,20)
                target.drawRect(0f,size*.48f,size.toFloat(),size*.56f,paint)
                paint.color=Color.argb(25,0,0,0)
                for(y in 0 until size step 8) target.drawRect(0f,y.toFloat(),size.toFloat(),y+2f,paint)
            }
            HomeIconLook.NORMAL -> Unit
        }
        base.recycle();return output
    }
}
