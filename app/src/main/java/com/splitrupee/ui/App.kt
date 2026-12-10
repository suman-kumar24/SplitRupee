package com.splitrupee.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun App(vm: MainViewModel = viewModel()) {
    val groups by vm.groups.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val stack = vm.stack

    BackHandler(enabled = stack.size > 1) { vm.back() }

    vm.clipboardOffer?.let { offer ->
        val exists = groups.any { it.id == offer.id }
        AlertDialog(
            onDismissRequest = { vm.dismissOffer() },
            title = { Text(if (exists) "Update \"${offer.name}\"?" else "Add \"${offer.name}\"?") },
            text = {
                Text(
                    "A friend shared this group with you (${offer.activeMembers.size} people, " +
                        "${offer.activeExpenses.size} expenses)." +
                        if (exists) " Their changes will be merged into your copy." else ""
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val msg = vm.acceptOffer()
                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                }) { Text(if (exists) "Update" else "Add group") }
            },
            dismissButton = { TextButton(onClick = { vm.dismissOffer() }) { Text("Not now") } },
        )
    }

    when (val screen = stack.last()) {
        Screen.Groups -> GroupsScreen(vm, groups)

        is Screen.GroupDetail -> {
            val group = groups.firstOrNull { it.id == screen.groupId }
            if (group == null) LaunchedEffect(screen) { vm.back() } else GroupScreen(vm, group)
        }

        is Screen.AddExpense -> {
            val group = groups.firstOrNull { it.id == screen.groupId }
            if (group == null) LaunchedEffect(screen) { vm.back() } else AddExpenseScreen(vm, group)
        }

        is Screen.EditExpense -> {
            val group = groups.firstOrNull { it.id == screen.groupId }
            val expense = group?.expenses?.firstOrNull { it.id == screen.expenseId && !it.deleted }
            if (group == null || expense == null) {
                LaunchedEffect(screen) { vm.back() }
            } else {
                AddExpenseScreen(vm, group, existing = expense)
            }
        }
    }
}
