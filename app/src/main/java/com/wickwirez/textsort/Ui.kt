package com.wickwirez.textsort

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun TextSortTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme(),
        content = content
    )
}

@Composable
fun Root(
    vm: MainViewModel,
    onAsk: () -> Unit,
    onSettings: () -> Unit,
    onMakeDefault: () -> Unit,
    onPickContact: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.systemBarsPadding().imePadding()) {
            if (!vm.granted) {
                PermissionScreen(onAsk, onSettings)
            } else if (vm.thread != null) {
                ConversationScreen(vm, onMakeDefault, onPickContact)
            } else {
                MainScreen(vm, onMakeDefault)
            }
        }
    }
}

@Composable
fun PermissionScreen(onAsk: () -> Unit, onSettings: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("TextSort", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(16.dp))
        Text(
            "TextSort sorts your text messages into categories like verification codes, banking, " +
                "orders, and promotions. Everything stays on your phone.\n\n" +
                "Allow access to your messages (to sort, read and send texts) and contacts " +
                "(so people you know land in Personal).",
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onAsk) { Text("Allow access") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onSettings) { Text("Open app settings") }
    }
}

/** Shown until TextSort is the default texting app (needed to send and to delete for real). */
@Composable
fun DefaultBanner(hidden: Int, onMakeDefault: () -> Unit, onRestore: () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            "TextSort isn't your default texting app yet. Make it the default to send, receive and delete texts here.",
            style = MaterialTheme.typography.bodySmall
        )
        if (hidden > 0) {
            Spacer(Modifier.height(4.dp))
            Text(
                hidden.toString() + " deleted text(s) are hidden here and will be removed from your phone once TextSort is the default.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Row {
            TextButton(onClick = onMakeDefault) { Text("Make default") }
            if (hidden > 0) {
                TextButton(onClick = onRestore) { Text("Restore") }
            }
        }
    }
}

