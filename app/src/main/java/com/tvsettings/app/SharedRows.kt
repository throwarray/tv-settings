package com.tvsettings.app

import androidx.annotation.StringRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.RowScope

// ---------- Shared rows and buttons ----------

@Composable
fun EmptyNote(text: String) {
    Text(text, color = Oled.textSecondary, fontSize = 10.sp, modifier = Modifier.padding(8.dp))
}

// A soft pulse for a button that is working
@Composable
fun busyPulse(): Float {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "busy")
    return transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(600),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "busy",
    ).value
}

@Composable
fun ActionRow(label: String, icon: ImageVector, enabled: Boolean = true, subtitle: String? = null, busy: Boolean = false, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pulse = busyPulse()
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .background(if (focused) Oled.rowFocused else Color.Transparent, shape)
            .alpha(if (busy) pulse else 1f)
            .then(if (focused) Modifier.border(2.dp, Oled.focusBorder, shape) else Modifier)
            .keyDownClick(enabled) { onClick() }
            .clickable(enabled = enabled, interactionSource = interaction, indication = null) { onClick() }
            .padding(horizontal = 10.dp, vertical = 3.dp)
            .alpha(if (enabled) 1f else 0.5f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(label, color = Oled.textPrimary, fontSize = 12.sp, lineHeight = 14.sp)
            if (subtitle != null) {
                Text(subtitle, color = Oled.textSecondary, fontSize = 10.sp, lineHeight = 12.sp)
            }
        }
        Box(
            modifier = Modifier.size(width = 52.dp, height = 32.dp).background(Oled.row, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = Oled.textPrimary, modifier = Modifier.size(12.dp))
        }
    }
}

class QuickAction(val label: String, val icon: ImageVector, val enabled: Boolean = true, val onClick: () -> Unit)

