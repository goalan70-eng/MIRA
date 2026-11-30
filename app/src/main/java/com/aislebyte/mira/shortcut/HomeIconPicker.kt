package com.aislebyte.mira.shortcut

import com.aislebyte.mira.avatar.AvatarImage
import kotlin.random.Random

internal data class HomeIconChoice(val image:AvatarImage,val look:HomeIconLook)

/**
 * While a glitch lasts, a stored horror portrait is shown as it is. Without one, the selected face gets
 * the scene's filter. The same horror portrait is not chosen twice in a row when there is another.
 */
internal class HomeIconPicker(private val index:(Int)->Int={Random.nextInt(it)}) {
    private var last:Int?=null
    fun pick(look:HomeIconLook,face:AvatarImage,horror:List<AvatarImage>):HomeIconChoice {
        if(look==HomeIconLook.NORMAL || horror.isEmpty()) return HomeIconChoice(face,look)
        val fresh=horror.filterNot{it.png.contentHashCode()==last}.ifEmpty{horror}
        val chosen=fresh[index(fresh.size)]
        last=chosen.png.contentHashCode()
        return HomeIconChoice(chosen,HomeIconLook.NORMAL)
    }
}
