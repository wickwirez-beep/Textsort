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
        selected = c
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

    fun recategorize(msg: Msg, cat: Category, applyToSender: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            db.setCategory(msg.id, cat, applyToSender)
            loadNow()
        }
    }

    private suspend fun loadNow() {
        val cat = selected
        val q = query
        val newCounts = db.counts()
        val list = db.messages(cat, q)
        withContext(Dispatchers.Main) {
            counts = newCounts
            items = list
        }
    }
}