/** Actions side by side, each with its icon over its label. */
// focusRestorer is still experimental in Compose UI
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun QuickActionRow(actions: List<QuickAction>) {
    val requesters = remember(actions.size) { List(actions.size) { FocusRequester() } }
    // coming in from above lands on the second action, as Actions always has; the first enabled one if that is disabled
    val entry = if (actions.getOrNull(1)?.enabled == true) 1 else actions.indexOfFirst { it.enabled }.coerceAtLeast(0)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 3.dp)
            .focusRestorer { requesters.getOrElse(entry) { FocusRequester.Default } },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        actions.forEachIndexed { index, action ->
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val shape = RoundedCornerShape(8.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(requesters[index])
                    .background(Oled.row, shape)
                    .focusFrame(focused, shape)
                    .keyDownClick(action.enabled) { action.onClick() }
                    .clickable(enabled = action.enabled, interactionSource = interaction, indication = null) { action.onClick() }
                    .padding(horizontal = 4.dp, vertical = 6.dp)
                    .alpha(if (action.enabled) 1f else 0.5f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(imageVector = action.icon, contentDescription = null, tint = Oled.textPrimary, modifier = Modifier.size(20.dp))
                Text(
                    action.label, color = Oled.textPrimary, fontSize = 9.sp, lineHeight = 11.sp,
                    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun ToggleRow(
    label: String,
    checked: Boolean,
    subtitle: String? = null,
    enabled: Boolean = true,
    focusableWhenDisabled: Boolean = false,
    focusDown: FocusRequester? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusFrame(focused, shape)
            .then(if (!enabled && focusableWhenDisabled) Modifier.focusable(interactionSource = interaction) else Modifier)
            .keyDownClick(enabled) { onCheckedChange(!checked) }
            .then(if (focusDown != null) Modifier.focusProperties { down = focusDown } else Modifier)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interaction,
                indication = null,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 10.dp, vertical = 3.dp)
            .alpha(if (enabled) 1f else 0.5f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f, fill = false).widthIn(max = Dimens.textMaxWidth).padding(end = 8.dp)) {
            Text(label, color = Oled.textPrimary, fontSize = 12.sp, lineHeight = 14.sp)
            if (subtitle != null) {
                Text(subtitle, color = Oled.textSecondary, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        CompactSwitch(checked)
    }
}

@Composable
fun CompactSwitch(checked: Boolean) {
    Box(
        modifier = Modifier
            .size(width = 32.dp, height = 18.dp)
            .background(if (checked) Oled.textPrimary else Oled.switchTrackOff, CircleShape)
            .then(if (checked) Modifier else Modifier.border(1.dp, Oled.switchTrackOff, CircleShape))
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(Modifier.size(12.dp).background(if (checked) Oled.background else Oled.textSecondary, CircleShape))
    }
}

@Composable
fun MenuOption(text: String, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(6.dp)
    DropdownMenuItem(
        text = { Text(text, color = Oled.textPrimary, fontSize = 12.sp) },
        onClick = onClick,
        modifier = Modifier
            .padding(horizontal = 4.dp, vertical = 1.dp)
            .focusFrame(focused, shape, if (selected) Oled.selected else Color.Transparent)
            .keyDownClick { onClick() },
        interactionSource = interaction,
    )
}

@Composable
fun DropdownRow(
    label: String?,
    options: List<Pair<String, String>>,
    selectedId: String,
    subtitle: String? = null,
    enabled: Boolean = true,
    focusDown: FocusRequester? = null,
    modifier: Modifier = Modifier,
    focusableWhenDisabled: Boolean = false,
    focusRequester: FocusRequester? = null,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)
    val valueText = options.firstOrNull { it.first == selectedId }?.second ?: selectedId

    Box(modifier = if (label == null) modifier else modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .then(if (label != null) Modifier.fillMaxWidth() else Modifier)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .focusFrame(focused, shape)
                .then(if (focusDown != null) Modifier.focusProperties { down = focusDown } else Modifier)
                .then(if (!enabled && focusableWhenDisabled) Modifier.focusable(interactionSource = interaction) else Modifier)
                .keyDownClick(enabled) { expanded = true }
                .clickable(enabled = enabled, interactionSource = interaction, indication = null) { expanded = true }
                .padding(horizontal = if (label == null) 0.dp else 10.dp, vertical = if (label == null) 0.dp else 3.dp)
                .alpha(if (enabled) 1f else 0.5f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (label != null) {
                Column(modifier = Modifier.weight(1f, fill = false).widthIn(max = Dimens.textMaxWidth).padding(end = 8.dp)) {
                    Text(label, color = Oled.textPrimary, fontSize = 12.sp, lineHeight = 14.sp)
                    if (subtitle != null) {
                        Text(subtitle, color = Oled.textSecondary, fontSize = 10.sp, lineHeight = 12.sp)
                    }
                }
            }
            Box(
                modifier = Modifier
                    .width(132.dp)
                    .background(Oled.row, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        valueText, color = Oled.textPrimary, fontSize = 11.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    Text("▾", color = Oled.textPrimary, fontSize = 11.sp)
                }
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.border(1.dp, Oled.rowFocused, RoundedCornerShape(4.dp))
        ) {
            options.forEach { (id, text) ->
                MenuOption(text, selected = id == selectedId) {
                    expanded = false
                    onSelect(id)
                }
            }
        }
    }
}

@Composable
fun CompactDropdown(
    options: List<Pair<String, String>>,
    selectedId: String,
    modifier: Modifier = Modifier,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)
    val valueText = options.firstOrNull { it.first == selectedId }?.second ?: selectedId

    Box(
        modifier = modifier
            .height(32.dp)
            .focusFrame(focused, shape, Oled.row)
            .keyDownClick { expanded = true }
            .clickable(interactionSource = interaction, indication = null) { expanded = true }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text("$valueText ▾", color = Oled.textPrimary, fontSize = 11.sp, maxLines = 1)
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.border(1.dp, Oled.rowFocused, RoundedCornerShape(4.dp))
        ) {
            options.forEach { (id, text) ->
                MenuOption(text, selected = id == selectedId) {
                    expanded = false
                    onSelect(id)
                }
            }
        }
    }
}

/** Fixed size so neighbouring buttons always match. */
@Composable
fun CompactIconButton(
    icon: ImageVector,
    description: String,
    container: Color = Oled.row,
    tint: Color = Oled.textPrimary,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .size(32.dp)
            .focusFrame(focused, shape, container)
            .keyDownClick { onClick() }
            .clickable(interactionSource = interaction, indication = null) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = description, tint = tint, modifier = Modifier.size(16.dp))
    }
}

/** Authorise if Shizuku runs but isn't authorised, else open the Shizuku app. */
@Composable
fun ShizukuStatusButton(state: ShizukuManager.State, onClick: () -> Unit) {
    val icon: ImageVector
    val container: Color
    val tint: Color
    val description: String
    when (state) {
        ShizukuManager.State.READY -> {
            icon = Icons.Default.CheckCircle
            container = Oled.row
            tint = Oled.okGreen
            description = "Shizuku connected. Tap to open Shizuku"
        }
        ShizukuManager.State.CONNECTING -> {
            icon = Icons.Default.Info
            container = Oled.row
            tint = Oled.textTertiary
            description = "Shizuku connecting"
        }
        ShizukuManager.State.NEEDS_PERMISSION -> {
            icon = Icons.Default.Lock
            container = Oled.row
            tint = Color(0xFFFFC27A)
            description = "Shizuku needs permission. Tap to authorize"
        }
        ShizukuManager.State.NOT_RUNNING -> {
            icon = Icons.Default.Warning
            container = Oled.row
            tint = Color(0xFFFFC27A)
            description = "Shizuku not running. Tap to open Shizuku"
        }
    }
    CompactIconButton(icon, description, container, tint, onClick = onClick)
}

