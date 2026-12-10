@file:OptIn(ExperimentalMaterial3Api::class)

package com.splitrupee.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.splitrupee.domain.Expense
import com.splitrupee.domain.Group
import com.splitrupee.domain.Money
import com.splitrupee.domain.SplitCalculator
import com.splitrupee.domain.SplitType

@Composable
fun AddExpenseScreen(vm: MainViewModel, group: Group, existing: Expense? = null) {
    val members = group.activeMembers
    var description by remember { mutableStateOf(existing?.description.orEmpty()) }
    var amountText by remember {
        mutableStateOf(existing?.let { Money.toInput(it.amountPaise) }.orEmpty())
    }
    var paidBy by remember { mutableStateOf(existing?.paidBy ?: members.firstOrNull()?.id.orEmpty()) }
    var splitType by remember { mutableStateOf(existing?.splitType ?: SplitType.EQUAL) }
    val included = remember {
        mutableStateMapOf<String, Boolean>().apply {
            members.forEach { m ->
                val wasIncluded = existing == null ||
                    existing.splitType != SplitType.EQUAL ||
                    existing.shares.containsKey(m.id)
                put(m.id, wasIncluded)
            }
        }
    }
    val exactInputs = remember {
        mutableStateMapOf<String, String>().apply {
            if (existing?.splitType == SplitType.EXACT) {
                existing.shares.forEach { (id, paise) ->
                    if (paise > 0) put(id, Money.toInput(paise))
                }
            }
        }
    }
    val percentInputs = remember {
        mutableStateMapOf<String, String>().apply {
            val e = existing
            if (e != null && e.splitType == SplitType.PERCENT && e.amountPaise > 0) {
                val raw = members
                    .filter { (e.shares[it.id] ?: 0L) > 0 }
                    .associate { it.id to (e.shares.getValue(it.id) * 100.0 / e.amountPaise) }
                val rounded = raw.mapValues { kotlin.math.round(it.value * 100) / 100.0 }.toMutableMap()
                raw.maxByOrNull { it.value }?.key?.let { largest ->
                    rounded[largest] = rounded.getValue(largest) + (100.0 - rounded.values.sum())
                }
                rounded.forEach { (id, pct) -> put(id, "%.2f".format(pct)) }
            }
        }
    }

    val total = Money.parse(amountText) ?: 0L

    // Work out the split (or the reason it doesn't add up yet) on every change.
    val result: Result<Map<String, Long>> = runCatching {
        when (splitType) {
            SplitType.EQUAL -> SplitCalculator.equal(total, members.filter { included[it.id] == true }.map { it.id })
            SplitType.EXACT -> SplitCalculator.exact(total, members.associate { m ->
                val text = exactInputs[m.id].orEmpty()
                val paise = if (text.isBlank()) 0L else Money.parse(text)
                    ?: throw IllegalArgumentException("\"$text\" isn't a valid amount for ${m.name}")
                m.id to paise
            })
            SplitType.PERCENT -> SplitCalculator.percent(total, members.associate { m ->
                val text = percentInputs[m.id].orEmpty().trim()
                val pct = if (text.isEmpty()) 0.0 else text.toDoubleOrNull()
                    ?: throw IllegalArgumentException("\"$text\" isn't a valid percentage for ${m.name}")
                m.id to pct
            })
        }
    }
    val canSave = result.isSuccess && paidBy.isNotEmpty() && total > 0

    fun save() {
        val shares = result.getOrNull() ?: return
        if (existing != null) {
            vm.updateExpense(group.id, existing.id, description, total, paidBy, splitType, shares)
        } else {
            vm.addExpense(group.id, description, total, paidBy, splitType, shares)
        }
        vm.back()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (existing != null) "Edit expense" else "Add expense") },
                navigationIcon = {
                    IconButton(onClick = { vm.back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = { TextButton(enabled = canSave, onClick = { save() }) { Text("Save") } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("What was it for?") },
                placeholder = { Text("Dinner, cab, groceries…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text("Amount (₹)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )

            MemberPicker("Paid by", members, paidBy) { paidBy = it }

            Text("Split", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SplitChip("Equally", splitType == SplitType.EQUAL) { splitType = SplitType.EQUAL }
                SplitChip("Exact ₹", splitType == SplitType.EXACT) { splitType = SplitType.EXACT }
                SplitChip("Percent %", splitType == SplitType.PERCENT) { splitType = SplitType.PERCENT }
            }

            when (splitType) {
                SplitType.EQUAL -> {
                    val shares = result.getOrNull().orEmpty()
                    members.forEach { m ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = included[m.id] == true,
                                onCheckedChange = { included[m.id] = it },
                            )
                            Text(m.name, Modifier.weight(1f))
                            shares[m.id]?.let { Text(Money.format(it)) }
                        }
                    }
                }

                SplitType.EXACT -> {
                    members.forEach { m ->
                        AmountRow(m.name, exactInputs[m.id].orEmpty(), "₹") { exactInputs[m.id] = it }
                    }
                    val entered = members.sumOf { Money.parse(exactInputs[it.id].orEmpty()) ?: 0L }
                    Text(
                        "${Money.format(entered)} of ${Money.format(total)} assigned · " +
                            "${Money.format(total - entered)} left",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                SplitType.PERCENT -> {
                    val shares = result.getOrNull().orEmpty()
                    members.forEach { m ->
                        AmountRow(
                            m.name,
                            percentInputs[m.id].orEmpty(),
                            "%",
                            trailing = shares[m.id]?.let { Money.format(it) },
                        ) { percentInputs[m.id] = it }
                    }
                    val pctSum = members.sumOf { percentInputs[it.id].orEmpty().trim().toDoubleOrNull() ?: 0.0 }
                    Text("Total ${"%.2f".format(pctSum)}% of 100%", style = MaterialTheme.typography.bodySmall)
                }
            }

            if (total > 0) {
                result.exceptionOrNull()?.message?.let { Text(it, color = OwesColor) }
            }

            Spacer(Modifier.height(8.dp))
            Button(enabled = canSave, onClick = { save() }, modifier = Modifier.fillMaxWidth()) {
                Text(if (existing != null) "Update expense" else "Save expense")
            }
        }
    }
}

@Composable
private fun SplitChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

@Composable
private fun AmountRow(
    name: String,
    value: String,
    unit: String,
    trailing: String? = null,
    onChange: (String) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(unit) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.width(120.dp),
        )
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(trailing, Modifier.width(80.dp))
        }
    }
}
