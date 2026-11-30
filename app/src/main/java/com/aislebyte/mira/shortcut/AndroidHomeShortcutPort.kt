package com.aislebyte.mira.shortcut

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.*
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import com.aislebyte.mira.MainActivity
import com.aislebyte.mira.MiraApplication
import com.aislebyte.mira.R
import com.aislebyte.mira.avatar.AvatarImage
import kotlinx.coroutines.*

/** All binder, image and preference work is performed off the UI thread. */
class AndroidHomeShortcutPort(private val context:Context,private val avatar:suspend ()->AvatarImage?,
    private val shortcutId:String=ID,private val label:String=context.getString(R.string.app_name),
    private val sourceRevision:()->Long={0L},
    private val horror:suspend (AvatarImage)->List<AvatarImage> = {emptyList()}):HomeShortcutPort {
    private val picker=HomeIconPicker()
    private val dueKey="$shortcutId:due"
    private val manager=context.getSystemService(ShortcutManager::class.java)
    private val alarms=context.getSystemService(AlarmManager::class.java)
    private val prefs=context.getSharedPreferences("home-shortcut-recovery",Context.MODE_PRIVATE)
    override suspend fun supported()=withContext(Dispatchers.IO){manager.isRequestPinShortcutSupported}
    override suspend fun pinned()=withContext(Dispatchers.IO){manager.pinnedShortcuts.any{it.id==shortcutId && it.isEnabled}}
    override fun avatarRevision()=sourceRevision()
    override suspend fun hasAvatar()=avatar()!=null
    private suspend fun write(look:HomeIconLook,pin:Boolean):Boolean=withContext(Dispatchers.IO) {
        val image=avatar()
        if(pin && image==null) return@withContext false
        val portraits=if(look==HomeIconLook.NORMAL || image==null) emptyList() else horror(image)
        val bitmap=image?.let{
            val choice=picker.pick(look,it,portraits)
            HomeIconRenderer.render(choice.image,choice.look)
        }
        try {
            val icon=bitmap?.let{Icon.createWithAdaptiveBitmap(it)} ?: Icon.createWithResource(context,R.mipmap.ic_mila)
            val info=ShortcutInfo.Builder(context,shortcutId).setShortLabel(label)
                .setLongLabel(label).setActivity(ComponentName(context,MainActivity::class.java))
                .setIcon(icon).setIntent(Intent(context,MainActivity::class.java).setAction(Intent.ACTION_VIEW)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)).build()
            if(pin) {
                val callback=PendingIntent.getBroadcast(context,shortcutId.hashCode(),
                    Intent(context,HomeShortcutReceiver::class.java).setAction(ACTION_PIN).putExtra(EXTRA_ID,shortcutId),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                manager.requestPinShortcut(info,callback.intentSender)
            } else manager.updateShortcuts(listOf(info))
        } finally {bitmap?.recycle()}
    }
    override suspend fun requestPin()=write(HomeIconLook.NORMAL,true)
    override suspend fun update(look:HomeIconLook)=write(look,false)
    @SuppressLint("UseKtx") // The commit result is required to detect failed recovery persistence.
    override suspend fun armRecovery(id:String,dueAt:Long)=withContext(Dispatchers.IO) {
        check(prefs.edit().putString(shortcutId,id).putLong(dueKey,dueAt).commit())
        alarms.set(AlarmManager.ELAPSED_REALTIME_WAKEUP,dueAt,recoveryIntent(id))
    }
    override suspend fun recoveryTicket()=withContext(Dispatchers.IO){prefs.getString(shortcutId,null)}
    override suspend fun recoveryDueAt()=withContext(Dispatchers.IO){prefs.getLong(dueKey,-1L).takeIf{it>=0}}
    @SuppressLint("UseKtx") // Do not claim recovery is cleared when commit fails.
    override suspend fun clearRecovery()=withContext(Dispatchers.IO) {
        alarms.cancel(recoveryIntent(""));check(prefs.edit().remove(shortcutId).remove(dueKey).commit())
    }
    private fun recoveryIntent(ticket:String)=PendingIntent.getBroadcast(context,shortcutId.hashCode(),
        Intent(context,HomeShortcutReceiver::class.java).setAction(ACTION_RECOVER)
            .putExtra(EXTRA_ID,shortcutId).putExtra(EXTRA_TICKET,ticket),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    companion object {
        const val ID="mira-personal-home"
        const val ACTION_PIN="com.aislebyte.mira.HOME_SHORTCUT_PINNED"
        const val ACTION_RECOVER="com.aislebyte.mira.HOME_SHORTCUT_RECOVER"
        const val EXTRA_ID="shortcut_id"
        const val EXTRA_TICKET="recovery_ticket"
    }
}

class HomeShortcutReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.getStringExtra(AndroidHomeShortcutPort.EXTRA_ID)!=AndroidHomeShortcutPort.ID) return
        val app=context.applicationContext as? MiraApplication ?: return
        val work=when(intent.action) {
            AndroidHomeShortcutPort.ACTION_PIN -> suspend {app.homeShortcut.refresh()}
            AndroidHomeShortcutPort.ACTION_RECOVER -> {
                val ticket=intent.getStringExtra(AndroidHomeShortcutPort.EXTRA_TICKET)
                    ?.takeIf{it.matches(Regex("[A-Za-z0-9-]{1,64}"))} ?: return
                suspend {app.homeShortcut.recover(ticket)}
            }
            else -> return
        }
        val result=goAsync()
        app.shortcutScope.launch {try{work()}finally{result.finish()}}
    }
}

