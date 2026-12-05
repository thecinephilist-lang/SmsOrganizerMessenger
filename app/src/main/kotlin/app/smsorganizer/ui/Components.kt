package app.smsorganizer.ui

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.smsorganizer.data.MessageEntity
import app.smsorganizer.domain.Category
import app.smsorganizer.notify.Clip
import app.smsorganizer.ui.theme.PersianPalette
import java.text.SimpleDateFormat
import java.util.*

/** Icons a list can use. Keys are stored in the database, so keep them stable. */
val ListIcons: Map<String, ImageVector> = linkedMapOf(
    "folder" to Icons.Outlined.Folder, "card" to Icons.Outlined.CreditCard, "key" to Icons.Outlined.Key, "receipt" to Icons.Outlined.Receipt,
    "person" to Icons.Outlined.Person, "block" to Icons.Outlined.Block, "star" to Icons.Outlined.Star, "work" to Icons.Outlined.Work,
    "home" to Icons.Outlined.Home, "cart" to Icons.Outlined.ShoppingCart, "plane" to Icons.Outlined.Flight, "health" to Icons.Outlined.Favorite,
    "school" to Icons.Outlined.School, "flag" to Icons.Outlined.Flag,
)

fun iconFor(key: String): ImageVector = ListIcons[key] ?: Icons.Outlined.Folder
fun colorFor(idx: Int) = PersianPalette[idx.coerceIn(0, PersianPalette.lastIndex)].color

fun formatTime(ts: Long, use24h: Boolean = true): String {
    val now = Calendar.getInstance(); val t = Calendar.getInstance().apply { timeInMillis = ts }
    val same = now.get(Calendar.YEAR) == t.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == t.get(Calendar.DAY_OF_YEAR)
    val pattern = if (same) (if (use24h) "HH:mm" else "h:mm a") else "d MMM"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ts))
}

/** Copies a code flagged as sensitive and clears it again after [clearSec] seconds (0 = keep it). */
fun copySensitive(ctx: Context, text: String, clearSec: Int = 30) = Clip.copyCode(ctx, text, clearSec)

@Composable
fun SectionCard(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(14.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
            content()
        }
    }
}

@Composable
fun ToggleRow(title: String, subtitle: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled) { onChange(!checked) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange, enabled = enabled)
    }
}

@Composable
fun Tag(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 8.dp, vertical = 2.dp))
}

@Composable
fun Swatches(selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        PersianPalette.forEachIndexed { i, c ->
            Box(Modifier.size(28.dp).clip(CircleShape).background(c.color).clickable { onPick(i) }
                .then(if (i == selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageRow(
    m: MessageEntity, cat: Category?, tab: TabKey, masked: Boolean, title: String, suggestedName: String?,
    previewLines: Int, compact: Boolean, use24h: Boolean, selected: Boolean, selecting: Boolean,
    onOpen: () -> Unit, onLongPress: () -> Unit, onCopy: (String) -> Unit, onAllow: () -> Unit, onAcceptSuggestion: () -> Unit,
) {
    val tint = cat?.let { colorFor(it.colorIdx) } ?: MaterialTheme.colorScheme.primary
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background
    Row(Modifier.fillMaxWidth().background(bg).combinedClickable(onClick = onOpen, onLongClick = onLongPress)
        .padding(horizontal = 12.dp, vertical = if (compact) 5.dp else 10.dp)) {
        Box(Modifier.size(if (compact) 32.dp else 40.dp).clip(CircleShape).background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            if (selected) Icon(Icons.Outlined.Check, "Selected", tint = MaterialTheme.colorScheme.onPrimary)
            else Icon(if (masked) Icons.Outlined.Lock else iconFor(cat?.iconKey ?: "folder"), contentDescription = cat?.name, tint = tint)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (m.pinned) Icon(Icons.Outlined.PushPin, "Pinned", Modifier.size(14.dp).padding(end = 2.dp), tint = MaterialTheme.colorScheme.primary)
                Text(if (masked) "Locked message" else title, fontWeight = if (m.seen) FontWeight.Normal else FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(formatTime(m.timestamp, use24h), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (masked) {
                Text("Tap to enter your PIN", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(m.body, maxLines = previewLines.coerceAtLeast(1), overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val showChips = m.otp != null || tab == TabKey.Pending || tab == TabKey.New || suggestedName != null || (tab == TabKey.Junk && m.silenced)
                if (showChips && !selecting) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    m.otp?.let { code ->
                        Button(onClick = { onCopy(code) }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)) {
                            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)); Text("Copy $code", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (tab == TabKey.Pending) Button(onClick = onAllow, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)) { Text("Allow sender", style = MaterialTheme.typography.labelMedium) }
                    if (tab == TabKey.New && cat != null) Tag(cat.name)
                    if (tab == TabKey.Junk && m.silenced) Tag("Silenced")
                    if (suggestedName != null) Tag("AI: $suggestedName? ${(m.suggestedConfidence * 100).toInt()}%", Modifier.clickable(onClick = onAcceptSuggestion))
                }
            }
        }
        if (!m.seen) Box(Modifier.padding(start = 8.dp, top = 6.dp).size(9.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
    }
}
