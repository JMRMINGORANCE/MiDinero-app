package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.AppIcons

/** Hoja alta con el título fijo; [content] ocupa lo que queda y se desplaza. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TallSheet(title: String, onDismiss: () -> Unit, action: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    AppSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.9f).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 22.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f).asHeading())
                action()
            }
            content()
        }
    }
}

/** Hoja con una lista larga de teselas ([grouped]) y, encima, lo que se quede fijo: una explicación o un buscador. */
@Composable
internal fun ListSheet(title: String, onDismiss: () -> Unit, action: @Composable () -> Unit = {}, top: @Composable ColumnScope.() -> Unit = {}, content: LazyListScope.() -> Unit) =
    TallSheet(title, onDismiss, action) {
        top()
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp), content = content)
    }

/** Buscador de una hoja. */
@Composable
internal fun SheetSearch(query: String, placeholder: String, onChange: (String) -> Unit) = AppField(
    value = query,
    onValueChange = onChange,
    placeholder = { Text(placeholder) },
    leadingIcon = { Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(21.dp)) },
    trailingIcon = if (query.isEmpty()) null else ({
        IconButton(onClick = { onChange("") }) { Icon(AppIcons.Close, contentDescription = tr("Borrar búsqueda", "Clear search"), modifier = Modifier.size(18.dp)) }
    }),
    singleLine = true,
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp),
)

/** Título de un grupo de teselas dentro de una hoja. */
@Composable
internal fun SheetGroupTitle(text: String, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 22.dp, end = 10.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).asHeading())
        action()
    }
}

/** Explicación o aviso de lista vacía, alineado con las teselas de una hoja. */
@Composable
internal fun SheetText(text: String) = Text(
    text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
)
