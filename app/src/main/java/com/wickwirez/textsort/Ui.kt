package com.wickwirez.textsort

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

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
    onPurge: () -> Unit,
    onSwitchBack: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.systemBarsPadding().imePadding()) {
            if (vm.granted) MainScreen(vm, onPurge, onSwitchBack) else PermissionScreen(onAsk, onSettings)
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
                "Allow access to your messages (to sort existing and new texts) and contacts " +
                "(so people you know land in Personal).",
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onAsk) { Text("Allow access") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onSettings) { Text("Open app settings") }
    }
}

@Composable
fun MainScreen(vm: MainViewModel, onPurge: () -> Unit, onSwitchBack: () -> Unit) {
    val ctx = LocalContext.current
    var selection by remember { mutableStateOf(setOf<Long>()) }
    var detail by remember { mutableStateOf<Msg?>(null) }
    var moveIds by remember { mutableStateOf<List<Long>?>(null) }
    var deleteIds by remember { mutableStateOf<List<Long>?>(null) }
    var confirmPurge by remember { mutableStateOf(false) }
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
                TextButton(onClick = { vm.sync(resort = true) }) { Text("Re-sort") }
            }
        }

        if (vm.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            Spacer(Modifier.height(4.dp))
        }

        if (!selecting && vm.deletedCount > 0) {
            Column(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    vm.deletedCount.toString() + " deleted in TextSort. They are still in your Messages app until you remove them there.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row {
                    TextButton(onClick = { vm.restoreDeleted() }) { Text("Restore") }
                    TextButton(onClick = { confirmPurge = true }) { Text("Delete from Messages") }
                }
            }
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
                            Toast.makeText(ctx, "Deleted here. Use Delete from Messages to finish.", Toast.LENGTH_SHORT).show()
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
                                    detail = m
                                }
                            },
                            onLong = { selection = selection + m.id }
                        )
                    }
                }
            }
        }
    }

    val d = detail
    if (d != null) {
        DetailDialog(
            m = d,
            onDismiss = { detail = null },
            onMove = {
                detail = null
                moveIds = listOf(d.id)
            },
            onDelete = {
                detail = null
                deleteIds = listOf(d.id)
            },
            onOpen = { openThread(ctx, d.address) }
        )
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
                    "They disappear from TextSort now. To remove them from your Messages app too, " +
                        "tap Delete from Messages afterwards. Restore brings them back until then."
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

    if (confirmPurge) {
        AlertDialog(
            onDismissRequest = { confirmPurge = false },
            title = { Text("Delete from Messages?") },
            text = {
                Text(
                    "Android only lets the default texting app delete texts, so TextSort will ask to " +
                        "become the default for a moment, remove the " + vm.deletedCount +
                        " deleted text(s) from Messages, then ask you to switch back. " +
                        "New texts that arrive in between are saved. Picture messages are not received during that moment."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmPurge = false
                    onPurge()
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { confirmPurge = false }) { Text("Cancel") } }
        )
    }

    val pr = vm.purgeResult
    if (pr != null) {
        AlertDialog(
            onDismissRequest = { vm.clearPurgeResult() },
            title = { Text(if (pr < 0) "Could not delete" else "Deleted from Messages") },
            text = {
                Text(
                    if (pr < 0) {
                        "Android did not let TextSort act as the default texting app, so nothing was removed from Messages."
                    } else {
                        pr.toString() + " text(s) removed from Messages. Switch back now so your Messages app receives texts again."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearPurgeResult()
                    onSwitchBack()
                }) { Text("Switch back") }
            },
            dismissButton = { TextButton(onClick = { vm.clearPurgeResult() }) { Text("Later") } }
        )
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
fun DetailDialog(
    m: Msg,
    onDismiss: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit
) {
    val ctx = LocalContext.current
    val code = if (m.category == Category.CODES) extractCode(m.body) else null

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text(m.name ?: m.address, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    m.category.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(m.category.color)
                )
                Spacer(Modifier.height(8.dp))
                Text(m.body, style = MaterialTheme.typography.bodyMedium)
                if (code != null) {
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { copyCode(ctx, code) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Copy code " + code)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onMove) { Text("Move") }
                    TextButton(onClick = onDelete) { Text("Delete") }
                    TextButton(onClick = onOpen) { Text("Messages") }
                }
            }
        }
    )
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

/** Opens this sender's thread in your messaging app, where texts can be truly deleted. */
fun openThread(ctx: Context, address: String) {
    try {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(address)))
        val def = Telephony.Sms.getDefaultSmsPackage(ctx)
        if (def != null && def != ctx.packageName) i.setPackage(def)
        ctx.startActivity(i)
    } catch (e: Exception) {
        Toast.makeText(ctx, "No messaging app found", Toast.LENGTH_SHORT).show()
    }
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
