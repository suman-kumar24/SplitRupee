@file:OptIn(ExperimentalMaterial3Api::class)

package com.splitrupee.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.splitrupee.domain.Expense
import com.splitrupee.domain.Group
import com.splitrupee.domain.Money
import com.splitrupee.domain.Settlement
import com.splitrupee.domain.SplitCalculator
import com.splitrupee.domain.Transfer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GroupScreen(vm: MainViewModel, group: Group) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var showMembers by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    val context = LocalContext.current

    fun share() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, vm.shareText(group))
        }
        context.startActivity(Intent.createChooser(send, "Share group"))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(group.name) },
                navigationIcon = {
                    IconButton(onClick = { vm.back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showMembers = true }) {
                        Icon(Icons.Filled.Person, contentDescription = "People")
                    }
                    IconButton(onClick = { share() }) {
                        Icon(Icons.Filled.Share, contentDescription = "Share with friends")
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Rename group") },
                                onClick = { menuOpen = false; showRename = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Delete group") },
                                onClick = { menuOpen = false; confirmDelete = true },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (group.activeMembers.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { vm.open(Screen.AddExpense(group.id)) },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Add expense") },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Expenses") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Balances") })
            }
            when (tab) {
                0 -> ActivityTab(vm, group)
                else -> BalancesTab(vm, group)
            }
        }
    }

    if (showMembers) MembersDialog(vm, group) { showMembers = false }

    if (showRename) {
        TextInputDialog(
            title = "Rename group",
            initial = group.name,
            label = "Group name",
            onDismiss = { showRename = false },
            onDone = { showRename = false; vm.renameGroup(group.id, it) },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete \"${group.name}\"?") },
            text = { Text("This removes the group and all its expenses from this phone. Friends' copies are not affected.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deleteGroup(group.id) }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

// ---------------------------------------------------------------- Expenses tab

private sealed interface ActivityItem {
    val createdAt: Long
    val id: String

    data class E(val e: Expense) : ActivityItem {
        override val createdAt: Long get() = e.createdAt
        override val id: String get() = e.id
    }

    data class S(val s: Settlement) : ActivityItem {
        override val createdAt: Long get() = s.createdAt
        override val id: String get() = s.id
    }
}

private val dateFormat = SimpleDateFormat("d MMM", Locale.ENGLISH)

@Composable
private fun ActivityTab(vm: MainViewModel, group: Group) {
    var openExpense by remember { mutableStateOf<Expense?>(null) }
    var openSettlement by remember { mutableStateOf<Settlement?>(null) }
    var confirmDeleteExpense by remember { mutableStateOf<Expense?>(null) }
    var confirmDeleteSettlement by remember { mutableStateOf<Settlement?>(null) }

    val items = (group.activeExpenses.map { ActivityItem.E(it) } +
        group.activeSettlements.map { ActivityItem.S(it) })
        .sortedByDescending { it.createdAt }

    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                if (group.activeMembers.isEmpty()) "Add people first using the person icon above."
                else "No expenses yet. Tap \"Add expense\".",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        return
    }

    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
        items(items, key = { it.id }) { item ->
            when (item) {
                is ActivityItem.E -> ListRow(
                    title = item.e.description,
                    subtitle = "${group.memberName(item.e.paidBy)} paid · ${dateFormat.format(Date(item.e.createdAt))}",
                    amount = Money.format(item.e.amountPaise),
                    onClick = { openExpense = item.e },
                )
                is ActivityItem.S -> ListRow(
                    title = "${group.memberName(item.s.fromId)} paid ${group.memberName(item.s.toId)}",
                    subtitle = "Settlement · ${dateFormat.format(Date(item.s.createdAt))}",
                    amount = Money.format(item.s.amountPaise),
                    amountColor = OwedColor,
                    onClick = { openSettlement = item.s },
                )
            }
            HorizontalDivider()
        }
    }

    openExpense?.let { e ->
        AlertDialog(
            onDismissRequest = { openExpense = null },
            title = { Text(e.description) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("${Money.format(e.amountPaise)} paid by ${group.memberName(e.paidBy)}")
                    Text(
                        "Split: " + when (e.splitType) {
                            com.splitrupee.domain.SplitType.EQUAL -> "equally"
                            com.splitrupee.domain.SplitType.EXACT -> "exact amounts"
                            com.splitrupee.domain.SplitType.PERCENT -> "by percentage"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    e.shares.forEach { (id, owed) ->
                        Row(Modifier.fillMaxWidth()) {
                            Text(group.memberName(id), Modifier.weight(1f))
                            Text(Money.format(owed))
                        }
                    }
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = {
                        openExpense = null
                        vm.open(Screen.EditExpense(group.id, e.id))
                    }) { Text("Edit") }
                    TextButton(onClick = { openExpense = null }) { Text("Close") }
                }
            },
            dismissButton = {
                TextButton(onClick = { openExpense = null; confirmDeleteExpense = e }) {
                    Text("Delete", color = OwesColor)
                }
            },
        )
    }

    openSettlement?.let { s ->
        AlertDialog(
            onDismissRequest = { openSettlement = null },
            title = { Text("Settlement") },
            text = {
                Text("${group.memberName(s.fromId)} paid ${group.memberName(s.toId)} ${Money.format(s.amountPaise)}.")
            },
            confirmButton = { TextButton(onClick = { openSettlement = null }) { Text("Close") } },
            dismissButton = {
                TextButton(onClick = { openSettlement = null; confirmDeleteSettlement = s }) {
                    Text("Delete", color = OwesColor)
                }
            },
        )
    }

    confirmDeleteExpense?.let { e ->
        AlertDialog(
            onDismissRequest = { confirmDeleteExpense = null },
            title = { Text("Delete expense?") },
            text = {
                Text("\"${e.description}\" (${Money.format(e.amountPaise)}) will be removed from this group. This can't be undone.")
            },
            confirmButton = {
                TextButton(onClick = { vm.deleteExpense(group.id, e.id); confirmDeleteExpense = null }) {
                    Text("Delete", color = OwesColor)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteExpense = null }) { Text("Cancel") } },
        )
    }

    confirmDeleteSettlement?.let { s ->
        AlertDialog(
            onDismissRequest = { confirmDeleteSettlement = null },
            title = { Text("Delete settlement?") },
            text = {
                Text("${group.memberName(s.fromId)} paid ${group.memberName(s.toId)} ${Money.format(s.amountPaise)}. This payment will be removed. This can't be undone.")
            },
            confirmButton = {
                TextButton(onClick = { vm.deleteSettlement(group.id, s.id); confirmDeleteSettlement = null }) {
                    Text("Delete", color = OwesColor)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteSettlement = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ListRow(
    title: String,
    subtitle: String,
    amount: String,
    amountColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Text(amount, style = MaterialTheme.typography.titleMedium, color = amountColor)
    }
}

// ---------------------------------------------------------------- Balances tab

private data class PaymentDraft(val fromId: String, val toId: String, val amountPaise: Long)

@Composable
private fun BalancesTab(vm: MainViewModel, group: Group) {
    val net = SplitCalculator.balances(group)
    val transfers = SplitCalculator.simplify(net)
    var draft by remember { mutableStateOf<PaymentDraft?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Who's up and who's down", style = MaterialTheme.typography.titleMedium) }
        items(group.members.filter { !it.deleted || (net[it.id] ?: 0L) != 0L }, key = { "b" + it.id }) { m ->
            val amount = net[m.id] ?: 0L
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(m.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                when {
                    amount > 0 -> Text("gets back ${Money.format(amount)}", color = OwedColor, fontWeight = FontWeight.SemiBold)
                    amount < 0 -> Text("owes ${Money.format(-amount)}", color = OwesColor, fontWeight = FontWeight.SemiBold)
                    else -> Text("settled up", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            Spacer(Modifier.height(16.dp))
            Text("Settle up", style = MaterialTheme.typography.titleMedium)
            Text(
                "The fewest payments that clear every balance.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (transfers.isEmpty()) {
            item { Text("Everyone is settled up.", color = OwedColor) }
        } else {
            items(transfers, key = { "t" + it.fromId + it.toId }) { t ->
                TransferCard(group, t) { draft = PaymentDraft(t.fromId, t.toId, t.amountPaise) }
            }
        }

        if (group.activeMembers.size >= 2) {
            item {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    val ms = group.activeMembers
                    draft = PaymentDraft(ms[0].id, ms[1].id, 0)
                }) { Text("Record a different payment") }
            }
        }
    }

    draft?.let { d ->
        RecordPaymentDialog(
            group = group,
            draft = d,
            onDismiss = { draft = null },
            onSave = { from, to, amount ->
                vm.addSettlement(group.id, from, to, amount)
                draft = null
            },
        )
    }
}

@Composable
private fun TransferCard(group: Group, t: Transfer, onRecord: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${group.memberName(t.fromId)} pays ${group.memberName(t.toId)}")
                Text(Money.format(t.amountPaise), style = MaterialTheme.typography.titleLarge)
            }
            Button(onClick = onRecord) { Text("Record") }
        }
    }
}

@Composable
private fun RecordPaymentDialog(
    group: Group,
    draft: PaymentDraft,
    onDismiss: () -> Unit,
    onSave: (String, String, Long) -> Unit,
) {
    var from by remember { mutableStateOf(draft.fromId) }
    var to by remember { mutableStateOf(draft.toId) }
    var amountText by remember { mutableStateOf(if (draft.amountPaise > 0) Money.toInput(draft.amountPaise) else "") }
    val amount = Money.parse(amountText)
    val valid = amount != null && amount > 0 && from != to

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record a payment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MemberPicker("Who paid", group.activeMembers, from) { from = it }
                MemberPicker("Paid to", group.activeMembers, to) { to = it }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount (₹)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (from == to) Text("Pick two different people.", color = OwesColor)
                Text(
                    "Change the amount if only part was paid.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onSave(from, to, amount!!) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------- Members

@Composable
private fun MembersDialog(vm: MainViewModel, group: Group, onDismiss: () -> Unit) {
    var newName by remember { mutableStateOf("") }
    var warning by remember { mutableStateOf<String?>(null) }
    val net = SplitCalculator.balances(group)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("People in ${group.name}") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                group.activeMembers.forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(m.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        IconButton(onClick = {
                            if ((net[m.id] ?: 0L) != 0L) {
                                warning = "${m.name} isn't settled up yet, so they can't be removed."
                            } else {
                                warning = null
                                vm.removeMember(group.id, m.id)
                            }
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove ${m.name}")
                        }
                    }
                }
                warning?.let { Text(it, color = OwesColor, style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Add a person") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        enabled = newName.isNotBlank(),
                        onClick = { vm.addMember(group.id, newName); newName = "" },
                    ) { Icon(Icons.Filled.Add, contentDescription = "Add") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

// ---------------------------------------------------------------- Shared bits

/** Shows everyone in the group as tappable chips, so it's obvious anyone can be picked. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MemberPicker(
    label: String,
    members: List<com.splitrupee.domain.Member>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            members.forEach { m ->
                androidx.compose.material3.FilterChip(
                    selected = m.id == selectedId,
                    onClick = { onSelect(m.id) },
                    label = { Text(m.name) },
                )
            }
        }
    }
}

@Composable
fun TextInputDialog(
    title: String,
    initial: String,
    label: String,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(enabled = value.isNotBlank(), onClick = { onDone(value) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