@Composable
fun CompactTextButton(label: String, description: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .size(32.dp)
            .focusFrame(focused, shape, Oled.row)
            .keyDownClick { onClick() }
            .clickable(interactionSource = interaction, indication = null) { onClick() }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Oled.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

// MemAvailable from /proc/meminfo, in kB (0 if it can't be read)
fun memAvailableKb(): Long =
    Regex("""MemAvailable:\s+(\d+)""").find(Shell.meminfo().output)?.groupValues?.get(1)?.toLongOrNull() ?: 0L

@Composable
fun UserTag(color: Color, compact: Boolean = false) {
    Box(
        modifier = Modifier
            .width(40.dp)
            .background(color.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
            .padding(horizontal = 2.dp, vertical = 0.dp)
    ) {
        Text(stringResource(R.string.user), color = Oled.textPrimary, fontWeight = FontWeight.Normal, fontSize = if (compact) 9.sp else 8.sp, lineHeight = if (compact) 10.sp else TextUnit.Unspecified, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun SystemTag(color: Color, compact: Boolean = false) {
    Box(
        modifier = Modifier
            .width(40.dp)
            .background(color.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
            .padding(horizontal = 2.dp, vertical = 0.dp)
    ) {
        Text(stringResource(R.string.system), color = Oled.textPrimary, fontWeight = FontWeight.Normal, fontSize = if (compact) 9.sp else 8.sp, lineHeight = if (compact) 10.sp else TextUnit.Unspecified, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.fillMaxWidth())
    }
}

// Scroll thumb over the app list; hidden when everything fits.
fun DrawScope.drawListThumb(state: LazyListState) {
    val info = state.layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo.size
    if (total <= visible || visible == 0) return
    val thumbH = maxOf(24.dp.toPx(), size.height * visible / total)
    val fraction = state.firstVisibleItemIndex.toFloat() / (total - visible)
    drawRoundRect(
        color = Oled.thumb,
        topLeft = Offset(size.width - 4.dp.toPx(), (size.height - thumbH) * fraction),
        size = Size(3.dp.toPx(), thumbH),
        cornerRadius = CornerRadius(2.dp.toPx())
    )
}

// One-line label and value for the info section
@Composable
fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Oled.textSecondary, fontSize = 10.sp, modifier = Modifier.width(96.dp))
        Text(value, color = Oled.textPrimary, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

// The manifest in a flyout: groups of five lines, so the text scrolls a few lines at a time
@Composable
fun ManifestFlyout(text: String, onDismiss: () -> Unit) {
    val lines: List<String> = remember(text) { text.lines() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.manifest), color = Oled.textPrimary) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                lines.chunked(5).forEach { chunk -> TextChunk(chunk, onClick = {}) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = Oled.textPrimary) } },
        containerColor = Oled.card,
    )
}

// Lines of text as one focusable unit: clicking or OK folds it
@Composable
fun TextChunk(lines: List<String>, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (focused) Oled.rowFocused else Color.Transparent, RoundedCornerShape(6.dp))
            .focusable(interactionSource = interaction)
            .keyDownClick { onClick() }
            .clickable(interactionSource = interaction, indication = null) { onClick() }
            .padding(horizontal = 10.dp, vertical = 2.dp),
    ) {
        lines.forEach { Text(it, color = Oled.textPrimary, fontSize = 10.sp, lineHeight = 12.sp) }
    }
}

// Five rows as one focusable unit: the details scroll a few lines at a time inside the viewport
@Composable
fun StatChunk(rows: List<Pair<String, String>>, onClick: () -> Unit = {}) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (focused) Oled.rowFocused else Color.Transparent, RoundedCornerShape(6.dp))
            .focusable(interactionSource = interaction)
            .keyDownClick { onClick() }
            .clickable(interactionSource = interaction, indication = null) { onClick() }
            .padding(vertical = 2.dp),
    ) {
        rows.forEach { (label, value) -> StatRow(label, value) }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    extra: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = Oled.textPrimary) },
        text = {
            Column {
                Text(text, color = Oled.textSecondary)
                extra?.invoke()
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel, color = Oled.textPrimary) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = Oled.textPrimary) } },
        containerColor = Oled.card,
    )
}

@Composable
fun TextDialog(title: String, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = Oled.textPrimary) },
        text = { ScrollableText(text, 360.dp) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = Oled.textPrimary) } },
        containerColor = Oled.card,
    )
}