@Composable
fun MainScreen(vm: MainViewModel, onMakeDefault: () -> Unit) {
    val ctx = LocalContext.current
    var selection by remember { mutableStateOf(setOf<Long>()) }
    var moveIds by remember { mutableStateOf<List<Long>?>(null) }
    var deleteIds by remember { mutableStateOf<List<Long>?>(null) }
    val selecting = selection.isNotEmpty()

    BackHandler(enabled = selecting) { selection = emptySet() }

    Column(Modifier.fillMaxSize()) {
        if (selecting) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { selection = emptySet() }) { Text("Cancel") }
                Text(
                    selection.size.toString() + " selected",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { selection = vm.items.map { it.id }.toSet() }) { Text("All") }
                TextButton(onClick = { moveIds = selection.toList() }) { Text("Move") }
                TextButton(onClick = { deleteIds = selection.toList() }) { Text("Delete") }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "TextSort",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { vm.openCompose("", null) }) { Text("New") }
                TextButton(onClick = { vm.sync(resort = true) }) { Text("Re-sort") }
            }
        }

        if (vm.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            Spacer(Modifier.height(4.dp))
        }

        if (!selecting && !vm.isDefaultSms) {
            DefaultBanner(
                hidden = vm.deletedCount,
                onMakeDefault = onMakeDefault,
                onRestore = { vm.restoreDeleted() }
            )
        }

        OutlinedTextField(
            value = vm.query,
            onValueChange = { vm.search(it) },
            singleLine = true,
            placeholder = { Text("Search messages") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = vm.selected == null && !vm.showArchived,
                    onClick = { vm.select(null) },
                    label = { Text("All " + vm.counts.values.sum()) }
                )
            }
            items(Category.entries.filter { (vm.counts[it] ?: 0) > 0 || vm.selected == it }) { c ->
                FilterChip(
                    selected = !vm.showArchived && vm.selected == c,
                    onClick = { vm.select(c) },
                    label = { Text(c.label + " " + (vm.counts[c] ?: 0)) }
                )
            }
            if (vm.archivedCount > 0 || vm.showArchived) {
                item {
                    FilterChip(
                        selected = vm.showArchived,
                        onClick = { vm.showArchive() },
                        label = { Text("Archived " + vm.archivedCount) }
                    )
                }
            }
        }

        if (vm.items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (vm.busy) "Sorting your messages…" else if (vm.showArchived) "Nothing archived" else "No messages here yet",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(vm.items, key = { it.id }) { m ->
                    SwipeRow(
                        enabled = !selecting,
                        archiveLabel = if (m.archived) "Unarchive" else "Archive",
                        onSwipeRight = {
                            vm.delete(listOf(m.id))
                            Toast.makeText(
                                ctx,
                                if (vm.isDefaultSms) "Deleted" else "Hidden. Make TextSort the default texting app to delete it from the phone.",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onSwipeLeft = {
                            vm.archive(listOf(m.id), !m.archived)
                            Toast.makeText(ctx, if (m.archived) "Moved back" else "Archived", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        MessageRow(
                            m = m,
                            selecting = selecting,
                            selected = selection.contains(m.id),
                            onTap = {
                                if (selecting) {
                                    selection = if (selection.contains(m.id)) selection - m.id else selection + m.id
                                } else {
                                    vm.openThread(m.address, m.name)
                                }
                            },
                            onLong = { selection = selection + m.id }
                        )
                    }
                }
            }
        }
    }

    val mv = moveIds
    if (mv != null) {
        MovePicker(
            count = mv.size,
            onDismiss = { moveIds = null },
            onPick = { cat, sender ->
                vm.move(mv, cat, sender)
                moveIds = null
                selection = emptySet()
            }
        )
    }

    val del = deleteIds
    if (del != null) {
        AlertDialog(
            onDismissRequest = { deleteIds = null },
            title = {
                Text(if (del.size == 1) "Delete this message?" else "Delete " + del.size + " messages?")
            },
            text = {
                Text(
                    if (vm.isDefaultSms) {
                        "They will be deleted from your phone."
                    } else {
                        "They are hidden here now and removed from your phone once TextSort is your default " +
                            "texting app. Restore brings them back until then."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(del)
                    deleteIds = null
                    selection = emptySet()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteIds = null }) { Text("Cancel") } }
        )
    }

    val pr = vm.purgeResult
    if (pr != null) {
        AlertDialog(
            onDismissRequest = { vm.clearPurgeResult() },
            title = { Text(if (pr < 0) "Could not delete" else "Deleted") },
            text = {
                Text(
                    if (pr < 0) {
                        "Android did not allow TextSort to delete from your phone's messages."
                    } else {
                        pr.toString() + " text(s) removed from your phone."
                    }
                )
            },
            confirmButton = { TextButton(onClick = { vm.clearPurgeResult() }) { Text("OK") } }
        )
    }
}

@Composable
fun ConversationScreen(vm: MainViewModel, onMakeDefault: () -> Unit, onPickContact: () -> Unit) {
    val t = vm.thread ?: return
    val ctx = LocalContext.current
    var draft by remember(t.address, t.isNew) { mutableStateOf(vm.composeBody) }
    val listState = rememberLazyListState()

    BackHandler { vm.closeThread() }

    LaunchedEffect(vm.threadMsgs.size) {
        if (vm.threadMsgs.isNotEmpty()) listState.scrollToItem(vm.threadMsgs.size - 1)
    }

    val recipient = if (t.isNew) vm.composeTo else t.address
    val canSend = vm.isDefaultSms && draft.isNotBlank() && recipient.isNotBlank()

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { vm.closeThread() }) { Text("Back") }
            if (t.isNew) {
                OutlinedTextField(
                    value = vm.composeTo,
                    onValueChange = { vm.updateComposeTo(it) },
                    singleLine = true,
                    placeholder = { Text("To: phone number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onPickContact) { Text("Contacts") }
            } else {
                Column(Modifier.weight(1f)) {
                    Text(
                        t.name ?: t.address,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (t.name != null) {
                        Text(t.address, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        if (!vm.isDefaultSms) {
            DefaultBanner(hidden = 0, onMakeDefault = onMakeDefault, onRestore = {})
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(vm.threadMsgs, key = { it.id }) { m -> Bubble(m) }
        }

        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("Message") },
                maxLines = 5,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(
                enabled = canSend,
                onClick = {
                    vm.send(recipient, draft) { ok ->
                        if (ok) {
                            draft = ""
                        } else {
                            Toast.makeText(ctx, "Could not send that text.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            ) { Text("Send") }
        }
    }
}

@Composable
fun Bubble(m: ConvMsg) {
    val out = m.outgoing
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (out) Arrangement.End else Arrangement.Start
    ) {
        Column(
            Modifier.widthIn(max = 280.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    if (out) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(m.body)
            Text(
                if (m.failed) "Failed to send · " + formatDate(m.date) else formatDate(m.date),
                style = MaterialTheme.typography.labelSmall,
                color = if (m.failed) Color(0xFFFF5252) else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Swipe right to delete (red), swipe left to archive (blue). Past 35% of the width it commits. */
@Composable
fun SwipeRow(
    enabled: Boolean,
    archiveLabel: String,
    onSwipeRight: () -> Unit,
    onSwipeLeft: () -> Unit,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var widthPx by remember { mutableStateOf(1f) }
    val rightNow by rememberUpdatedState(onSwipeRight)
    val leftNow by rememberUpdatedState(onSwipeLeft)

    Box(Modifier.fillMaxWidth().onSizeChanged { widthPx = it.width.toFloat() }) {
        val x = offset.value
        if (x != 0f) {
            Box(
                Modifier.matchParentSize()
                    .background(if (x > 0f) Color(0xFFC62828) else Color(0xFF1565C0))
                    .padding(horizontal = 24.dp),
                contentAlignment = if (x > 0f) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Text(
                    if (x > 0f) "Delete" else archiveLabel,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .background(MaterialTheme.colorScheme.background)
                .pointerInput(enabled) {
                    if (enabled) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                val end = offset.value
                                val limit = widthPx * 0.35f
                                scope.launch {
                                    if (end > limit) {
                                        offset.animateTo(widthPx, tween(140))
                                        rightNow()
                                    } else if (end < -limit) {
                                        offset.animateTo(-widthPx, tween(140))
                                        leftNow()
                                    } else {
                                        offset.animateTo(0f, tween(140))
                                    }
                                }
                            },
                            onDragCancel = { scope.launch { offset.animateTo(0f, tween(140)) } }
                        ) { change, dragAmount ->
                            change.consume()
                            scope.launch { offset.snapTo(offset.value + dragAmount) }
                        }
                    }
                }
        ) {
            content()
        }
    }
}

@Composable
fun MessageRow(
    m: Msg,
    selecting: Boolean,
    selected: Boolean,
    onTap: () -> Unit,
    onLong: () -> Unit
) {
    val ctx = LocalContext.current
    val tapNow by rememberUpdatedState(onTap)
    val longNow by rememberUpdatedState(onLong)
    val code = if (m.category == Category.CODES) extractCode(m.body) else null
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent

    Row(
        Modifier.fillMaxWidth()
            .background(bg)
            .pointerInput(m.id) {
                detectTapGestures(onTap = { tapNow() }, onLongPress = { longNow() })
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        if (selecting) {
            Checkbox(checked = selected, onCheckedChange = null)
        } else {
            Box(
                Modifier.padding(top = 6.dp).size(10.dp)
                    .background(Color(m.category.color), CircleShape)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                m.name ?: m.address,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                m.body,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                m.category.label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(m.category.color)
            )
            if (code != null && !selecting) {
                Spacer(Modifier.height(4.dp))
                AssistChip(
                    onClick = { copyCode(ctx, code) },
                    label = { Text("Copy " + code) }
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(formatDate(m.date), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun MovePicker(count: Int, onDismiss: () -> Unit, onPick: (Category, Boolean) -> Unit) {
    var applyAll by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = {
            Text(if (count == 1) "Move 1 message to" else "Move " + count + " messages to")
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Category.entries.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(c.color).copy(alpha = 0.18f))
                            .clickable { onPick(c, applyAll) }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(12.dp).background(Color(c.color), CircleShape))
                        Spacer(Modifier.width(12.dp))
                        Text(c.label, fontWeight = FontWeight.Medium)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().clickable { applyAll = !applyAll },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = applyAll, onCheckedChange = { applyAll = it })
                    Text("Also sort all other and future texts from these senders here")
                }
            }
        }
    )
}

fun copyCode(ctx: Context, code: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("code", code))
    Toast.makeText(ctx, "Copied " + code, Toast.LENGTH_SHORT).show()
}

fun formatDate(ms: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance()
    then.timeInMillis = ms
    val pattern = when {
        now.get(Calendar.YEAR) != then.get(Calendar.YEAR) -> "MMM d, yyyy"
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR) -> "h:mm a"
        else -> "MMM d"
    }
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ms))
}
