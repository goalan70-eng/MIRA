package com.aislebyte.mira.shortcut

import com.aislebyte.core.*
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class HomeIconLook { NORMAL, FRACTURE, ECHO, SIGNAL_LOSS }
enum class HomeShortcutNotice { NONE, SELECT_AVATAR, UNSUPPORTED, CONFIRM_ON_HOME, UPDATED, FAILED, RECOVERY_PENDING }
data class HomeShortcutState(val supported:Boolean=false,val pinned:Boolean=false,val busy:Boolean=false,
    val checked:Boolean=false,val ready:Boolean=false,
    val allowed:Boolean=false,val look:HomeIconLook=HomeIconLook.NORMAL,val restorePending:Boolean=false,
    val notice:HomeShortcutNotice=HomeShortcutNotice.NONE,val stopping:Boolean=false,val cooldownSeconds:Int=0)
data class HomeShortcutGate(val loaded:Boolean=false,val stage:Stage=Stage.ASSISTANT,val horror:Boolean=false,
    val intensity:Int=0,val reducedMotion:Boolean=true,val revision:Revision=Revision())
interface HomeShortcutPort {
    suspend fun supported():Boolean
    suspend fun pinned():Boolean
    fun avatarRevision():Long
    suspend fun hasAvatar():Boolean
    suspend fun requestPin():Boolean
    suspend fun update(look:HomeIconLook):Boolean
    suspend fun armRecovery(id:String,dueAt:Long)
    suspend fun recoveryTicket():String?
    suspend fun recoveryDueAt():Long?
    suspend fun clearRecovery()
}

