package com.wickwirez.textsort

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
fun Root(vm: MainViewModel, onAsk: () -> Unit, onSettings: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.systemBarsPadding().imePadding()) {
            if (vm.granted) MainScreen(vm) else PermissionScreen(onAsk, onSettings)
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
fun MainScreen(vm: MainViewModel) {
    var editing by remember { mutableStateOf<Msg?>(null) }

    Column(Modifier.fillMaxSize()) {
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

        if (vm.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            Spacer(Modifier.height(4.dp))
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
                    selected = vm.selected == null,
                    onClick = { vm.select(null) },
                    label = { Text("All " + vm.counts.values.sum()) }
                )
            }
            items(Category.entries.filter { (vm.counts[it] ?: 0) > 0 || vm.selected == it }) { c ->
                FilterChip(
                    selected = vm.selected == c,
                    onClick = { vm.select(c) },
                    label = { Text(c.label + " " + (vm.counts[c] ?: 0)) }
                )
            }
        }

        if (vm.items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (vm.busy) "Sorting your messages…" else "No messages here yet",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(vm.items, key = { it.id }) { m ->
                    MessageRow(m) { editing = m }
                }
            }
        }
    }

    val current = editing
    if (current != null) {
        CategoryDialog(
            m = current,
            onDismiss = { editing = null },
            onPick = { cat, sender ->
                vm.recategorize(current, cat, sender)
                editing = null
            }
        )
    }
}

@Composable
fun MessageRow(m: Msg, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            Modifier.padding(top = 6.dp).size(10.dp)
                .background(Color(m.category.color), CircleShape)
        )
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
        }
        Spacer(Modifier.width(8.dp))
        Text(formatDate(m.date), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun CategoryDialog(m: Msg, onDismiss: () -> Unit, onPick: (Category, Boolean) -> Unit) {
    var applyAll by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text(m.name ?: m.address, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(m.body, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().clickable { applyAll = !applyAll },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = applyAll, onCheckedChange = { applyAll = it })
                    Text("Always sort this sender here")
                }
                Spacer(Modifier.height(8.dp))
                Text("Move to:", style = MaterialTheme.typography.labelLarge)
                Category.entries.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(c, applyAll) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(10.dp).background(Color(c.color), CircleShape))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            c.label,
                            fontWeight = if (c == m.category) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    )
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
