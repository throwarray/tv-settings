package com.tvsettings.app

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.focusRequester
import android.content.ClipboardManager
import android.content.ClipData
import androidx.compose.foundation.layout.RowScope

/**
 * Settings screens as data: a list of rows built with [rows], one function per shape of row. A row that fits none of
 * them is a [RowBuilder.custom]. Each row's key is its title, so state follows a row when rows come and go.
 */
class Pick(
    val options: List<Pair<String, String>>,
    val selected: String,
    val enabled: Boolean = true,
    val focusableWhenDisabled: Boolean = true,   // a greyed-out pair is still a stop for the D-pad
    val onSelect: (String) -> Unit,
)

class RowBuilder {
    internal class Entry(val key: Any, val content: @Composable () -> Unit)

    internal val entries = ArrayList<Entry>()

    // a subtitle is a string resource, or text that is worked out (hintText)
    @Composable
    private fun subtitleOf(@StringRes res: Int?, text: String?): String? = text ?: res?.let { stringResource(it) }

    fun custom(key: Any, content: @Composable () -> Unit) {
        entries += Entry(key, content)
    }

    fun toggle(
        @StringRes title: Int,
        checked: Boolean,
        @StringRes hint: Int? = null,
        hintText: String? = null,
        enabled: Boolean = true,
        onChange: (Boolean) -> Unit,
    ) = custom(title) {
        ToggleRow(label = stringResource(title), checked = checked, subtitle = subtitleOf(hint, hintText), enabled = enabled, onCheckedChange = onChange)
    }

    fun choice(
        @StringRes label: Int,
        options: List<Pair<String, String>>,
        selected: String,
        @StringRes hint: Int? = null,
        enabled: Boolean = true,
        focusDown: FocusRequester? = null,
        onSelect: (String) -> Unit,
    ) = custom(label) {
        DropdownRow(label = stringResource(label), options = options, selectedId = selected, subtitle = subtitleOf(hint, null), enabled = enabled, focusDown = focusDown, onSelect = onSelect)
    }

    fun action(
        @StringRes label: Int,
        icon: ImageVector,
        @StringRes hint: Int? = null,
        hintText: String? = null,
        enabled: Boolean = true,
        busy: Boolean = false,
        focusRequester: FocusRequester? = null,
        onClick: () -> Unit,
    ) = custom(label) {
        ActionRow(label = stringResource(label), icon = icon, enabled = enabled, subtitle = subtitleOf(hint, hintText), busy = busy, focusRequester = focusRequester, onClick = onClick)
    }

    fun field(
        @StringRes label: Int,
        value: String,
        @StringRes hint: Int? = null,
        enabled: Boolean = true,
        focusRequester: FocusRequester? = null,
        focusDown: FocusRequester? = null,
        onCommit: (String) -> Unit,
    ) = custom(label) {
        TextFieldRow(
            label = stringResource(label), value = value, enabled = enabled, subtitle = subtitleOf(hint, null),
            focusRequester = focusRequester, focusDown = focusDown, onCommit = onCommit,
        )
    }

    // a caption with two dropdowns on one line (an app and its activity)
    fun pair(@StringRes caption: Int, first: Pick, second: Pick, focusRequester: FocusRequester? = null) = custom(caption) {
        PairRow(stringResource(caption)) {
            PickDropdown(first, focusRequester)
            PickDropdown(second)
        }
    }

    // Latitude and longitude on one row, each an input of its own
    fun coords(
        @StringRes caption: Int, latValue: String, lonValue: String, enabled: Boolean,
        latFocus: FocusRequester?, lonFocus: FocusRequester?,
        onLat: (String) -> Unit, onLon: (String) -> Unit,
    ) = custom(caption) {
        PairRow(stringResource(caption)) {
            InlineField(
                value = latValue, enabled = enabled, placeholder = "lat", modifier = Modifier.width(104.dp),
                focusRequester = latFocus, focusDown = lonFocus, onCommit = onLat,
            )
            Spacer(modifier = Modifier.width(6.dp))
            InlineField(
                value = lonValue, enabled = enabled, placeholder = "lon", modifier = Modifier.width(104.dp),
                focusRequester = lonFocus, onCommit = onLon,
            )
        }
    }

    // An action with a copy button beside it, on one row; the action's subtitle is what the button copies
    fun pickAndCopy(@StringRes label: Int, subtitle: String, value: String, focusRequester: FocusRequester?, onClick: () -> Unit) =
        custom(label) { PickCopyRow(stringResource(label), subtitle, value, focusRequester, onClick) }

    fun info(label: String, value: String) = custom("info:$label") { InfoRow(label, value) }

    // An info row that takes focus, so the value can be highlighted
    fun focusInfo(label: String, value: String) = custom("focusinfo:$label") { FocusInfoRow(label, value) }

    fun copyable(@StringRes label: Int, value: String) = custom(label) { CopyRow(stringResource(label), value) }

    fun note(text: String) = custom("note:$text") {
        Text(text, color = Oled.textSecondary, fontSize = 10.sp, lineHeight = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
    }

}

@Composable
private fun PickDropdown(p: Pick, focusRequester: FocusRequester? = null) {
    // Focus doesn't depend on the switch: a pair that is off stays a stop, dimmed, and ignores selections
    DropdownRow(
        label = null, options = p.options, selectedId = p.selected, enabled = true,
        focusableWhenDisabled = true,
        focusRequester = focusRequester,
        modifier = Modifier.alpha(if (p.enabled) 1f else 0.5f),
        onSelect = { if (p.enabled) p.onSelect(it) },
    )
}

/** Draws the rows [build] describes, [level] steps in from the section header (a subsection's rows are one deeper). */
@Composable
fun ColumnScope.rows(level: Int = 1, build: RowBuilder.() -> Unit) {
    RowBuilder().apply(build).entries.forEach { entry ->
        key(entry.key) {
            Box(modifier = Modifier.padding(start = (12 * level).dp)) { entry.content() }
        }
    }
}

/** The same rows in a lazy list: one keyed item per row. [group] keeps the keys unique across the whole list. */
fun LazyListScope.lazyRows(group: String, level: Int = 1, build: RowBuilder.() -> Unit) {
    RowBuilder().apply(build).entries.forEach { entry ->
        item(key = "$group:${entry.key}") {
            Box(modifier = Modifier.padding(start = (12 * level).dp)) { entry.content() }
        }
    }
}


@Composable
private fun FocusInfoRow(label: String, value: String) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 3.dp)
            .focusable(interactionSource = interaction)
            .focusFrame(focused, RoundedCornerShape(8.dp))
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, color = Oled.textPrimary, fontSize = 12.sp, lineHeight = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = Oled.textSecondary, fontSize = 11.sp, lineHeight = 13.sp)
    }
}

@Composable
private fun PickCopyRow(label: String, subtitle: String, value: String, focusRequester: FocusRequester?, onClick: () -> Unit) {
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .focusFrame(focused, RoundedCornerShape(8.dp))
                .focusable(interactionSource = interaction)
                .keyDownClick { onClick() }
                .clickable(interactionSource = interaction, indication = null) { onClick() }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Default.LocationOn, contentDescription = null, tint = Oled.textPrimary, modifier = Modifier.size(20.dp))
            Column {
                Text(label, color = Oled.textPrimary, fontSize = 12.sp, lineHeight = 14.sp)
                Text(subtitle, color = Oled.textSecondary, fontSize = 10.sp, lineHeight = 12.sp)
            }
        }
        CopyButton {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, value))
            context.toast(context.getString(R.string.copied))
        }
    }
}
