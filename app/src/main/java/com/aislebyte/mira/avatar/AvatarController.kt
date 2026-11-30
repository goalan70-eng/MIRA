package com.aislebyte.mira.avatar

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

enum class AvatarStyle { ILLUSTRATION, ANIME, WATERCOLOR, THREE_D, REALISTIC, CUSTOM }
data class AvatarImage(val png: ByteArray, val cloudGenerated: Boolean = false) {
    init { require(png.isNotEmpty() && png.size <= MAX_BYTES) }
    companion object { const val MAX_BYTES = 4 * 1024 * 1024 }
}
interface AvatarGenerator { suspend fun generate(request: AvatarRequest): AvatarImage }
interface AvatarAssetStore {
    suspend fun load(): AvatarImage?
    suspend fun save(image: AvatarImage)
    suspend fun clear()
}
enum class AvatarNotice {
    NONE, CONSENT_REQUIRED, SETUP_REQUIRED, OFFLINE, AUTH_FAILED, QUOTA_EXCEEDED, BLOCKED,
    GENERATION_FAILED, DIRECTION_FAILED, DIRECTED_IMAGE_FAILED, STORAGE_FAILED, CANCELLED, TIMED_OUT,
}
internal class AvatarGenerationException(val notice: AvatarNotice, cause: Throwable? = null) :
    RuntimeException(notice.name, cause)
internal fun AvatarNotice.stopsBatch(): Boolean =
    this == AvatarNotice.OFFLINE || this == AvatarNotice.AUTH_FAILED ||
        this == AvatarNotice.QUOTA_EXCEEDED || this == AvatarNotice.SETUP_REQUIRED
data class AvatarCreationState(
    val loaded:Boolean=false, val consent:Boolean=false, val active:AvatarImage?=null,
    val preview:AvatarImage?=null, val busy:Boolean=false, val notice:AvatarNotice=AvatarNotice.NONE,
    val onboardingCompleted:Boolean=false, val candidates:List<AvatarCandidate> = emptyList(),
    val localPreview: LocalAvatarPreview? = null,
    val expressions: Map<AvatarExpression, AvatarImage> = emptyMap(),
    val makingExpressions: Boolean = false,
    val selectedCandidate:Int?=null, val preferences:AvatarPreferences=AvatarPreferences(), val questionStep:Int=0, val applicationRevision:Long=0,
    val expressionNotice: AvatarNotice = AvatarNotice.NONE,
    /** A requested horror portrait is in progress. Separate from [busy] so navigation leaves it alone. */
    val directing: Boolean = false,
    /** Eerie candidates made for [active]. One of them can fill the horror expression slot. */
    val horrorCandidates: List<AvatarImage> = emptyList(),
    /** Finished attempts while an automatic batch is [directing]; null for a single portrait. */
    val batchFinished: Int? = null,
) {
    val needsOnboarding get()=loaded && !onboardingCompleted
    val expressionTargets: List<AvatarExpression>
        get() = AvatarExpression.entries.filterNot(expressions::containsKey).ifEmpty { AvatarExpression.entries }
}

