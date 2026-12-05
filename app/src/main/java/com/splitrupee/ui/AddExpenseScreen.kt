@file:OptIn(ExperimentalMaterial3Api::class)

package com.splitrupee.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.splitrupee.data.ImageTextReader
import com.splitrupee.domain.Group
import com.splitrupee.domain.ReceiptParser
import kotlinx.coroutines.launch
import java.io.File
import com.splitrupee.domain.Money
import com.splitrupee.domain.SplitCalculator
import com.splitrupee.domain.SplitType

@Composable
fun AddExpenseScreen(vm: MainViewModel, group: Group) {
    val members = group.activeMembers
    var description by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var paidBy by remember { mutableStateOf(members.firstOrNull()?.id.orEmpty()) }
    var splitType by remember { mutableStateOf(SplitType.EQUAL) }
    val included = remember { mutableStateMapOf<String, Boolean>().apply { members.forEach { put(it.id, true) } } }
    val exactInputs = remember { mutableStateMapOf<String, String>() }
    val percentInputs = remember { mutableStateMapOf<String, String>() }

    val total = Money.parse(amountText) ?: 0L

    // ---- Fill the form from a screenshot or photo ----
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanState by remember { mutableStateOf<ScanState>(ScanState.Idle) }
    var photoUri by remember { mutableStateOf<Uri?>(null) }

    fun scan(uri: Uri) {
        scanState = ScanState.Reading
        scope.launch {
            val text = ImageTextReader.read(context, uri)
            val parsed = text?.let { ReceiptParser.parse(it) }
            if (parsed == null || !parsed.understood) {
                scanState = ScanState.NotUnderstood
                return@launch
            }
            amountText = Money.toInput(parsed.amountPaise!!)
            parsed.description?.let { description = it }
            val payer = ReceiptParser.matchMember(parsed.payerName, members)
            payer?.let { paidBy = it.id }
            scanState = ScanState.Filled(
                filledDescription = parsed.description != null,
                payerGuess = payer?.name,
                payerSeen = parsed.payerName,
            )
        }
    }

    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = photoUri
        if (ok && uri != null) scan(uri)
    }
    fun startCamera() {
        val dir = File(context.cacheDir, "scan").apply { mkdirs() }
        val file = File(dir, "photo-${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        photoUri = uri
        takePhoto.launch(uri)
    }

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
        vm.addExpense(group.id, description, total, paidBy, splitType, shares)
        vm.back()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add expense") },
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
            ScanCard(
                state = scanState,
                onCamera = { startCamera() },
            )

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
                Text("Save expense")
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

private sealed interface ScanState {
    data object Idle : ScanState
    data object Reading : ScanState
    data object NotUnderstood : ScanState
    data class Filled(
        val filledDescription: Boolean,
        val payerGuess: String?,
        val payerSeen: String?,
    ) : ScanState
}

@Composable
private fun ScanCard(state: ScanState, onCamera: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Fill from a photo", style = MaterialTheme.typography.titleMedium)
            Text(
                "Take a photo of a bill or a payment screen. I'll read the amount, who paid and " +
                    "what it was for. It's read on your phone and never uploaded.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onCamera, enabled = state != ScanState.Reading) { Text("Take photo") }
            }
            when (state) {
                ScanState.Idle -> {}
                ScanState.Reading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.width(20.dp).height(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Reading the image…")
                }
                ScanState.NotUnderstood -> Text(
                    "I couldn't make sense of that photo. Try a clearer one, or add the details yourself below.",
                    color = OwesColor,
                )
                is ScanState.Filled -> Column {
                    Text("Filled in below. Please check it and change anything that's wrong.", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    if (!state.filledDescription) {
                        Text("I couldn't tell what it was for. Add a description.", style = MaterialTheme.typography.bodySmall)
                    }
                    if (state.payerGuess == null) {
                        Text(
                            if (state.payerSeen != null) "I saw \"${state.payerSeen}\" but it isn't in this group, so check \"Paid by\"."
                            else "I couldn't tell who paid. Check \"Paid by\".",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        Text("Paid by ${state.payerGuess}.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
