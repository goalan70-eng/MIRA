package com.aislebyte.mira.shortcut

import com.aislebyte.mira.avatar.AvatarImage
import org.junit.Assert.*
import org.junit.Test

class HomeIconPickerTest {
    private val face=AvatarImage(byteArrayOf(1))
    private val first=AvatarImage(byteArrayOf(2))
    private val second=AvatarImage(byteArrayOf(3))

    @Test fun restoringAlwaysShowsTheSelectedFace() {
        val choice=HomeIconPicker().pick(HomeIconLook.NORMAL,face,listOf(first,second))
        assertSame(face,choice.image);assertEquals(HomeIconLook.NORMAL,choice.look)
    }
    @Test fun withoutAHorrorPortraitTheFaceKeepsTheSceneFilter() {
        val choice=HomeIconPicker().pick(HomeIconLook.ECHO,face,emptyList())
        assertSame(face,choice.image);assertEquals(HomeIconLook.ECHO,choice.look)
    }
    @Test fun horrorPortraitsAreShownUnfilteredAndDoNotRepeatInARow() {
        val picker=HomeIconPicker{0}
        val shown=List(4){picker.pick(HomeIconLook.FRACTURE,face,listOf(first,second))}
        assertEquals(listOf(first,second,first,second),shown.map{it.image})
        assertTrue(shown.all{it.look==HomeIconLook.NORMAL})
    }
    @Test fun theOnlyHorrorPortraitMayRepeat() {
        val picker=HomeIconPicker()
        repeat(3){assertSame(first,picker.pick(HomeIconLook.SIGNAL_LOSS,face,listOf(first)).image)}
    }
}
