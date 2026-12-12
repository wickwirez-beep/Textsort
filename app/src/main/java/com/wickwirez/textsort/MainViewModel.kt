package com.wickwirez.textsort

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The conversation currently open. [isNew] means a blank "To:" compose screen. */
class ThreadTarget(val address: String, val name: String?, val isNew: Boolean)

class MainViewModel(private val app: Application) : AndroidViewModel(app) {
    private val db = Db.get(app)

    var granted by mutableStateOf(SmsSync.canReadSms(app))
        private set
    var isDefaultSms by mutableStateOf(SmsSync.isDefaultSmsApp(app))
        private set
    var counts by mutableStateOf<Map<Category, Int>>(emptyMap())
        private set
    var deletedCount by mutableStateOf(0)
        private set
    var archivedCount by mutableStateOf(0)
        private set
    var showArchived by mutableStateOf(false)
        private set
    var purgeResult by mutableStateOf<Int?>(null)
        private set
    var items by mutableStateOf<List<Msg>>(emptyList())
        private set
    var selected by mutableStateOf<Category?>(null)
        private set
    var query by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set

    var thread by mutableStateOf<ThreadTarget?>(null)
        private set
    var threadMsgs by mutableStateOf<List<ConvMsg>>(emptyList())
        private set
    var composeTo by mutableStateOf("")
        private set
    var composeBody by mutableStateOf("")
        private set

    private var refreshJob: Job? = null

    /** Call on start/resume and after permission or default-app changes. Also catches up on missed texts. */
    fun permissionChanged() {
        granted = SmsSync.canReadSms(app)
        isDefaultSms = SmsSync.isDefaultSmsApp(app)
        if (granted) sync() else refresh()
    }

    fun select(c: Category?) {
        showArchived = false
        selected = c
        refresh()
    }

    fun showArchive() {
        showArchived = true
        selected = null
        refresh()
    }

    fun search(q: String) {
        query = q
        refresh()
    }

    fun sync(resort: Boolean = false) {
        if (!SmsSync.canReadSms(app)) return
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { busy = true }
            try {
                SmsSync.syncNew(app)
                if (resort) SmsSync.resortAll(app)
                // As the default texting app, anything hidden earlier is removed from the phone for real.
                if (SmsSync.isDefaultSmsApp(app)) SmsSync.purgeDeleted(app)
            } finally {
                withContext(Dispatchers.Main) { busy = false }
            }
            loadNow()
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch(Dispatchers.IO) { loadNow() }
    }

    fun move(ids: List<Long>, cat: Category, applyToSender: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            db.moveMessages(ids, cat, applyToSender)
            loadNow()
        }
    }

    fun archive(ids: List<Long>, archived: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            db.archiveMessages(ids, archived)
            loadNow()
        }
    }

    /** Deletes texts. As the default texting app they are removed from the phone right away. */
    fun delete(ids: List<Long>) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteMessages(ids)
            if (SmsSync.isDefaultSmsApp(app)) SmsSync.purgeDeleted(app)
            loadNow()
        }
    }

    fun restoreDeleted() {
        viewModelScope.launch(Dispatchers.IO) {
            db.restoreDeleted()
            loadNow()
        }
    }

    /** Removes hidden texts from the phone. Needs TextSort to be the default texting app. */
    fun purge() {
        viewModelScope.launch(Dispatchers.IO) {
            val n = SmsSync.purgeDeleted(app)
            loadNow()
            if (n != 0) withContext(Dispatchers.Main) { purgeResult = n }
        }
    }

    fun clearPurgeResult() {
        purgeResult = null
    }

    // ---- conversations ----

    fun openThread(address: String, name: String?) {
        composeBody = ""
        thread = ThreadTarget(address, name ?: SmsSync.contactName(app, address), false)
        threadMsgs = emptyList()
        Notifier.cancel(app, address)
        viewModelScope.launch(Dispatchers.IO) {
            SmsSync.markThreadRead(app, address)
            loadNow()
        }
    }

    /** Opens the compose screen. A blank [address] shows the "To:" box. */
    fun openCompose(address: String, body: String?) {
        composeBody = body ?: ""
        composeTo = address
        threadMsgs = emptyList()
        if (address.isBlank()) {
            thread = ThreadTarget("", null, true)
        } else {
            thread = ThreadTarget(address, SmsSync.contactName(app, address), false)
            refresh()
        }
    }

    fun updateComposeTo(v: String) {
        composeTo = v
    }

    fun closeThread() {
        thread = null
        threadMsgs = emptyList()
        composeBody = ""
        refresh()
    }

    fun send(to: String, body: String, onDone: (Boolean) -> Unit) {
        val address = to.trim()
        val text = body.trim()
        viewModelScope.launch(Dispatchers.IO) {
            val ok = address.isNotEmpty() && text.isNotEmpty() && SmsSender.send(app, address, text)
            withContext(Dispatchers.Main) {
                if (ok) thread = ThreadTarget(address, thread?.name, false)
                onDone(ok)
            }
            loadNow()
        }
    }

    private suspend fun loadNow() {
        val q = query
        // Searching looks through every category, not just the one selected.
        val cat = if (q.isBlank()) selected else null
        val newCounts = db.counts()
        val newDeleted = db.deletedCount()
        val newArchived = db.archivedCount()
        val mode = if (q.isNotBlank()) 2 else if (showArchived) 1 else 0
        val list = db.messages(cat, q, mode)

        val t = thread
        val msgs = if (t != null && !t.isNew && t.address.isNotBlank()) {
            ThreadRepo.load(app, t.address)
        } else {
            null
        }

        withContext(Dispatchers.Main) {
            counts = newCounts
            deletedCount = newDeleted
            archivedCount = newArchived
            items = list
            if (msgs != null) threadMsgs = msgs
        }
    }
}