class AvatarController(private val generator:AvatarGenerator, private val store:AvatarAssetStore, private val available:()->Boolean,
                       private val timeoutMs:Long=60_000, private val onboarding:AvatarOnboardingStore=InMemoryAvatarOnboardingStore(),
                       private val expressionGenerator: AvatarExpressionGenerator? = null,
                       private val expressionStore: AvatarExpressionStore? = null,
                       private val portraitDirector: HorrorPortraitDirector? = null,
                       private val candidateStore: HorrorCandidateStore? = null) {
    private val mutable=MutableStateFlow(AvatarCreationState())
    private val mutex=Mutex()
    private var revision=0L
    private var localImportRevision: Long? = null
    private var portraitTicket = 0L
    private var attemptedCandidates: AvatarImage? = null
    val state=mutable.asStateFlow()
    val cloudAvailable get()=available()
    val directedPortraitAvailable get() = portraitDirector != null && expressionStore != null && available()
    val horrorCandidatesAvailable get() = directedPortraitAvailable && candidateStore != null
    val expressionAvailable get() = expressionGenerator != null && expressionStore != null
    suspend fun initialize()=mutex.withLock {
        if (mutable.value.loaded) return@withLock
        try {
            val image=store.load()
            val expressions = if (image == null) emptyMap() else expressionStore?.loadExpressions(image).orEmpty()
            val candidates = image?.let { candidateStore?.loadCandidates(it) }.orEmpty()
            mutable.value=mutable.value.copy(loaded=true,active=image,expressions=expressions,
                horrorCandidates=candidates,onboardingCompleted=image!=null || onboarding.read(),notice=AvatarNotice.NONE)
        } catch(c:CancellationException) { throw c }
        catch(_:Exception) { mutable.value=mutable.value.copy(notice=AvatarNotice.STORAGE_FAILED) }
    }
    suspend fun setConsent(allowed: Boolean) = mutex.withLock {
        val current = mutable.value
        if (current.consent == allowed) return@withLock
        portraitTicket++
        val localWork = current.makingExpressions || (current.busy && localImportRevision == revision)
        if (localWork || current.localPreview != null) {
            mutable.value = current.copy(consent = allowed, directing = false)
        } else {
            revision++
            mutable.value = current.copy(consent = allowed, directing = false, busy = false, preview = null,
                candidates = emptyList(), selectedCandidate = null,
                notice = if (current.loaded) AvatarNotice.NONE else AvatarNotice.STORAGE_FAILED)
        }
    }
    suspend fun updatePreferences(preferences:AvatarPreferences)=mutex.withLock {
        if(preferences==mutable.value.preferences) return@withLock
        revision++
        mutable.value=mutable.value.copy(preferences=preferences,busy=false,makingExpressions=false,preview=null,localPreview=null,candidates=emptyList(),selectedCandidate=null,notice=if(mutable.value.loaded) AvatarNotice.NONE else AvatarNotice.STORAGE_FAILED)
    }
    suspend fun setQuestionStep(step:Int)=mutex.withLock {
        require(step in 0..AVATAR_SUMMARY_STEP)
        revision++
        mutable.value=mutable.value.copy(questionStep=step,busy=false,makingExpressions=false,preview=null,localPreview=null,candidates=emptyList(),selectedCandidate=null,notice=if(mutable.value.loaded) AvatarNotice.NONE else AvatarNotice.STORAGE_FAILED)
    }
    private suspend fun begin(candidates:List<AvatarCandidate>,preferences:AvatarPreferences?=null):Long?=mutex.withLock {
        val current=mutable.value
        if(current.busy) return@withLock null
        val blocked=when { !current.loaded->AvatarNotice.STORAGE_FAILED;!current.consent->AvatarNotice.CONSENT_REQUIRED;!available()->AvatarNotice.SETUP_REQUIRED;else->null }
        if(blocked!=null) { mutable.value=current.copy(notice=blocked);return@withLock null }
        mutable.value=current.copy(busy=true,preview=null,localPreview=null,candidates=candidates,selectedCandidate=null,notice=AvatarNotice.NONE,
            preferences=preferences ?: current.preferences,questionStep=if(candidates.isEmpty()) current.questionStep else AVATAR_SUMMARY_STEP)
        ++revision
    }
    suspend fun importPhoto(load: suspend () -> LocalAvatarPreview) {
        val id = mutex.withLock {
            val current = mutable.value
            if (!current.loaded || current.busy) return
            mutable.value = current.copy(busy = true, notice = AvatarNotice.NONE, preview = null,
                localPreview = null, candidates = emptyList(), selectedCandidate = null)
            (++revision).also { localImportRevision = it }
        }
        try {
            val photo = load()
            mutex.withLock {
                if (id == revision) {
                    val local = if (photo.image.cloudGenerated) photo.copy(image = photo.image.copy(cloudGenerated = false)) else photo
                    mutable.value = mutable.value.copy(busy = false, localPreview = local, preview = local.image,
                        candidates = emptyList(), selectedCandidate = null)
                }
            }
        } catch (c: CancellationException) {
            withContext(NonCancellable) { finishFailure(id, AvatarNotice.CANCELLED) }
            throw c
        } catch (_: Exception) {
            mutex.withLock {
                if (id == revision) mutable.value = mutable.value.copy(busy = false, notice = AvatarNotice.STORAGE_FAILED)
            }
        }
    }

    suspend fun generateExpressions(reference: AvatarImage, targets: List<AvatarExpression> = state.value.expressionTargets) {
        val generator = expressionGenerator ?: return
        val savedExpressions = expressionStore ?: return
        val requested = targets.toList()
        val id = mutex.withLock {
            val current = mutable.value
            if (!current.loaded || current.busy || current.active !== reference ||
                !expressionAvailable || requested != current.expressionTargets) return
            mutable.value = current.copy(busy = true, makingExpressions = true,
                notice = AvatarNotice.NONE, expressionNotice = AvatarNotice.NONE)
            ++revision
        }
        try {
            var hadFailure = false
            for (expression in requested) {
                val canGenerate = mutex.withLock {
                    currentCoroutineContext().ensureActive()
                    id == revision && mutable.value.active === reference && expressionAvailable
                }
                if (!canGenerate) return
                val image = try {
                    withTimeoutOrNull(timeoutMs) { generator.generate(reference, expression) }
                } catch (c: CancellationException) {
                    throw c
                } catch (_: Exception) {
                    null
                }
                if (image == null) {
                    hadFailure = true
                    continue
                }
                mutex.withLock {
                    currentCoroutineContext().ensureActive()
                    val current = mutable.value
                    if (id != revision || current.active !== reference || !expressionAvailable) return
                    val combined = current.expressions + (expression to image)
                    // Once a save starts, publish it with the atomic file write even if the job is cancelled.
                    withContext(NonCancellable) {
                        savedExpressions.saveExpressions(reference, combined)
                        mutable.value = current.copy(expressions = combined)
                    }
                }
            }
            if (hadFailure) mutex.withLock {
                if (id == revision) mutable.value = mutable.value.copy(expressionNotice = AvatarNotice.GENERATION_FAILED)
            }
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            mutex.withLock {
                if (id == revision) mutable.value = mutable.value.copy(expressionNotice = AvatarNotice.STORAGE_FAILED)
            }
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    if (id == revision) mutable.value = mutable.value.copy(busy = false, makingExpressions = false)
                }
            }
        }
    }

    /**
     * One explicit request prepares the existing horror-expression slot before chat playback. Leaving a
     * screen does not stop it; cancelling the caller, changing consent or changing the face does.
     */
    suspend fun prepareDirectedPortrait(reference: AvatarImage) {
        val director = portraitDirector ?: return
        val saved = expressionStore ?: return
        val id = mutex.withLock {
            val current = mutable.value
            if (!current.loaded || current.busy || current.directing || current.preview != null || current.active !== reference ||
                !reference.cloudGenerated || !current.consent || !directedPortraitAvailable) return
            mutable.value = current.copy(directing = true, batchFinished = null, notice = AvatarNotice.NONE,
                expressionNotice = AvatarNotice.NONE)
            ++portraitTicket
        }
        fun authorized() = id == portraitTicket && mutable.value.let {
            it.active === reference && it.consent && it.directing && directedPortraitAvailable
        }
        var notice = AvatarNotice.DIRECTION_FAILED
        try {
            val idea = withTimeout(timeoutMs) { PortraitIdea.parse(director.invent()) } ?: return
            mutex.withLock { currentCoroutineContext().ensureActive(); if (!authorized()) return }
            notice = AvatarNotice.DIRECTED_IMAGE_FAILED
            val image = withTimeout(timeoutMs) { director.render(reference, idea) }
            mutex.withLock {
                currentCoroutineContext().ensureActive()
                if (!authorized()) return
                val updated = mutable.value.expressions + (AvatarExpression.HORROR_NEUTRAL to image)
                notice = AvatarNotice.STORAGE_FAILED
                withContext(NonCancellable) {
                    saved.saveExpressions(reference, updated)
                    mutable.value = mutable.value.copy(expressions = updated)
                    // The shared expression slot loses its origin, so the home icon reads this copy.
                    // The portrait is already applied if only this extra copy cannot be written.
                    runCatching { candidateStore?.saveDirected(reference, image) }
                }
                notice = AvatarNotice.NONE
            }
        } catch (_: TimeoutCancellationException) {
            notice = AvatarNotice.TIMED_OUT
        } catch (e: CancellationException) {
            notice = AvatarNotice.CANCELLED
            throw e
        } catch (e: AvatarGenerationException) {
            notice = e.notice
        } catch (_: Exception) {
            // Keep the existing expression pack if either model or the atomic save fails.
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    if (portraitTicket == id) mutable.value = mutable.value.copy(directing = false,
                        notice = if (notice == AvatarNotice.NONE) mutable.value.notice else notice)
                }
            }
        }
    }

    /**
     * Whether an opted-in automatic batch may start for [reference]: a consented cloud portrait that has
     * no candidates yet and was not already tried. Imported and bundled pictures are never sent.
     */
    fun canPrepareHorrorCandidates(reference: AvatarImage): Boolean = state.value.let {
        it.loaded && !it.busy && !it.directing && it.preview == null && it.active === reference &&
            reference.cloudGenerated && it.consent && it.horrorCandidates.isEmpty() &&
            attemptedCandidates !== reference && horrorCandidatesAvailable
    }

    /** Turning the automatic option on again is an explicit request to retry an empty batch. */
    fun allowCandidateRetry() { attemptedCandidates = null }

    /**
     * Makes at most [HORROR_CANDIDATES] eerie portraits, two at a time, with no automatic retry. Each
     * finished image is stored at once, so cancelling keeps it. The first one fills the horror slot.
     */
    suspend fun prepareHorrorCandidates(reference: AvatarImage) {
        val director = portraitDirector ?: return
        val saved = expressionStore ?: return
        val library = candidateStore ?: return
        val id = mutex.withLock {
            if (!canPrepareHorrorCandidates(reference)) return
            attemptedCandidates = reference
            mutable.value = mutable.value.copy(directing = true, batchFinished = 0, notice = AvatarNotice.NONE,
                expressionNotice = AvatarNotice.NONE)
            ++portraitTicket
        }
        fun authorized() = id == portraitTicket && mutable.value.let {
            it.active === reference && it.consent && it.directing && directedPortraitAvailable
        }
        var failure: AvatarNotice? = null
        var interrupted = false
        suspend fun recordFailure(notice: AvatarNotice) = mutex.withLock {
            if (failure?.stopsBatch() != true || notice.stopsBatch()) failure = notice
        }
        suspend fun attempt(mechanism: Int) {
            if (!mutex.withLock { authorized() && failure?.stopsBatch() != true }) return
            var step = AvatarNotice.DIRECTION_FAILED
            try {
                val idea = withTimeout(timeoutMs) { PortraitIdea.parse(director.invent(mechanism)) }
                if (idea == null) { recordFailure(step); return }
                if (!mutex.withLock { authorized() }) return
                step = AvatarNotice.DIRECTED_IMAGE_FAILED
                val image = withTimeout(timeoutMs) { director.render(reference, idea) }
                mutex.withLock {
                    currentCoroutineContext().ensureActive()
                    if (!authorized()) return
                    val current = mutable.value
                    val candidates = current.horrorCandidates + image
                    step = AvatarNotice.STORAGE_FAILED
                    withContext(NonCancellable) {
                        library.saveCandidates(reference, candidates)
                        var expressions = current.expressions
                        if (candidates.size == 1) {
                            expressions = expressions + (AvatarExpression.HORROR_NEUTRAL to image)
                            saved.saveExpressions(reference, expressions)
                        }
                        mutable.value = current.copy(horrorCandidates = candidates, expressions = expressions)
                    }
                }
            } catch (_: TimeoutCancellationException) {
                recordFailure(AvatarNotice.TIMED_OUT)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AvatarGenerationException) {
                recordFailure(e.notice)
            } catch (_: Exception) {
                recordFailure(step)
            }
        }
        try {
            coroutineScope {
                val slots = Semaphore(2)
                val first = kotlin.random.Random.nextInt(PortraitIdea.mechanismCount)
                repeat(HORROR_CANDIDATES) { index ->
                    launch {
                        slots.withPermit {
                            attempt(first + index)
                            mutex.withLock {
                                if (id == portraitTicket) mutable.value = mutable.value.copy(
                                    batchFinished = mutable.value.batchFinished?.plus(1))
                            }
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            interrupted = true
            throw e
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    val current = mutable.value
                    if (portraitTicket == id) mutable.value = current.copy(directing = false, batchFinished = null,
                        notice = when {
                            interrupted -> AvatarNotice.CANCELLED
                            current.horrorCandidates.isEmpty() -> failure ?: current.notice
                            else -> current.notice
                        })
                }
            }
        }
    }

    /**
     * Moves the horror slot to the picture after the one it holds, so glitch scenes take turns through
     * every horror portrait stored for the active face.
     */
    suspend fun advanceHorror() = mutex.withLock {
        val saved = expressionStore ?: return@withLock
        val current = mutable.value
        val reference = current.active ?: return@withLock
        try {
            val pool = (current.horrorCandidates + listOfNotNull(candidateStore?.loadDirected(reference)))
                .distinctBy { it.png.contentHashCode() }
            if (pool.isEmpty()) return@withLock
            val shown = current.expressions[AvatarExpression.HORROR_NEUTRAL]
            val index = pool.indexOfFirst { shown != null && it.png.contentEquals(shown.png) }
            val next = pool[(index + 1) % pool.size]
            if (shown != null && next.png.contentEquals(shown.png)) return@withLock
            val expressions = current.expressions + (AvatarExpression.HORROR_NEUTRAL to next)
            saved.saveExpressions(reference, expressions)
            mutable.value = current.copy(expressions = expressions)
        } catch (c: CancellationException) { throw c }
        catch (_: Exception) { mutable.value = current.copy(expressionNotice = AvatarNotice.STORAGE_FAILED) }
    }

    /** Uses one stored candidate as the horror expression. */
    suspend fun selectHorrorCandidate(index: Int) = mutex.withLock {
        val saved = expressionStore ?: return@withLock
        val current = mutable.value
        val reference = current.active ?: return@withLock
        val image = current.horrorCandidates.getOrNull(index) ?: return@withLock
        val expressions = current.expressions + (AvatarExpression.HORROR_NEUTRAL to image)
        try {
            saved.saveExpressions(reference, expressions)
            mutable.value = current.copy(expressions = expressions)
        } catch (c: CancellationException) { throw c }
        catch (_: Exception) { mutable.value = current.copy(expressionNotice = AvatarNotice.STORAGE_FAILED) }
    }

    suspend fun generate(request:AvatarRequest) {
        val id=begin(emptyList()) ?: return
        try {
            val image=withTimeout(timeoutMs) { generator.generate(request) }
            mutex.withLock {
                if(id==revision) mutable.value=if(mutable.value.consent && available()) mutable.value.copy(preview=image,busy=false)
                    else mutable.value.copy(busy=false,notice=AvatarNotice.SETUP_REQUIRED)
            }
        } catch(_:TimeoutCancellationException) { finishFailure(id,AvatarNotice.TIMED_OUT) }
        catch(c:CancellationException) { withContext(NonCancellable) { finishFailure(id,AvatarNotice.CANCELLED) };throw c }
        catch(e:AvatarGenerationException) { finishFailure(id,e.notice) }
        catch(_:Exception) { finishFailure(id,AvatarNotice.GENERATION_FAILED) }
    }
    /** Exactly three bounded, sequential attempts. Partial successes remain selectable; no automatic retry. */
    suspend fun generateCandidates(preferences:AvatarPreferences) {
        val requests=preferences.requests()
        val id=begin(List(3) { AvatarCandidate(it) },preferences) ?: return
        try {
            for((index,request) in requests.withIndex()) {
                currentCoroutineContext().ensureActive()
                val proceed=mutex.withLock {
                    if(id!=revision) false else {
                        mutable.value=mutable.value.copy(candidates=mutable.value.candidates.map { if(it.index==index) it.copy(status=AvatarCandidateStatus.GENERATING) else it })
                        true
                    }
                }
                if(!proceed) return
                var failure=AvatarNotice.GENERATION_FAILED
                val image=try { withTimeout(timeoutMs) { generator.generate(request) } }
                    catch(_:TimeoutCancellationException) { failure=AvatarNotice.TIMED_OUT;null }
                    catch(c:CancellationException) { throw c }
                    catch(e:AvatarGenerationException) { failure=e.notice;null }
                    catch(_:Exception) { null }
                val stopBatch = image == null && failure.stopsBatch()
                val accepted=mutex.withLock {
                    when {
                        id!=revision -> false
                        !mutable.value.consent || !available() -> { mutable.value=mutable.value.copy(busy=false,candidates=emptyList(),notice=AvatarNotice.SETUP_REQUIRED);false }
                        stopBatch -> {
                            mutable.value=mutable.value.copy(
                                busy=false,
                                candidates=mutable.value.candidates.map {
                                    if(it.index>=index && it.status!=AvatarCandidateStatus.READY) it.copy(status=AvatarCandidateStatus.FAILED,image=null) else it
                                },
                                notice=failure,
                            )
                            false
                        }
                        else -> {
                            mutable.value=mutable.value.copy(candidates=mutable.value.candidates.map {
                                if(it.index==index) it.copy(status=if(image!=null) AvatarCandidateStatus.READY else AvatarCandidateStatus.FAILED,image=image) else it
                            },notice=if(image==null) failure else mutable.value.notice)
                            true
                        }
                    }
                }
                if(!accepted) return
            }
            mutex.withLock { if(id==revision) mutable.value=mutable.value.copy(busy=false) }
        } catch(c:CancellationException) {
            withContext(NonCancellable) { finishFailure(id,AvatarNotice.CANCELLED) };throw c
        }
    }
    suspend fun selectCandidate(index:Int)=mutex.withLock {
        if(mutable.value.busy) return@withLock
        val candidate=mutable.value.candidates.singleOrNull { it.index==index && it.status==AvatarCandidateStatus.READY } ?: return@withLock
        mutable.value=mutable.value.copy(selectedCandidate=index,preview=candidate.image)
    }
    private suspend fun finishFailure(id:Long,notice:AvatarNotice)=mutex.withLock {
        if(id==revision) mutable.value=mutable.value.copy(busy=false,makingExpressions=false,preview=null,localPreview=null,candidates=emptyList(),selectedCandidate=null,notice=notice)
    }
    suspend fun apply()=mutex.withLock {
        if(mutable.value.busy) return@withLock
        val preview=mutable.value.preview ?: return@withLock
        try {
            store.save(preview)
            portraitTicket++
            // A persisted selected image also proves setup completion if the flag write is unavailable.
            mutable.value=mutable.value.copy(directing=false,active=preview,preview=null,localPreview=null,expressions=emptyMap(),horrorCandidates=emptyList(),candidates=emptyList(),selectedCandidate=null,
                onboardingCompleted=true,preferences=AvatarPreferences(),questionStep=0,notice=AvatarNotice.NONE,expressionNotice=AvatarNotice.NONE,applicationRevision=mutable.value.applicationRevision+1)
            try { onboarding.write(true) } catch(c:CancellationException) { throw c } catch(_:Exception) { /* Selected image remains authoritative. */ }
        } catch(c:CancellationException) { throw c }
        catch(_:Exception) { mutable.value=mutable.value.copy(notice=AvatarNotice.STORAGE_FAILED) }
    }
    suspend fun skipOnboarding()=mutex.withLock {
        revision++;portraitTicket++
        mutable.value=mutable.value.copy(directing=false,busy=false,makingExpressions=false,preview=null,localPreview=null,candidates=emptyList(),selectedCandidate=null,consent=false)
        try {
            onboarding.write(true)
            mutable.value=mutable.value.copy(onboardingCompleted=true,preferences=AvatarPreferences(),questionStep=0,notice=AvatarNotice.NONE)
        } catch(c:CancellationException) { throw c }
        catch(_:Exception) { mutable.value=mutable.value.copy(notice=AvatarNotice.STORAGE_FAILED) }
    }
    suspend fun reset()=mutex.withLock {
        revision++;portraitTicket++
        mutable.value=mutable.value.copy(directing=false,busy=false,makingExpressions=false,preview=null,localPreview=null,candidates=emptyList(),selectedCandidate=null)
        try { onboarding.write(true);store.clear();mutable.value=mutable.value.copy(loaded=true,active=null,expressions=emptyMap(),horrorCandidates=emptyList(),onboardingCompleted=true,notice=AvatarNotice.NONE,expressionNotice=AvatarNotice.NONE) }
        catch(c:CancellationException) { throw c }
        catch(_:Exception) { mutable.value=mutable.value.copy(notice=AvatarNotice.STORAGE_FAILED) }
    }
    suspend fun cancel(preserveCompleted:Boolean=false)=mutex.withLock {
        revision++
        val current=mutable.value
        val hadWork=current.busy || current.preview!=null || current.candidates.isNotEmpty()
        if (preserveCompleted && (current.preview != null || current.candidates.any { it.image != null })) {
            mutable.value=current.copy(busy=false,makingExpressions=false,candidates=current.candidates.map {
                if(it.status==AvatarCandidateStatus.GENERATING || it.status==AvatarCandidateStatus.PENDING) it.copy(status=AvatarCandidateStatus.FAILED) else it
            },notice=if(current.busy) AvatarNotice.CANCELLED else current.notice)
        } else mutable.value=current.copy(busy=false,makingExpressions=false,preview=null,localPreview=null,candidates=emptyList(),selectedCandidate=null,
            notice=if(hadWork) AvatarNotice.CANCELLED else current.notice)
    }
}
