package com.zenlink.hydra.feature.chat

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zenlink.hydra.core.designsystem.HydraCard
import com.zenlink.hydra.core.designsystem.Ink1
import com.zenlink.hydra.core.designsystem.Ink2
import com.zenlink.hydra.core.designsystem.LocalSignal
import com.zenlink.hydra.core.model.ChatMessage
import com.zenlink.hydra.core.model.MessageRole
import com.zenlink.hydra.core.model.MessageStatus
import kotlinx.coroutines.launch

/** A calm, local-first chat surface styled after the approved OLED-black reference. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    var draft by remember { mutableStateOf("") }
    var overflowExpanded by remember { mutableStateOf(false) }
    var composerActionsExpanded by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.content?.length) {
        if (state.messages.isNotEmpty()) listState.animateScrollToItem(state.messages.lastIndex)
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surface) {
                Text(
                    text = "Hydra",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(start = 24.dp, top = 28.dp, end = 24.dp, bottom = 20.dp),
                )
                NavigationDrawerItem(
                    label = { Text("Chat") },
                    selected = true,
                    onClick = { scope.launch { drawerState.close() } },
                    icon = { Icon(Icons.Filled.Create, contentDescription = null) },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )

                // Saved conversations. They were always written to the database; this is the way back in.
                val recents by viewModel.recents.collectAsState()
                if (recents.isNotEmpty()) {
                    Text(
                        text = "Recent",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 24.dp, top = 18.dp, bottom = 4.dp),
                    )
                    recents.take(15).forEach { chat ->
                        Surface(
                            onClick = {
                                scope.launch {
                                    drawerState.close()
                                    viewModel.openChat(chat.id)
                                }
                            },
                            color = if (chat.id == state.chatId) {
                                MaterialTheme.colorScheme.surfaceVariant
                            } else {
                                Color.Transparent
                            },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 1.dp),
                        ) {
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 9.dp)) {
                                Text(
                                    text = chat.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = chat.messageCount.toString() +
                                        if (chat.messageCount == 1) " message" else " messages",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                NavigationDrawerItem(
                    label = { Text("Models") },
                    selected = false,
                    onClick = { scope.launch { drawerState.close(); onOpenModels() } },
                    icon = { Icon(Icons.Filled.Memory, contentDescription = null) },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                NavigationDrawerItem(
                    label = { Text("Settings") },
                    selected = false,
                    onClick = { scope.launch { drawerState.close(); onOpenSettings() } },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        },
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .heightIn(min = 72.dp)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { scope.launch { drawerState.open() } }) {
                        Icon(Icons.Filled.Menu, contentDescription = "Open navigation")
                    }
                    Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                        Text("Hydra", style = MaterialTheme.typography.titleLarge)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                modifier = Modifier.size(6.dp),
                                shape = CircleShape,
                                color = LocalSignal,
                            ) {}
                            Text(
                                text = state.modelName ?: "On-device model",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    IconButton(onClick = {
                        draft = ""
                        viewModel.startNewChat()
                    }) {
                        Icon(Icons.Filled.Create, contentDescription = "New chat")
                    }
                    Box {
                        IconButton(onClick = { overflowExpanded = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(
                            expanded = overflowExpanded,
                            onDismissRequest = { overflowExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Models") },
                                leadingIcon = { Icon(Icons.Filled.Memory, contentDescription = null) },
                                onClick = { overflowExpanded = false; onOpenModels() },
                            )
                            DropdownMenuItem(
                                text = { Text("Settings") },
                                leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                                onClick = { overflowExpanded = false; onOpenSettings() },
                            )
                            DropdownMenuItem(
                                text = { Text("New chat") },
                                leadingIcon = { Icon(Icons.Filled.Create, contentDescription = null) },
                                onClick = {
                                    overflowExpanded = false
                                    draft = ""
                                    viewModel.startNewChat()
                                },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .imePadding(),
            ) {
                state.notice?.let { notice ->
                    NoticeBar(notice, onDismiss = viewModel::dismissNotice, onOpenModels = onOpenModels)
                }

                if (state.messages.isEmpty()) {
                    EmptyChat(modifier = Modifier.weight(1f), onOpenModels = onOpenModels)
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        items(state.messages, key = { it.id }) { message ->
                            MessageLine(message)
                        }
                    }
                }

                Composer(
                    draft = draft,
                    onDraftChange = { draft = it },
                    generating = state.generating,
                    onSend = {
                        val message = draft
                        draft = ""
                        viewModel.send(message)
                    },
                    onStop = viewModel::stop,
                    actionsExpanded = composerActionsExpanded,
                    onActionsExpandedChange = { composerActionsExpanded = it },
                    onOpenModels = onOpenModels,
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier.navigationBarsPadding(),
                )
            }
        }
    }
}

@Composable
private fun MessageLine(message: ChatMessage) {
    val isUser = message.role == MessageRole.USER
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        if (isUser) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Ink2,
                modifier = Modifier.widthIn(max = 300.dp),
            ) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                )
            }
        } else {
            Column(modifier = Modifier.widthIn(max = 380.dp).padding(vertical = 4.dp)) {
                if (message.content.isEmpty() && message.status == MessageStatus.STREAMING) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.height(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                if (message.status == MessageStatus.COMPLETE) {
                    Text(
                        text = "Generated on this device",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                if (message.status == MessageStatus.STOPPED) {
                    Text("Stopped", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (message.status == MessageStatus.FAILED) {
                    Text("Failed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun Composer(
    draft: String,
    onDraftChange: (String) -> Unit,
    generating: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    actionsExpanded: Boolean,
    onActionsExpandedChange: (Boolean) -> Unit,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        color = Ink1,
        shape = RoundedCornerShape(26.dp),
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)) {
            BasicTextField(
                value = draft,
                onValueChange = onDraftChange,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp, max = 140.dp),
                enabled = !generating,
                maxLines = 5,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { innerTextField ->
                    Box {
                        if (draft.isEmpty()) {
                            Text(
                                text = "Message Hydra",
                                style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                            )
                        }
                        innerTextField()
                    }
                },
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(onClick = { onActionsExpandedChange(true) }) {
                        Icon(Icons.Filled.Add, contentDescription = "More chat actions")
                    }
                    DropdownMenu(
                        expanded = actionsExpanded,
                        onDismissRequest = { onActionsExpandedChange(false) },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Models") },
                            leadingIcon = { Icon(Icons.Filled.Memory, contentDescription = null) },
                            onClick = { onActionsExpandedChange(false); onOpenModels() },
                        )
                        DropdownMenuItem(
                            text = { Text("Settings") },
                            leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                            onClick = { onActionsExpandedChange(false); onOpenSettings() },
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Ink2,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Filled.Memory, contentDescription = null, modifier = Modifier.height(16.dp))
                        Text("Local", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Spacer(Modifier.width(10.dp))
                IconButton(
                    onClick = if (generating) onStop else onSend,
                    enabled = generating || draft.isNotBlank(),
                ) {
                    Icon(
                        imageVector = if (generating) Icons.Filled.Stop else Icons.Filled.Send,
                        contentDescription = if (generating) "Stop generation" else "Send message",
                        tint = if (generating || draft.isNotBlank()) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun NoticeBar(text: String, onDismiss: () -> Unit, onOpenModels: () -> Unit) {
    HydraCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 4.dp)) {
            androidx.compose.material3.TextButton(onClick = onOpenModels) { Text("Open Models") }
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

@Composable
private fun EmptyChat(modifier: Modifier = Modifier, onOpenModels: () -> Unit) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "A private space to think.",
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 28.sp),
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Your chats stay on this phone.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp),
        )
        Button(
            onClick = onOpenModels,
            modifier = Modifier.padding(top = 22.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Ink2,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            shape = CircleShape,
        ) {
            Text("Choose a model", style = MaterialTheme.typography.labelLarge)
        }
    }
}
