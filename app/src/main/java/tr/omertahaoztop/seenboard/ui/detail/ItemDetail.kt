package tr.omertahaoztop.seenboard.ui.detail

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import tr.omertahaoztop.seenboard.R
import tr.omertahaoztop.seenboard.api.Item

@Composable
fun ItemDetail(
    boxTitle: String,
    item: Item,
    canDone: Boolean,
    canMove: Boolean,
    onDone: () -> Unit,
    onMove: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(item.title, style = MaterialTheme.typography.headlineSmall)
        Text(boxTitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        item.subtitle?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        item.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (item.labels.isNotEmpty()) {
            Text(item.labels.joinToString("  ") { "#$it" }, color = MaterialTheme.colorScheme.secondary)
        }
        item.from?.let { Text(stringResource(R.string.detail_from, it)) }
        item.due?.let { Text(stringResource(R.string.detail_due, fullDue(it, locale))) }
        item.links.forEach { link -> TextButton(onClick = { open(context, link.url) }) { Text(link.label) } }
        item.url?.let { url -> TextButton(onClick = { open(context, url) }) { Text(url) } }
        if (canDone || canMove) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canDone) Button(onClick = onDone) { Text(stringResource(R.string.detail_done)) }
                if (canMove) OutlinedButton(onClick = onMove) { Text(stringResource(R.string.detail_move)) }
            }
        }
    }
}

private fun fullDue(due: String, locale: Locale): String = runCatching {
    if (due.length > 10) {
        OffsetDateTime.parse(due).atZoneSameInstant(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale))
    } else {
        LocalDate.parse(due).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    }
}.getOrDefault(due)

private val OPENABLE = setOf("http", "https", "mailto")

private fun open(context: Context, url: String) {
    val uri = Uri.parse(url)
    if (uri.scheme?.lowercase() !in OPENABLE) return
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: ActivityNotFoundException) {
    }
}