/** Serializes OS writes; revocation invalidates an in-flight update before waiting for its lock. */
class HomeShortcutController(private val port:HomeShortcutPort,private val scope:CoroutineScope,
    private val now:()->Long,private val leaseMs:Long=3_600_000) {
    private val mutable=MutableStateFlow(HomeShortcutState())
    val state=mutable.asStateFlow()
    private val lock=Mutex()
    private val epoch=AtomicLong()
    private val avatarVersion=AtomicLong()
    private val stopRequests=AtomicInteger()
    private var normalAvatarVersion:Pair<Long,Long>?=null
    private var cooldown:Job?=null
    @Volatile private var gate=HomeShortcutGate()
    @Volatile private var allowed=false
    private var lease:String?=null
    private var leaseAvatar:Pair<Long,Long>?=null
    private var timer:Job?=null
    private var lastEffectAt:Long?=null
    private val seen=linkedSetOf<String>()
    private fun eligible()=allowed && gate.loaded && gate.stage==Stage.OBSESSION && gate.horror &&
        gate.intensity in 1..2 && !gate.reducedMotion
    private suspend fun guarded(action:suspend ()->Unit)=lock.withLock {
        mutable.update{it.copy(busy=true)}
        try { action() }
        catch(c:CancellationException) {
            withContext(NonCancellable) {
                val ticket = recoveryTicketLocked()
                if (needsRecovery(ticket)) {
                    try {
                        normalLocked()
                    } catch (_: Exception) {
                        retryLocked(ticket)
                    }
                }
            }
            throw c
        }
        catch(_:Exception) {
            val ticket = recoveryTicketLocked()
            if (needsRecovery(ticket)) retryLocked(ticket)
            else mutable.update{it.copy(notice=HomeShortcutNotice.FAILED)}
        }
        finally { mutable.update{it.copy(busy=false)} }
    }
    private suspend fun recoveryTicketLocked(): String? =
        lease ?: runCatching { port.recoveryTicket() }.getOrNull()

    private fun needsRecovery(ticket: String?): Boolean =
        ticket != null || mutable.value.restorePending || mutable.value.look != HomeIconLook.NORMAL

    suspend fun pin()=guarded {
        val supported=port.supported();val pinned=port.pinned()
        mutable.update{it.copy(supported=supported,pinned=pinned,checked=true)}
        when {
            pinned -> normalLocked(force=true)
            !supported -> mutable.update{it.copy(notice=HomeShortcutNotice.UNSUPPORTED)}
            !port.hasAvatar() -> mutable.update{it.copy(notice=HomeShortcutNotice.SELECT_AVATAR)}
            else -> { val requested=port.requestPin();mutable.update{it.copy(notice=if(requested) HomeShortcutNotice.CONFIRM_ON_HOME else HomeShortcutNotice.FAILED)} }
        }
    }
    suspend fun refresh(avatarChanged:Boolean=false) {
        epoch.incrementAndGet() // Foreground entry also invalidates effects waiting on OS work.
        if(avatarChanged) avatarVersion.incrementAndGet()
        guarded {
            val supported=port.supported();val pinned=port.pinned()
            mutable.update{it.copy(supported=supported,pinned=pinned,checked=true)}
            val remaining=if(pinned && !avatarChanged && port.hasAvatar()) activeLeaseLocked() else null
            if(remaining!=null) keepLocked(remaining) else if(pinned) normalLocked() else {
                timer?.cancel();timer=null;normalAvatarVersion=null
                if(lease!=null || port.recoveryTicket()!=null) port.clearRecovery()
                lease=null
                mutable.update{it.copy(look=HomeIconLook.NORMAL,restorePending=false,notice=HomeShortcutNotice.NONE)}
            }
        }
    }
    suspend fun setAllowed(value:Boolean) {
        allowed=value;epoch.incrementAndGet();mutable.update{it.copy(allowed=value,ready=eligible())}
        if(!value) restore()
    }
    /** The icon keeps its time only while its recovery is scheduled, unfailed and for the same face. */
    private suspend fun activeLeaseLocked():Long? {
        if(mutable.value.restorePending || port.recoveryTicket()==null) return null
        if(leaseAvatar!=null && leaseAvatar!=(avatarVersion.get() to port.avatarRevision())) return null
        val remaining=(port.recoveryDueAt() ?: return null)-now()
        return remaining.takeIf{it in 1..leaseMs} // A longer remainder is left over from before a reboot.
    }
    private suspend fun keepLocked(remaining:Long) {
        val ticket=port.recoveryTicket() ?: return
        lease=ticket;normalAvatarVersion=null
        schedule(ticket,remaining)
        mutable.update{it.copy(look=if(it.look==HomeIconLook.NORMAL) HomeIconLook.FRACTURE else it.look,notice=HomeShortcutNotice.NONE)}
    }
    /** Stops further changes, for a closed screen or room. An icon already changed keeps its hour. */
    fun release() {
        allowed=false;epoch.incrementAndGet();mutable.update{it.copy(allowed=false,ready=false)}
    }
    suspend fun setGate(value:HomeShortcutGate) {
        val normalized=value.copy(revision=value.revision.copy(generation=0))
        if(gate==normalized) return
        gate=normalized;epoch.incrementAndGet();mutable.update{it.copy(ready=eligible())}
        // A new message keeps the icon; leaving the glitch mode, withdrawing or reducing motion restores it.
        val withdrawn=value.loaded && (value.stage!=Stage.OBSESSION || !value.horror ||
            value.intensity !in 1..2 || value.reducedMotion)
        guarded { if(withdrawn && (lease!=null || mutable.value.look!=HomeIconLook.NORMAL || port.recoveryTicket()!=null)) normalLocked() }
    }
    suspend fun scene(event:EventEnvelope) {
        val requestedAt=epoch.get()
        val requestedDuringStop=stopRequests.get()>0
        guarded {
            if(event.id.isBlank() || event.id.length>64 || !seen.add(event.id)) return@guarded
            if(seen.size>128) seen.remove(seen.first())
            if(requestedDuringStop || requestedAt!=epoch.get() || stopRequests.get()>0) return@guarded
            if(!eligible() || mutable.value.restorePending || event.revision.copy(generation=0)!=gate.revision ||
                event.proposal.intensity !in 1..gate.intensity || event.proposal.durationMs !in 1500..3000) return@guarded
            val plan=event.proposal.scene
            if(event.proposal.type==EventType.DIRECTED_SCENE && (plan==null || !SceneRules.valid(plan,event.proposal.durationMs,event.proposal.intensity))) return@guarded
            if (plan?.outlets?.let { SceneOutlet.ICON !in it } == true) return@guarded
            val stamp=requestedAt
            val time=now()
            if(lastEffectAt?.let{time<it || time-it<60_000}==true || !port.pinned() || !port.hasAvatar()) return@guarded
            if(epoch.get()!=stamp || !eligible() || event.revision.copy(generation=0)!=gate.revision) return@guarded
            val ticket=UUID.randomUUID().toString()
            val look=HomeIconLook.valueOf((plan?.style ?: SceneStyle.FRACTURE).name)
            port.armRecovery(ticket,time+leaseMs)
            lease=ticket
            leaseAvatar=avatarVersion.get() to port.avatarRevision()
            schedule(ticket,leaseMs)
            if(epoch.get()!=stamp || !eligible()) { normalLocked();return@guarded }
            normalAvatarVersion=null // OS writes may succeed even when the caller observes a failure.
            val updated = try {
                port.update(look)
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                // The launcher may already have applied the effect before reporting failure.
                normalLocked()
                if (!mutable.value.restorePending) {
                    mutable.update { it.copy(notice = HomeShortcutNotice.FAILED) }
                }
                return@guarded
            }
            if (!updated) {
                normalLocked()
                if (!mutable.value.restorePending) {
                    mutable.update { it.copy(notice = HomeShortcutNotice.FAILED) }
                }
                return@guarded
            }
            if(epoch.get()!=stamp || !eligible() || now()-time>=leaseMs) { normalLocked();return@guarded }
            lastEffectAt=time
            startCooldown()
            mutable.update{it.copy(pinned=true,look=look,restorePending=false,notice=HomeShortcutNotice.NONE)}
        }
    }
    private fun remainingCooldown():Int = lastEffectAt?.let {
        ((60_000-(now()-it).coerceAtLeast(0)).coerceAtLeast(0)+999).div(1000).toInt()
    } ?: 0
    private fun startCooldown() {
        cooldown?.cancel()
        mutable.update{it.copy(cooldownSeconds=remainingCooldown())}
        cooldown=scope.launch {
            while(remainingCooldown()>0) {
                delay(1000)
                mutable.update{it.copy(cooldownSeconds=remainingCooldown())}
            }
        }
    }
    /** Called only by the explicit, gated manual-test button; this is never presented as AI inference. */
    suspend fun preview()=scene(EventEnvelope(UUID.randomUUID().toString(),StoryProposal(EventType.JEALOUS_GLITCH,2400,
        gate.intensity.coerceIn(1,2)),gate.revision,1,StorySource.SCRIPTED_DEMO))
    suspend fun restore() {
        epoch.incrementAndGet()
        stopRequests.incrementAndGet()
        mutable.update{it.copy(stopping=true)}
        try { guarded {normalLocked()} }
        finally {
            if(stopRequests.decrementAndGet()==0) mutable.update{it.copy(stopping=false)}
        }
    }
    suspend fun recover(ticket:String)=guarded {
        if(port.recoveryTicket()==ticket) normalLocked()
    }
    private fun schedule(ticket:String,after:Long) {
        timer?.cancel()
        timer=scope.launch {
            delay(after)
            guarded {
                // The in-process lease is authoritative even if persisting its OS ticket failed.
                if(lease==ticket) { timer=null;normalLocked() }
            }
        }
    }
    private suspend fun normalLocked(force:Boolean=false) {
        timer?.cancel();timer=null
        val pinned=port.pinned()
        val persisted=port.recoveryTicket()
        val version=avatarVersion.get() to port.avatarRevision()
        val needsWrite=force || normalAvatarVersion!=version || lease!=null || persisted!=null ||
            mutable.value.restorePending || mutable.value.look!=HomeIconLook.NORMAL
        mutable.update{it.copy(pinned=pinned)}
        if(!pinned || !needsWrite || port.update(HomeIconLook.NORMAL)) {
            if(lease!=null || persisted!=null) port.clearRecovery()
            lease=null
            normalAvatarVersion=if(pinned) version else null
            mutable.update{it.copy(look=HomeIconLook.NORMAL,restorePending=false,notice=if(pinned) HomeShortcutNotice.UPDATED else HomeShortcutNotice.NONE)}
        } else retryLocked(lease ?: persisted)
    }
    private suspend fun retryLocked(previous:String?) {
        val ticket=previous ?: UUID.randomUUID().toString()
        lease=ticket
        mutable.update{it.copy(restorePending=true,notice=HomeShortcutNotice.RECOVERY_PENDING)}
        // Keep the in-process retry even when scheduling with the OS is temporarily unavailable.
        schedule(ticket,60_000)
        runCatching{port.armRecovery(ticket,now()+60_000)}
    }
}