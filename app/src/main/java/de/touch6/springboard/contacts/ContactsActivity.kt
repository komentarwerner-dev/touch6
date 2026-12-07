package de.touch6.springboard.contacts

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import de.touch6.springboard.LauncherState
import de.touch6.springboard.settings.Divider
import de.touch6.springboard.settings.Group
import de.touch6.springboard.settings.NavBar
import de.touch6.springboard.settings.SettingsBlue
import de.touch6.springboard.settings.rememberPinstripe
import de.touch6.springboard.ui.StatusBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ContactsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(de.touch6.springboard.ui.barsToHide(window.context))
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val state = LauncherState.get(this)
        setContent { de.touch6.springboard.ui.ClassicFrame(state) { ContactsApp(state) } }
    }
}

data class Contact(val id: Long, val name: String, val photo: Uri?)
data class Entry(val kind: String, val label: String, val value: String)

private fun loadContacts(ctx: Context): List<Contact> {
    val out = mutableListOf<Contact>()
    ctx.contentResolver.query(
        ContactsContract.Contacts.CONTENT_URI,
        arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY, ContactsContract.Contacts.PHOTO_THUMBNAIL_URI),
        null, null, ContactsContract.Contacts.SORT_KEY_PRIMARY,
    )?.use { c ->
        while (c.moveToNext()) {
            val name = c.getString(1) ?: continue
            out += Contact(c.getLong(0), name, c.getString(2)?.let(Uri::parse))
        }
    }
    return out
}

private fun loadDetails(ctx: Context, id: Long): List<Entry> {
    val out = mutableListOf<Entry>()
    val res = ctx.resources
    ctx.contentResolver.query(
        ContactsContract.Data.CONTENT_URI,
        arrayOf(ContactsContract.Data.MIMETYPE, ContactsContract.Data.DATA1, ContactsContract.Data.DATA2, ContactsContract.Data.DATA3),
        "${ContactsContract.Data.CONTACT_ID} = ?", arrayOf(id.toString()), null,
    )?.use { c ->
        while (c.moveToNext()) {
            val mime = c.getString(0); val v = c.getString(1) ?: continue
            val type = c.getInt(2); val custom = c.getString(3)
            when (mime) {
                ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> out += Entry("phone",
                    ContactsContract.CommonDataKinds.Phone.getTypeLabel(res, type, custom).toString().lowercase(), v)
                ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE -> out += Entry("email",
                    ContactsContract.CommonDataKinds.Email.getTypeLabel(res, type, custom).toString().lowercase(), v)
                ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE -> out += Entry("address",
                    ContactsContract.CommonDataKinds.StructuredPostal.getTypeLabel(res, type, custom).toString().lowercase(), v)
                ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE -> if (type == ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY)
                    out += Entry("birthday", "Geburtstag", v)
                ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE -> if (v.isNotBlank()) out += Entry("note", "Notizen", v)
            }
        }
    }
    return out.distinctBy { it.kind + it.value }
}

private fun letter(name: String): String {
    val ch = name.trim().firstOrNull()?.uppercaseChar() ?: '#'
    return when {
        ch in 'A'..'Z' -> ch.toString(); ch == 'Ä' -> "A"; ch == 'Ö' -> "O"; ch == 'Ü' -> "U"; else -> "#"
    }
}