// A permission backed by an AppOp: toggles the op through Shizuku, or opens its Settings page without Shizuku.
@Composable
fun AppOpPermRow(app: AppRecord, perm: PermissionEntry, scope: CoroutineScope, shizukuReady: Boolean) {
    val context = LocalContext.current
    val op = AppInspector.opForPermission(perm.name)
    val mode = if (shizukuReady) {
        app.appOps.firstOrNull { it.op == op }?.mode ?: "default"
    } else {
        AppInspector.appOpMode(context, app.packageName, perm.name)
            ?: app.appOps.firstOrNull { it.op == op }?.mode
            ?: "default"
    }
    val granted = when (mode) {
        "allow" -> true
        "ignore", "deny" -> false
        else -> perm.granted
    }
    ToggleRow(perm.label, granted, subtitle = perm.description, enabled = true) { want ->
        if (shizukuReady) {
            scope.launch {
                // this app's own app-ops restart it: they are not changed from here
                val ok = app.packageName != context.packageName && onIo { Shell.appOpsSet(app.packageName, op, if (want) "allow" else "ignore").ok }
                if (!ok) context.toast("Couldn't change ${perm.label}")
                val fresh = onIo { AppInspector.loadAppOps(context.packageManager, app.packageName) }
                app.appOps.clear()
                app.appOps.addAll(fresh)
            }
        } else {
            AppSettingsLinks.open(context, app.packageName, perm.name)
        }
    }
}

// A permission the user can't change: name and description full width, state at the right edge.
@Composable
fun FixedPermRow(perm: PermissionEntry) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (focused) Oled.rowFocused else Color.Transparent, RoundedCornerShape(8.dp))
            .focusable(interactionSource = interaction)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(perm.label, color = Oled.textPrimary, fontSize = 12.sp, lineHeight = 14.sp)
            perm.description?.let { Text(it, color = Oled.textSecondary, fontSize = 10.sp, lineHeight = 12.sp) }
        }
        Text(if (perm.granted) "granted" else "not granted", color = Oled.textSecondary, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
fun DebloatNote(info: Debloat.Info) {
    val label = stringResource(
        when (info.tone) {
            Debloat.Tone.RECOMMENDED -> R.string.tone_recommended
            Debloat.Tone.KEEP -> R.string.tone_keep
            Debloat.Tone.PROTECTED -> R.string.tone_protected
            Debloat.Tone.ADVANCED -> R.string.tone_advanced
            Debloat.Tone.UNSAFE -> R.string.tone_unsafe
        }
    )
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) {
        Text(label, color = Debloat.toneColor(info.tone), fontSize = 12.sp, lineHeight = 14.sp)
        info.note?.let { Text(it, color = Oled.textSecondary, fontSize = 10.sp, lineHeight = 12.sp) }
    }
}

// The bolt: focus highlight like the other buttons, white like the other icons
@Composable
fun BoostButton(enabled: Boolean, busy: Boolean = false, onClick: () -> Unit) {
    val pulse = busyPulse()
    CompactIconButton(
        AppIcons.Bolt,
        stringResource(R.string.boost_action),
        modifier = Modifier.alpha(if (busy) pulse else if (enabled) 1f else 0.5f),
    ) { if (enabled) onClick() }
}

// Long text in a dialog: a plain scrolling column of focusable paragraphs (no lazy list inside the dialog)
@Composable
fun ScrollableText(text: String, maxHeight: Dp) {
    val paragraphs = remember(text) { text.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() } }
    Column(modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight).verticalScroll(rememberScrollState())) {
        paragraphs.forEach { paragraph ->
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            Text(
                paragraph,
                color = Oled.textSecondary, fontSize = 11.sp, lineHeight = 14.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (focused) Oled.rowFocused else Color.Transparent)
                    .focusable(interactionSource = interaction)
                    .padding(vertical = 2.dp),
            )
        }
    }
}

/** A link in one line: its name, then its description. Compact, for long lists. */
@Composable
fun CompactLink(name: String, description: String, icon: ImageVector? = null, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (focused) Oled.rowFocused else Color.Transparent, RoundedCornerShape(6.dp))
            .focusable(interactionSource = interaction)
            .keyDownClick { onClick() }
            .clickable(interactionSource = interaction, indication = null) { onClick() }
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, color = Oled.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Spacer(modifier = Modifier.width(8.dp))
        Text(description, color = Oled.textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (icon != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(icon, contentDescription = null, tint = Oled.textSecondary, modifier = Modifier.size(12.dp))
        }
    }
}

// A caption and inline controls on one row: "Launch: [ ] [ ]"
@Composable
fun PairRow(caption: String, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(caption, color = Oled.textPrimary, fontSize = 12.sp, lineHeight = 14.sp, modifier = Modifier.padding(end = 10.dp))
        Spacer(modifier = Modifier.weight(1f))
        content()
    }
}
