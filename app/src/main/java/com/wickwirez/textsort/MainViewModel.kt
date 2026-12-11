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

class MainViewModel(private val app: Application) : AndroidViewModel(app) {
    private val db = Db.get(app)

    var granted by mutableStateOf(SmsSync.canReadSms(app))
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

    private var refreshJob: Job? = null

    /** Call on start/resume and after the permission dialog. Also catches up on any missed texts. */
    fun permissionChanged() {
        granted = SmsSync.canReadSms(app)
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

    fun archive(ids: List<Long>, archived: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            db.archiveMessages(ids, archived)
            loadNow()
        }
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

    fun delete(ids: List<Long>) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteMessages(ids)
            loadNow()
        }
    }

    /** Removes deleted texts from the phone's Messages. TextSort must already be the default texting app. */
    fun purge() {
        viewModelScope.launch(Dispatchers.IO) {
            val n = SmsSync.purgeDeleted(app)
            loadNow()
            withContext(Dispatchers.Main) { purgeResult = n }
        }
    }

    fun clearPurgeResult() {
        purgeResult = null
    }

    fun restoreDeleted() {
        viewModelScope.launch(Dispatchers.IO) {
            db.restoreDeleted()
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
        // Search looks through everything, archived included.
        val mode = if (q.isNotBlank()) 2 else if (showArchived) 1 else 0
        val list = db.messages(cat, q, mode)
        withContext(Dispatchers.Main) {
            counts = newCounts
            deletedCount = newDeleted
            archivedCount = newArchived
            items = list
        }
    }
}
