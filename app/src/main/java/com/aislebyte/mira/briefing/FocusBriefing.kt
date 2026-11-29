package com.aislebyte.mira.briefing

import android.content.Context
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal enum class BriefingPriority { NOW, UNSORTED, LATER }

internal data class BriefingEntry(
    val key: String, val packageName: String, val postedAt: Long,
    val title: String, val text: String, val priority: BriefingPriority = BriefingPriority.UNSORTED,
)

internal data class FocusBriefingState(
    val enabled: Boolean = false, val accessGranted: Boolean = false,
    val selectedPackages: Set<String> = emptySet(), val entries: List<BriefingEntry> = emptyList(),
    val classifying: Boolean = false,
)

internal class FocusBriefing(
    initial: FocusBriefingState,
    private val access: () -> Boolean,
    private val persist: (Boolean, Set<String>) -> Unit,
    private val elapsed: () -> Long,
    private val scheduleExpiry: (Long?, () -> Unit) -> Unit,
    private val infer: suspend (List<Pair<String, String>>) -> List<BriefingPriority>?,
) {
    companion object {
        const val MAX_ENTRIES = 12
        const val MAX_TITLE = 120
        const val MAX_TEXT = 240
        const val RETENTION_MS = 30 * 60_000L
        @Volatile private var instance: FocusBriefing? = null
        fun get(context: Context): FocusBriefing = instance ?: synchronized(this) {
            instance ?: androidFocusBriefing(context.applicationContext).also { instance = it }
        }
    }

    private data class Stored(val entry: BriefingEntry, val expires: Long)
    private val items = linkedMapOf<String, Stored>()
    private var enabled = initial.enabled
    private var granted = initial.accessGranted
    private var selected = initial.selectedPackages.toSet()
    private var deadline: Long? = null
    private var worker: Job? = null
    private var workingKeys: Set<String> = emptySet()
    private val mutable = MutableStateFlow(initial)
    val state = mutable.asStateFlow()

    @Synchronized fun setEnabled(value: Boolean) {
        if (enabled == value) return
        enabled = value
        if (!value) clearEntries()
        persist(enabled, selected)
        publish()
    }

    @Synchronized fun setSelectedPackages(value: Set<String>) {
        if (selected == value) return
        selected = value.toSet()
        dropKeys(items.values.filter { it.entry.packageName !in selected }.map { it.entry.key })
        persist(enabled, selected)
        publish()
    }

    @Synchronized fun refreshAccess() {
        granted = access()
        if (!granted) clearEntries()
        expire()
        publish()
    }

    @Synchronized internal fun disconnected() {
        clearEntries()
        granted = access()
        publish()
    }

    @Synchronized internal fun onPosted(key: String, packageName: String, postedAt: Long, read: () -> Pair<String, String>) {
        if (!enabled || packageName !in selected || key.isEmpty() || key.length > 1024) return
        refreshAccess()
        if (!granted) return
        val (rawTitle, rawText) = read()
        val title = rawTitle.take(MAX_TITLE).trim()
        val text = rawText.take(MAX_TEXT).trim()
        val previous = items[key]?.entry
        if (previous != null && previous.packageName == packageName && previous.postedAt == postedAt &&
            previous.title == title && previous.text == text) return
        dropKeys(listOf(key))
        if (title.isNotEmpty() || text.isNotEmpty()) {
            if (items.size >= MAX_ENTRIES) dropKeys(listOf(items.keys.first()))
            items[key] = Stored(BriefingEntry(key, packageName, postedAt, title, text), elapsed() + RETENTION_MS)
        }
        publish()
    }

    @Synchronized internal fun onRemoved(key: String) {
        if (key !in items) return
        dropKeys(listOf(key))
        publish()
    }

    /** Collect sequentially so new arrivals do not restart inference already in progress. */
    suspend fun classifyWhileVisible() {
        state.map { snapshot -> snapshot.entries.filter { it.priority == BriefingPriority.UNSORTED } }
            .distinctUntilChanged()
            .collect { pending ->
                if (pending.isNotEmpty()) {
                    delay(600)
                    classify()
                }
            }
    }

    /** Classify one snapshot, keeping every model request within the local input budget. */
    suspend fun classify(): Unit = coroutineScope {
        val pending = synchronized(this@FocusBriefing) {
            refreshAccess()
            if (!enabled || !granted || worker != null) return@coroutineScope
            items.values.map { it.entry }.filter { it.priority == BriefingPriority.UNSORTED }
                .ifEmpty { return@coroutineScope }
        }
        val task = launch(start = CoroutineStart.LAZY) {
            for (batch in BriefingModelProtocol.batches(pending)) {
                synchronized(this@FocusBriefing) {
                    refreshAccess()
                    ensureActive()
                }
                val labels = MutableList(batch.size) { BriefingPriority.UNSORTED }
                repeat(2) {
                    ensureActive()
                    val unresolved = labels.indices.filter { labels[it] == BriefingPriority.UNSORTED }
                    if (unresolved.isNotEmpty()) {
                        val result = withTimeoutOrNull(15_000L) {
                            infer(unresolved.map { batch[it].title to batch[it].text })
                        }
                        if (result?.size == unresolved.size) {
                            unresolved.zip(result).forEach { (index, priority) -> labels[index] = priority }
                        }
                    }
                }
                synchronized(this@FocusBriefing) {
                    refreshAccess()
                    ensureActive()
                    workingKeys = workingKeys - batch.map { it.key }.toSet()
                    batch.zip(labels).forEach { (entry, label) ->
                        val current = items[entry.key]
                        if (current?.entry === entry && label != BriefingPriority.UNSORTED) items[entry.key] = current.copy(entry = entry.copy(priority = label))
                    }
                    publish()
                }
            }
        }
        synchronized(this@FocusBriefing) {
            if (worker != null || pending.any { items[it.key]?.entry !== it }) {
                task.cancel()
                return@coroutineScope
            }
            worker = task
            workingKeys = pending.mapTo(mutableSetOf()) { it.key }
            publish()
        }
        try {
            task.start()
            task.join()
        } finally {
            synchronized(this@FocusBriefing) {
                if (worker === task) {
                    worker = null
                    workingKeys = emptySet()
                    publish()
                }
            }
        }
    }

    private fun clearEntries() {
        worker?.cancel()
        items.clear()
    }

    private fun dropKeys(keys: List<String>) {
        if (keys.any { it in workingKeys }) worker?.cancel()
        keys.forEach(items::remove)
    }

    private fun expire() {
        val now = elapsed()
        dropKeys(items.values.filter { it.expires <= now }.map { it.entry.key })
    }

    private fun publish() {
        val next = items.values.firstOrNull()?.expires
        if (deadline != next) {
            deadline = next
            scheduleExpiry(next?.let { (it - elapsed()).coerceAtLeast(0) }) {
                synchronized(this) {
                    deadline = null
                    refreshAccess()
                }
            }
        }
        mutable.value = FocusBriefingState(enabled, granted, selected,
            items.values.map { it.entry }.sortedWith(compareBy<BriefingEntry> { it.priority.ordinal }.thenByDescending { it.postedAt }),
            worker != null)
    }
}
