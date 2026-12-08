package com.tvsettings.app

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

// A section of the plain scrolling column (Advanced): its header, and its content while expanded.
// [indented] puts the header one level in, for a subsection.
@Composable
fun ColumnScope.section(
    @StringRes title: Int,
    expanded: Boolean,
    indented: Boolean = false,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val header: @Composable () -> Unit = { SectionHeader(stringResource(title), expanded, onToggle = onToggle) }
    if (indented) Box(modifier = Modifier.padding(start = 12.dp)) { header() } else header()
    // a subsection's contents sit in too, not just its header
    if (expanded) {
        if (indented) Column(modifier = Modifier.padding(start = 12.dp)) { content() } else content()
    }
}

// Lazy lists (the app pane, the about screen): an item indented under its header, and the same for each element of a list
fun LazyListScope.indentedItem(content: @Composable () -> Unit) {
    item { Box(modifier = Modifier.padding(start = 12.dp)) { content() } }
}

fun <T> LazyListScope.indentedItems(list: List<T>, key: ((T) -> Any)? = null, content: @Composable (T) -> Unit) {
    items(list, key = key) { element -> Box(modifier = Modifier.padding(start = 12.dp)) { content(element) } }
}
