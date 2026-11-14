package tr.omertahaoztop.focusdeck.ui.board

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.ZonedDateTime
import tr.omertahaoztop.focusdeck.api.Item
import tr.omertahaoztop.focusdeck.board.shortDue

@Composable
fun ItemRow(item: Item, now: ZonedDateTime, modifier: Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val second = item.subtitle ?: item.due?.let { runCatching { shortDue(it, now, locale) }.getOrDefault(it) }
    val color = if (item.overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            if (item.overdue) "! ${item.title}" else item.title,
            color = color,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyLarge,
        )
        if (second != null) {
            Text(
                second,
                color = if (item.overdue) color else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
