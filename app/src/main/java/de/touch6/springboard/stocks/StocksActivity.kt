package de.touch6.springboard.stocks

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import de.touch6.springboard.LauncherState
import de.touch6.springboard.ui.StatusBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.NumberFormat
import java.util.Locale

class StocksActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(de.touch6.springboard.ui.barsToHide(window.context))
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val state = LauncherState.get(this)
        setContent { de.touch6.springboard.ui.ClassicFrame(state) { StocksApp(state) } }
    }
}

data class Quote(val symbol: String, val name: String, val price: Double, val prevClose: Double) {
    val change get() = price - prevClose
    val percent get() = if (prevClose != 0.0) change / prevClose * 100 else 0.0
}

private fun http(url: String): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Touch6")
    c.connectTimeout = 8000; c.readTimeout = 8000
    return c.inputStream.bufferedReader().use { it.readText() }
}

/** Kurs und Verlauf über die öffentliche Chart-Schnittstelle von Yahoo Finance. */
private fun chart(symbol: String, range: String, interval: String): Pair<Quote, List<Double>> {
    val json = JSONObject(http("https://query1.finance.yahoo.com/v8/finance/chart/${URLEncoder.encode(symbol, "UTF-8")}?range=$range&interval=$interval"))
    val r = json.getJSONObject("chart").getJSONArray("result").getJSONObject(0)
    val meta = r.getJSONObject("meta")
    val closes = r.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0)?.optJSONArray("close")
    val series = if (closes == null) emptyList() else (0 until closes.length()).mapNotNull { if (closes.isNull(it)) null else closes.getDouble(it) }
    val q = Quote(
        symbol,
        meta.optString("shortName", meta.optString("longName", symbol)),
        meta.optDouble("regularMarketPrice", series.lastOrNull() ?: 0.0),
        meta.optDouble("chartPreviousClose", meta.optDouble("previousClose", 0.0)),
    )
    return q to series
}

private fun searchSymbols(q: String): List<Pair<String, String>> = runCatching {
    val json = JSONObject(http("https://query1.finance.yahoo.com/v1/finance/search?quotesCount=8&newsCount=0&q=" + URLEncoder.encode(q, "UTF-8")))
    val a = json.getJSONArray("quotes")
    (0 until a.length()).map { a.getJSONObject(it) }.filter { it.has("symbol") }
        .map { it.getString("symbol") to it.optString("shortname", it.optString("longname", "")) }
}.getOrDefault(emptyList())

private object Watchlist {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("stocks", Context.MODE_PRIVATE)
    fun load(ctx: Context) = prefs(ctx).getString("symbols", null)?.split('|')?.filter { it.isNotBlank() }
        ?: listOf("^GDAXI", "^DJI", "^IXIC", "AAPL", "SAP.DE")
    fun save(ctx: Context, l: List<String>) = prefs(ctx).edit().putString("symbols", l.joinToString("|")).apply()
}

private val nf = NumberFormat.getNumberInstance(Locale.GERMANY).apply { minimumFractionDigits = 2; maximumFractionDigits = 2 }
private fun display(symbol: String) = when (symbol) {
    "^GDAXI" -> "DAX"; "^DJI" -> "DOW J"; "^IXIC" -> "NASDAQ"; "^GSPC" -> "S&P 500"; else -> symbol.removeSuffix(".DE")
}

private val Up = listOf(Color(0xFF7AD06A), Color(0xFF3E9E2E))
private val Down = listOf(Color(0xFFF2766A), Color(0xFFC8301F))

@Composable
private fun StocksApp(state: LauncherState) {
    val ctx = LocalContext.current
    var symbols by remember { mutableStateOf(Watchlist.load(ctx)) }
    val quotes = remember { mutableStateMapOf<String, Quote>() }
    var selected by remember { mutableStateOf(symbols.firstOrNull()) }
    var showPercent by remember { mutableStateOf(true) }
    var editing by remember { mutableStateOf(false) }

    LaunchedEffect(symbols) {
        while (true) {
            symbols.forEach { s -> runCatching { withContext(Dispatchers.IO) { chart(s, "1d", "1d").first } }.onSuccess { quotes[s] = it } }
            delay(60_000)
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        StatusBar(showPercent = state.batteryPercent)
        if (editing) {
            BackHandler { editing = false }
            EditList(symbols, onChange = { symbols = it; Watchlist.save(ctx, it) }, onDone = { editing = false })
        } else {
            // Kursliste
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(8.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF262626), Color(0xFF0C0C0C))))
                    .verticalScroll(rememberScrollState())
            ) {
                symbols.forEach { s ->
                    val q = quotes[s]
                    val sel = s == selected
                    Row(
                        Modifier.fillMaxWidth().height(50.dp)
                            .background(if (sel) Brush.verticalGradient(listOf(Color(0xFF4A6FA8), Color(0xFF223F6E))) else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)))
                            .drawBehind { drawLine(Color(0xFF3A3A3A), Offset(0f, size.height), Offset(size.width, size.height), 1.5f) }
                            .clickable { selected = s }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(display(s), Modifier.weight(1f), style = TextStyle(Color.White, 20.sp, FontWeight.Bold), maxLines = 1)
                        BasicText(q?.let { nf.format(it.price) } ?: "–", style = TextStyle(Color.White, 20.sp, FontWeight.Bold))
                        Spacer(Modifier.width(10.dp))
                        val up = (q?.change ?: 0.0) >= 0
                        Box(
                            Modifier.width(86.dp).height(32.dp).clip(RoundedCornerShape(5.dp))
                                .background(Brush.verticalGradient(if (up) Up else Down))
                                .border(1.dp, Color.Black.copy(0.5f), RoundedCornerShape(5.dp))
                                .clickable { showPercent = !showPercent },
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            val text = q?.let {
                                (if (it.change >= 0) "+" else "") + if (showPercent) nf.format(it.percent) + "%" else nf.format(it.change)
                            } ?: ""
                            BasicText(text, Modifier.padding(end = 8.dp), style = TextStyle(Color.White, 16.sp, FontWeight.Bold))
                        }
                    }
                }
            }
            // Detail mit Chart
            selected?.let { s -> ChartPanel(s, quotes[s]) { editing = true } }
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars.union(WindowInsets.ime)))
    }
}

