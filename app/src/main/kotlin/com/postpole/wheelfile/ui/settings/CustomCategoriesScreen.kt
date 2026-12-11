package com.postpole.wheelfile.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.postpole.wheelfile.R
import com.postpole.wheelfile.data.db.CustomCategory
import com.postpole.wheelfile.data.db.ExpenseCategory
import com.postpole.wheelfile.domain.category.CustomCategoryRules
import com.postpole.wheelfile.ui.common.WfTextField
import com.postpole.wheelfile.ui.entry.label
import com.postpole.wheelfile.ui.theme.Sizes
import com.postpole.wheelfile.ui.theme.Spacing

/** Pro only. A free user who lands here (stale back stack) is sent to the Pro screen by the ViewModel's event. */
@Composable
fun CustomCategoriesRoute(
    onBack: () -> Unit,
    onProRequired: () -> Unit,
    viewModel: CustomCategoriesViewModel = hiltViewModel(),
) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.events.collect { if (it == CustomCategoryEvent.ProRequired) onProRequired() }
    }
    CustomCategoriesScreen(
        categories = categories,
        onBack = onBack,
        onAdd = viewModel::add,
        onRename = viewModel::rename,
        onDelete = viewModel::delete,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomCategoriesScreen(
    categories: List<CustomCategory>,
    onBack: () -> Unit,
    onAdd: (String) -> Unit,
    onRename: (id: Long, name: String) -> Unit,
    onDelete: (id: Long) -> Unit,
) {
    // The dialog state survives rotation and process death. editingId is null while adding.
    var showNameDialog by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.custom_categories_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
        floatingActionButton = {
            // The silent technical ceiling: no badge and no message, the button is just not there.
            if (categories.size < CustomCategoryRules.MAX_COUNT) {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingId = null
                        showNameDialog = true
                    },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.custom_category_new)) },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            if (categories.isEmpty()) {
                Text(
                    stringResource(R.string.custom_categories_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(Spacing.l),
                )
            }
            LazyColumn {
                items(categories, key = { it.id }) { category ->
                    ListItem(
                        headlineContent = { Text(category.name) },
                        trailingContent = {
                            Row {
                                IconButton(
                                    onClick = {
                                        editingId = category.id
                                        showNameDialog = true
                                    },
                                    modifier = Modifier.size(Sizes.touchTargetMin),
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = stringResource(R.string.custom_category_rename_cd, category.name),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { deletingId = category.id }, modifier = Modifier.size(Sizes.touchTargetMin)) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.custom_category_delete_cd, category.name),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        },
                        modifier = Modifier.heightIn(min = Sizes.listRowMin),
                    )
                }
                // The last row is never hidden behind the button.
                item { Spacer(Modifier.height(Sizes.fab + Sizes.fabGap + Sizes.fabGap)) }
            }
        }
    }

    if (showNameDialog) {
        val editing = categories.firstOrNull { it.id == editingId }
        CategoryNameDialog(
            title = stringResource(if (editing == null) R.string.custom_category_new else R.string.custom_category_rename_title),
            initial = editing?.name.orEmpty(),
            editingId = editing?.id,
            existing = categories,
            onSave = { name ->
                if (editing == null) onAdd(name) else onRename(editing.id, name)
                showNameDialog = false
            },
            onDismiss = { showNameDialog = false },
        )
    }

    deletingId?.let { id ->
        val target = categories.firstOrNull { it.id == id }
        if (target == null) {
            deletingId = null
        } else {
            AlertDialog(
                onDismissRequest = { deletingId = null },
                title = { Text(stringResource(R.string.custom_category_delete_title, target.name)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) { Text(stringResource(R.string.custom_category_delete_message)) }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            onDelete(target.id)
                            deletingId = null
                        },
                        modifier = Modifier.heightIn(min = Sizes.touchTargetMin),
                    ) { Text(stringResource(R.string.custom_category_delete_confirm), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { deletingId = null }, modifier = Modifier.heightIn(min = Sizes.touchTargetMin)) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }
    }
}

/**
 * Add and rename share this dialog (the Expense form uses it too). The typed text survives rotation and process death.
 * Names are cut to 30 characters as they are typed or pasted.
 */
@Composable
fun CategoryNameDialog(
    title: String,
    initial: String,
    editingId: Long?,
    existing: List<CustomCategory>,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    val builtIn = ExpenseCategory.entries.map { stringResource(it.label()) }
    val result = CustomCategoryRules.validate(text, existing, builtIn, editingId)
    // A clash shows as soon as it is typed; "enter a name" waits until the user tries to save.
    val error = (result as? CustomCategoryRules.Result.Invalid)?.error?.takeIf {
        it == CustomCategoryRules.Error.EXISTS || attempted
    }
    val errorText = when (error) {
        CustomCategoryRules.Error.EMPTY -> stringResource(R.string.custom_category_error_empty)
        CustomCategoryRules.Error.EXISTS -> stringResource(R.string.custom_category_error_exists)
        null -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                WfTextField(
                    label = stringResource(R.string.custom_category_name_label),
                    value = text,
                    onValueChange = { text = CustomCategoryRules.capInput(it) },
                    error = errorText,
                    imeAction = ImeAction.Done,
                    onDone = {
                        attempted = true
                        if (result is CustomCategoryRules.Result.Ok) onSave(CustomCategoryRules.normalize(text))
                    },
                    capitalization = KeyboardCapitalization.Sentences,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    attempted = true
                    if (result is CustomCategoryRules.Result.Ok) onSave(CustomCategoryRules.normalize(text))
                },
                modifier = Modifier.heightIn(min = Sizes.touchTargetMin),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = Sizes.touchTargetMin)) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
