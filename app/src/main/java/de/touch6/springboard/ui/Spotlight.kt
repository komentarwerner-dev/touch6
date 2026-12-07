package de.touch6.springboard.ui

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import de.touch6.springboard.AppEntry
import de.touch6.springboard.LauncherState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Suchseite links neben der ersten Homescreen-Seite: Apps und Kontakte. */
@Composable
fun SpotlightPage(state: LauncherState, appsByKey: Map<String, AppEntry>) {
    val ctx = LocalContext.current
    val view = LocalView.current
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    val apps = remember(q, appsByKey) {
        if (q.isEmpty()) emptyList()
        else appsByKey.values.filter { state.labelOf(it).contains(q, true) || it.label.contains(q, true) }
            .sortedBy { if (state.labelOf(it).startsWith(q, true)) 0 else 1 }.take(12)
    }
    val contactsAllowed = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    val contacts by produceState(emptyList<Pair<Long, String>>(), q) {
        if (q.length < 2 || !contactsAllowed) { value = emptyList(); return@produceState }
        delay(150)
        value = withContext(Dispatchers.IO) {
            runCatching {
                val out = mutableListOf<Pair<Long, String>>()
                ctx.contentResolver.query(
                    Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(q)),
                    arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY), null, null, null,
                )?.use { c -> while (c.moveToNext() && out.size < 8) out += c.getLong(0) to (c.getString(1) ?: "") }
                out
            }.getOrDefault(emptyList())
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))) {
        // Suchleiste
        Box(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFFB7BEC7), Color(0xFF8E97A3))))
                .padding(8.dp)
        ) {
            BasicTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                textStyle = TextStyle(Color.Black, 17.sp),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color.White)
                    .border(1.dp, Color(0xFF6E7784), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 7.dp),
                decorationBox = { inner ->
                    if (query.isEmpty()) BasicText("🔍  iPod durchsuchen", style = TextStyle(Color(0xFF9A9A9A), 17.sp))
                    inner()
                },
            )
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (apps.isNotEmpty()) Section("Apps")
            apps.forEach { app ->
                ResultRow(state.labelOf(app), "App", icon = { IconOf(app, state) }) {
                    launchApp(ctx, view, app, Rect.Zero)
                }
            }
            if (contacts.isNotEmpty()) Section("Kontakte")
            contacts.forEach { (id, name) ->
                ResultRow(name, "Kontakt", icon = null) {
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
            if (q.isNotEmpty()) {
                Section("Mehr")
                ResultRow("Im Web suchen: „$q“", "Browser", icon = null) {
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure {
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(q)))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconOf(app: AppEntry, state: LauncherState) {
    rememberIcon(app, state)?.let { Image(it, null, Modifier.size(34.dp)) }
}

@Composable
private fun Section(title: String) {
    BasicText(title, Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.35f)).padding(horizontal = 12.dp, vertical = 4.dp),
        style = TextStyle(Color(0xFFCCCCCC), 13.sp, FontWeight.Bold))
}

@Composable
private fun ResultRow(title: String, kind: String, icon: (@Composable () -> Unit)?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(52.dp).clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(40.dp)) { icon?.invoke() }
        Column(Modifier.weight(1f)) {
            BasicText(title, style = TextStyle(Color.White, 17.sp, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(kind, style = TextStyle(Color(0xFFAAAAAA), 12.sp))
        }
        Spacer(Modifier.width(4.dp))
    }
}