private val ranges = listOf("1T" to ("1d" to "5m"), "1W" to ("5d" to "30m"), "1M" to ("1mo" to "1d"), "3M" to ("3mo" to "1d"),
    "6M" to ("6mo" to "1d"), "1J" to ("1y" to "1wk"), "2J" to ("2y" to "1wk"))

@Composable
private fun ChartPanel(symbol: String, quote: Quote?, onEdit: () -> Unit) {
    var range by remember { mutableStateOf(2) }
    val series by produceState(emptyList<Double>(), symbol, range) {
        value = emptyList()
        val (r, i) = ranges[range].second
        value = runCatching { withContext(Dispatchers.IO) { chart(symbol, r, i).second } }.getOrDefault(emptyList())
    }
    Column(
        Modifier.fillMaxWidth().height(250.dp).padding(horizontal = 8.dp).padding(bottom = 8.dp).clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFFEDEFF2), Color(0xFFC9CDD3))))
    ) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(quote?.name ?: display(symbol), Modifier.weight(1f), style = TextStyle(Color(0xFF222222), 16.sp, FontWeight.Bold),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.size(24.dp).clip(CircleShape).background(Color(0xFF5A6270)).clickable(onClick = onEdit), contentAlignment = Alignment.Center) {
                BasicText("i", style = TextStyle(Color.White, 15.sp, FontWeight.Bold))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            ranges.forEachIndexed { i, (label, _) ->
                BasicText(label, Modifier.clip(RoundedCornerShape(4.dp))
                    .background(if (i == range) Color(0xFF5A6270) else Color.Transparent)
                    .clickable { range = i }.padding(horizontal = 8.dp, vertical = 3.dp),
                    style = TextStyle(if (i == range) Color.White else Color(0xFF4A5260), 13.sp, FontWeight.Bold))
            }
        }
        Canvas(Modifier.fillMaxSize().padding(12.dp)) {
            // Gitter
            for (i in 0..4) {
                val y = size.height * i / 4
                drawLine(Color(0xFFB0B5BD), Offset(0f, y), Offset(size.width, y), 1f)
            }
            if (series.size < 2) return@Canvas
            val min = series.min(); val max = series.max(); val span = (max - min).takeIf { it > 0 } ?: 1.0
            val line = Path(); val area = Path()
            series.forEachIndexed { i, v ->
                val x = size.width * i / (series.size - 1)
                val y = (size.height * (1 - (v - min) / span)).toFloat()
                if (i == 0) { line.moveTo(x, y); area.moveTo(x, size.height); area.lineTo(x, y) } else { line.lineTo(x, y); area.lineTo(x, y) }
            }
            area.lineTo(size.width, size.height); area.close()
            drawPath(area, Brush.verticalGradient(listOf(Color(0x664A90E2), Color(0x084A90E2))))
            drawPath(line, Color(0xFF2B64B8), style = Stroke(2.5.dp.toPx()))
        }
    }
}

@Composable
private fun EditList(symbols: List<String>, onChange: (List<String>) -> Unit, onDone: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    LaunchedEffect(query) {
        if (query.length < 2) { results = emptyList(); return@LaunchedEffect }
        delay(350)
        results = withContext(Dispatchers.IO) { searchSymbols(query) }
    }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF3B3E45), Color(0xFF15161A)))).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("Aktien", Modifier.weight(1f), style = TextStyle(Color.White, 22.sp, FontWeight.Bold))
            BasicText("Fertig", Modifier.clip(RoundedCornerShape(5.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF6E9BE5), Color(0xFF2D63CE))))
                .clickable(onClick = onDone).padding(horizontal = 14.dp, vertical = 6.dp),
                style = TextStyle(Color.White, 14.sp, FontWeight.Bold))
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White).verticalScroll(rememberScrollState())) {
            symbols.forEach { s ->
                Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(24.dp).clip(CircleShape).background(Color(0xFFD32F2F)).clickable { onChange(symbols - s) },
                        contentAlignment = Alignment.Center) { Box(Modifier.size(11.dp, 3.dp).background(Color.White)) }
                    Spacer(Modifier.width(10.dp))
                    BasicText(display(s), style = TextStyle(Color.Black, 17.sp, FontWeight.Bold))
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFDDDDDD)))
            }
            BasicTextField(query, { query = it }, Modifier.fillMaxWidth().padding(12.dp), singleLine = true,
                textStyle = TextStyle(Color.Black, 17.sp),
                decorationBox = { inner -> if (query.isEmpty()) BasicText("Aktie oder Index suchen …", style = TextStyle(Color(0xFF9A9A9A), 17.sp)); inner() })
            results.forEach { (sym, name) ->
                Column(Modifier.fillMaxWidth().clickable { if (sym !in symbols) onChange(symbols + sym); query = "" }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    BasicText(sym, style = TextStyle(Color.Black, 16.sp, FontWeight.Bold))
                    BasicText(name, style = TextStyle(Color(0xFF7A7A7A), 13.sp))
                }
            }
        }
        Spacer(Modifier.weight(1f))
        BasicText("Kursdaten: Yahoo Finance, verzögert", Modifier.fillMaxWidth(), style = TextStyle(Color(0xFF9A9A9A), 12.sp, textAlign = TextAlign.Center))
    }
}