@Composable
private fun rememberPhoto(ctx: Context, uri: Uri?): ImageBitmap? {
    val img by produceState<ImageBitmap?>(null, uri) {
        if (uri != null) value = withContext(Dispatchers.IO) {
            runCatching { ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
        }
    }
    return img
}

@Composable
private fun ContactsApp(state: LauncherState) {
    val ctx = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.READ_CONTACTS) }
    var reload by remember { mutableIntStateOf(0) }
    val contacts by produceState(emptyList<Contact>(), granted, reload) {
        if (granted) value = withContext(Dispatchers.IO) { loadContacts(ctx) }
    }
    var open by remember { mutableStateOf<Contact?>(null) }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        StatusBar(showPercent = state.batteryPercent)
        val c = open
        if (c != null) {
            BackHandler { open = null; reload++ }
            NavBar("Info", back = "Kontakte", onBack = { open = null; reload++ })
            ContactCard(c)
        } else {
            ContactList(contacts, granted, onAsk = { ask.launch(Manifest.permission.READ_CONTACTS) }, onOpen = { open = it }) {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)) }
                reload++
            }
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars.union(WindowInsets.ime)))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.ContactList(
    contacts: List<Contact>,
    granted: Boolean,
    onAsk: () -> Unit,
    onOpen: (Contact) -> Unit,
    onAdd: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(contacts, query) {
        if (query.isBlank()) contacts else contacts.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }
    val groups = remember(filtered) { filtered.groupBy { letter(it.name) } }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // Position jedes Buchstabens in der Liste (Kopfzeile + Einträge)
    val letterIndex = remember(groups) {
        var i = 1
        groups.map { (l, list) -> (l to i).also { i += list.size + 1 } }.toMap()
    }

    // Titelleiste mit "+"
    Box {
        NavBar("Alle Kontakte", back = null, onBack = {})
        Box(
            Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).height(30.dp).clip(RoundedCornerShape(5.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF93A6C0), Color(0xFF4D6589))))
                .border(1.dp, Color(0xFF34445C), RoundedCornerShape(5.dp))
                .clickable(onClick = onAdd).padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) { BasicText("+", style = TextStyle(Color.White, 20.sp, FontWeight.Bold)) }
    }

    if (!granted) {
        BasicText("Zum Anzeigen deiner Kontakte braucht die App Zugriff.",
            Modifier.weight(1f).fillMaxWidth().background(Color.White).clickable(onClick = onAsk).padding(30.dp),
            style = TextStyle(Color(0xFF6A6A6A), 16.sp, textAlign = TextAlign.Center))
        return
    }

    Row(Modifier.weight(1f).fillMaxWidth().background(Color.White)) {
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxHeight()) {
            item {
                // graue Suchleiste
                Box(
                    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFFCDD3DA), Color(0xFFADB5BF))))
                        .padding(7.dp)
                ) {
                    BasicTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        textStyle = TextStyle(Color.Black, 16.sp),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color.White)
                            .border(1.dp, Color(0xFF8C939C), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp),
                        decorationBox = { inner ->
                            if (query.isEmpty()) BasicText("🔍  Suchen", style = TextStyle(Color(0xFF9A9A9A), 16.sp))
                            inner()
                        },
                    )
                }
            }
            groups.forEach { (l, list) ->
                stickyHeader {
                    Box(
                        Modifier.fillMaxWidth().height(23.dp)
                            .background(Brush.verticalGradient(listOf(Color(0xFFA5B1BA), Color(0xFFB9C3CA))))
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicText(l, style = TextStyle(Color.White, 17.sp, FontWeight.Bold, shadow = Shadow(Color.Black.copy(0.4f), Offset(0f, 2f), 0f)))
                    }
                }
                items(list, key = { it.id }) { c ->
                    // Nachname fett, wie beim Original
                    val parts = c.name.trim().split(" ")
                    val first = if (parts.size > 1) parts.dropLast(1).joinToString(" ") + " " else ""
                    val last = parts.last()
                    Row(Modifier.fillMaxWidth().height(44.dp).clickable { onOpen(c) }.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        BasicText(first, style = TextStyle(Color.Black, 19.sp))
                        BasicText(last, style = TextStyle(Color.Black, 19.sp, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Divider()
                }
            }
            item {
                BasicText("${filtered.size} Kontakte", Modifier.fillMaxWidth().padding(16.dp),
                    style = TextStyle(Color(0xFF8A8A8A), 17.sp, FontWeight.Bold, textAlign = TextAlign.Center))
            }
        }
        // A–Z-Index rechts: tippen oder darüberziehen springt
        val letters = listOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M", "N", "O", "P", "Q", "R", "S", "T", "U", "V", "W", "X", "Y", "Z", "#")
        var indexHeight by remember { mutableIntStateOf(1) }
        fun jump(y: Float) {
            val l = letters[(y / indexHeight * letters.size).toInt().coerceIn(0, letters.lastIndex)]
            val target = letterIndex[l] ?: letterIndex.entries.firstOrNull { it.key >= l }?.value ?: return
            scope.launch { listState.scrollToItem(target) }
        }
        Column(
            Modifier.width(20.dp).fillMaxHeight().padding(vertical = 6.dp)
                .onSizeChanged { indexHeight = it.height.coerceAtLeast(1) }
                .pointerInput(letterIndex) {
                    detectVerticalDragGestures(onDragStart = { jump(it.y) }) { change, _ -> jump(change.position.y) }
                }
                .pointerInput(letterIndex) { detectTapGestures { jump(it.y) } },
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            letters.forEach { BasicText(it, style = TextStyle(Color(0xFF6E7A8A), 10.sp, FontWeight.Bold)) }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.ContactCard(c: Contact) {
    val ctx = LocalContext.current
    val details by produceState(emptyList<Entry>(), c.id) { value = withContext(Dispatchers.IO) { loadDetails(ctx, c.id) } }
    val photo = rememberPhoto(ctx, c.photo)
    val pinstripe = rememberPinstripe()
    val contactUri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, c.id)

    Column(Modifier.weight(1f).fillMaxWidth().background(pinstripe).verticalScroll(rememberScrollState())) {
        // Kopf: Foto im Rahmen + Name
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(70.dp).clip(RoundedCornerShape(6.dp)).background(Color.White)
                    .border(1.dp, Color(0xFF9A9A9A), RoundedCornerShape(6.dp)).padding(3.dp)
            ) {
                if (photo != null) Image(photo, null, Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.Crop)
                else Box(Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp)).background(Color(0xFFD7DCE2)), contentAlignment = Alignment.Center) {
                    BasicText(c.name.take(1).uppercase(), style = TextStyle(Color(0xFF8A94A2), 30.sp, FontWeight.Bold))
                }
            }
            Spacer(Modifier.width(14.dp))
            BasicText(c.name, style = TextStyle(Color(0xFF222222), 22.sp, FontWeight.Bold, shadow = Shadow(Color.White, Offset(0f, 2f), 0f)))
        }

        details.filter { it.kind != "note" }.groupBy { it.kind }.forEach { (_, list) ->
            Group {
                list.forEachIndexed { i, e ->
                    if (i > 0) Divider()
                    DetailRow(e.label, e.value) {
                        val intent = when (e.kind) {
                            "phone" -> Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(e.value)))
                            "email" -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + e.value))
                            "address" -> Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(e.value)))
                            else -> null
                        }
                        intent?.let { runCatching { ctx.startActivity(it) } }
                    }
                }
            }
        }
        details.firstOrNull { it.kind == "note" }?.let { n ->
            Group { DetailRow("Notizen", n.value) {} }
        }

        val phone = details.firstOrNull { it.kind == "phone" }?.value
        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (phone != null) WhiteButton("Nachricht senden", Modifier.weight(1f)) {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(phone)))) }
            }
            WhiteButton("Kontakt teilen", Modifier.weight(1f)) {
                runCatching {
                    val vcard = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_VCARD_URI,
                        ctx.contentResolver.query(contactUri, arrayOf(ContactsContract.Contacts.LOOKUP_KEY), null, null, null)
                            ?.use { if (it.moveToFirst()) it.getString(0) else null })
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/x-vcard")
                        .putExtra(Intent.EXTRA_STREAM, vcard).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Kontakt teilen"))
                }
            }
        }
        Box(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
            WhiteButton("Bearbeiten", Modifier.fillMaxWidth()) {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_EDIT, contactUri)) }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun DetailRow(label: String, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 12.dp)) {
        BasicText(label, Modifier.width(92.dp), style = TextStyle(SettingsBlue, 14.sp, FontWeight.Bold, textAlign = TextAlign.End))
        Spacer(Modifier.width(12.dp))
        BasicText(value, style = TextStyle(Color.Black, 16.sp, FontWeight.Bold))
    }
}

@Composable
private fun WhiteButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier.height(44.dp).clip(shape).background(Color.White).border(1.dp, Color(0xFFABADB0), shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { BasicText(label, style = TextStyle(SettingsBlue, 15.sp, FontWeight.Bold)) }
}
