package de.touch6.springboard.weather

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import de.touch6.springboard.LauncherState
import de.touch6.springboard.settings.ClassicSwitch
import de.touch6.springboard.ui.StatusBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class WeatherActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(de.touch6.springboard.ui.barsToHide(window.context))
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val state = LauncherState.get(this)
        setContent { de.touch6.springboard.ui.ClassicFrame(state) { WeatherApp(state) } }
    }
}

// ---------------- Daten ----------------

data class City(val name: String, val lat: Double, val lon: Double)

data class Forecast(
    val temp: Double,
    val code: Int,
    val isDay: Boolean,
    val hours: List<Triple<String, Int, Double>>,        // Uhrzeit, Code, Temperatur
    val hourDay: List<Boolean>,
    val days: List<Triple<String, Int, Pair<Double, Double>>>, // Wochentag, Code, (max, min)
)

private object WeatherStore {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("weather", Context.MODE_PRIVATE)

    fun cities(ctx: Context): List<City> = runCatching {
        val a = JSONArray(prefs(ctx).getString("cities", null) ?: return listOf(City("Berlin", 52.52, 13.41)))
        (0 until a.length()).map { a.getJSONObject(it).let { o -> City(o.getString("n"), o.getDouble("la"), o.getDouble("lo")) } }
    }.getOrDefault(listOf(City("Berlin", 52.52, 13.41)))

    fun save(ctx: Context, list: List<City>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("n", it.name).put("la", it.lat).put("lo", it.lon)) }
        prefs(ctx).edit().putString("cities", a.toString()).apply()
    }

    fun fahrenheit(ctx: Context) = prefs(ctx).getBoolean("f", false)
    fun setFahrenheit(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("f", v).apply()
}

private fun get(url: String): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 8000; c.readTimeout = 8000
    return c.inputStream.bufferedReader().use { it.readText() }
}

private fun fetch(city: City): Forecast {
    val json = JSONObject(get(
        "https://api.open-meteo.com/v1/forecast?latitude=${city.lat}&longitude=${city.lon}" +
            "&current=temperature_2m,weather_code,is_day&hourly=temperature_2m,weather_code,is_day" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=7"
    ))
    val cur = json.getJSONObject("current")
    val h = json.getJSONObject("hourly")
    val times = h.getJSONArray("time")
    val nowStr = cur.getString("time").take(13)
    var start = (0 until times.length()).firstOrNull { times.getString(it).take(13) >= nowStr } ?: 0
    val hours = mutableListOf<Triple<String, Int, Double>>()
    val hourDay = mutableListOf<Boolean>()
    for (i in start until minOf(start + 24, times.length())) {
        hours += Triple(times.getString(i).substring(11, 13), h.getJSONArray("weather_code").getInt(i), h.getJSONArray("temperature_2m").getDouble(i))
        hourDay += h.getJSONArray("is_day").getInt(i) == 1
    }
    val d = json.getJSONObject("daily")
    val dt = d.getJSONArray("time")
    val inFmt = SimpleDateFormat("yyyy-MM-dd", Locale.GERMANY)
    val outFmt = SimpleDateFormat("EEEE", Locale.GERMANY)
    val days = (0 until dt.length()).map { i ->
        Triple(
            outFmt.format(inFmt.parse(dt.getString(i))!!),
            d.getJSONArray("weather_code").getInt(i),
            d.getJSONArray("temperature_2m_max").getDouble(i) to d.getJSONArray("temperature_2m_min").getDouble(i),
        )
    }
    return Forecast(cur.getDouble("temperature_2m"), cur.getInt("weather_code"), cur.getInt("is_day") == 1, hours, hourDay, days)
}

private fun search(query: String): List<City> = runCatching {
    val json = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=10&language=de&name=" + URLEncoder.encode(query, "UTF-8")))
    val r = json.optJSONArray("results") ?: return emptyList()
    (0 until r.length()).map { i ->
        val o = r.getJSONObject(i)
        val region = listOfNotNull(o.optString("admin1").takeIf { it.isNotBlank() }, o.optString("country").takeIf { it.isNotBlank() }).joinToString(", ")
        City(o.getString("name") + if (region.isNotBlank()) "|$region" else "", o.getDouble("latitude"), o.getDouble("longitude"))
    }
}.getOrDefault(emptyList())

/** WMO-Wettercode → Beschreibung */
private fun describe(code: Int) = when (code) {
    0 -> "Klar"; 1 -> "Überwiegend klar"; 2 -> "Teilweise bewölkt"; 3 -> "Bewölkt"
    45, 48 -> "Nebel"; in 51..57 -> "Nieselregen"; in 61..67 -> "Regen"; in 71..77 -> "Schnee"
    in 80..82 -> "Schauer"; 85, 86 -> "Schneeschauer"; in 95..99 -> "Gewitter"; else -> ""
}

private enum class Sky { SUN, PARTLY, CLOUD, FOG, RAIN, SNOW, STORM }

private fun sky(code: Int) = when (code) {
    0, 1 -> Sky.SUN; 2 -> Sky.PARTLY; 3 -> Sky.CLOUD; 45, 48 -> Sky.FOG
    in 51..67, in 80..82 -> Sky.RAIN; in 71..77, 85, 86 -> Sky.SNOW; in 95..99 -> Sky.STORM; else -> Sky.CLOUD
}

// ---------------- Symbole ----------------

@Composable
private fun WeatherIcon(code: Int, day: Boolean, modifier: Modifier) {
    Canvas(modifier) { drawWeather(sky(code), day) }
}

private fun DrawScope.drawSun(c: Offset, r: Float) {
    for (i in 0 until 8) {
        val a = Math.toRadians(i * 45.0)
        drawLine(Color(0xFFFFC21A), Offset(c.x + (r * 1.25f) * cos(a).toFloat(), c.y + (r * 1.25f) * sin(a).toFloat()),
            Offset(c.x + (r * 1.6f) * cos(a).toFloat(), c.y + (r * 1.6f) * sin(a).toFloat()), r * 0.22f, StrokeCap.Round)
    }
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF0A0), Color(0xFFFFB300)), c, r), r, c)
}

private fun DrawScope.drawMoon(c: Offset, r: Float) {
    drawCircle(Color(0xFFF1F1D8), r, c)
    drawCircle(Color(0xFF2B2F6B).copy(alpha = 0f), r, c) // Platzhalter für sauberen Layer
    drawCircle(Color(0xFF39407A), r * 0.85f, Offset(c.x + r * 0.55f, c.y - r * 0.35f))
}

private fun DrawScope.drawCloud(left: Float, top: Float, w: Float, color: Color) {
    val h = w * 0.55f
    val brush = Brush.verticalGradient(listOf(Color.White, color), top, top + h)
    drawCircle(brush, h * 0.38f, Offset(left + w * 0.3f, top + h * 0.58f))
    drawCircle(brush, h * 0.5f, Offset(left + w * 0.55f, top + h * 0.45f))
    drawCircle(brush, h * 0.34f, Offset(left + w * 0.78f, top + h * 0.62f))
    drawRoundRect(brush, Offset(left + w * 0.12f, top + h * 0.55f), Size(w * 0.8f, h * 0.42f), androidx.compose.ui.geometry.CornerRadius(h * 0.21f))
}

private fun DrawScope.drawWeather(s: Sky, day: Boolean) {
    val w = size.width
    val c = Offset(w * 0.4f, size.height * 0.4f)
    when (s) {
        Sky.SUN -> if (day) drawSun(center, w * 0.22f) else drawMoon(center, w * 0.28f)
        Sky.PARTLY -> {
            if (day) drawSun(c, w * 0.18f) else drawMoon(c, w * 0.22f)
            drawCloud(w * 0.2f, size.height * 0.38f, w * 0.8f, Color(0xFFC9D3DE))
        }
        Sky.CLOUD -> drawCloud(w * 0.05f, size.height * 0.22f, w * 0.9f, Color(0xFFB9C3CE))
        Sky.FOG -> {
            drawCloud(w * 0.1f, size.height * 0.1f, w * 0.8f, Color(0xFFC0C6CC))
            for (i in 0..2) drawLine(Color.White.copy(0.85f), Offset(w * 0.12f, size.height * (0.66f + i * 0.11f)),
                Offset(w * 0.88f, size.height * (0.66f + i * 0.11f)), w * 0.05f, StrokeCap.Round)
        }
        Sky.RAIN, Sky.STORM -> {
            drawCloud(w * 0.05f, size.height * 0.08f, w * 0.9f, Color(0xFF9AA6B4))
            if (s == Sky.STORM) {
                val p = Path().apply {
                    moveTo(w * 0.55f, size.height * 0.55f); lineTo(w * 0.4f, size.height * 0.78f); lineTo(w * 0.52f, size.height * 0.78f)
                    lineTo(w * 0.42f, size.height); lineTo(w * 0.68f, size.height * 0.7f); lineTo(w * 0.56f, size.height * 0.7f); close()
                }
                drawPath(p, Color(0xFFFFD54A))
            } else for (i in 0..2) {
                val x = w * (0.3f + i * 0.2f)
                drawLine(Color(0xFF5DB4FF), Offset(x, size.height * 0.62f), Offset(x - w * 0.06f, size.height * 0.88f), w * 0.06f, StrokeCap.Round)
            }
        }
        Sky.SNOW -> {
            drawCloud(w * 0.05f, size.height * 0.08f, w * 0.9f, Color(0xFFB4C0CC))
            for (i in 0..2) drawCircle(Color.White, w * 0.05f, Offset(w * (0.3f + i * 0.2f), size.height * (0.72f + (i % 2) * 0.12f)))
        }
    }
}

// ---------------- Oberfläche ----------------

private fun deg(v: Double, f: Boolean) = (if (f) v * 9 / 5 + 32 else v).roundToInt().toString() + "°"

@Composable
private fun WeatherApp(state: LauncherState) {
    val ctx = LocalContext.current
    var cities by remember { mutableStateOf(WeatherStore.cities(ctx)) }
    var fahrenheit by remember { mutableStateOf(WeatherStore.fahrenheit(ctx)) }
    var flipped by remember { mutableStateOf(false) }
    val data = remember { mutableStateMapOf<City, Forecast?>() }
    var error by remember { mutableStateOf(false) }

    LaunchedEffect(cities) {
        while (true) {
            cities.forEach { c ->
                runCatching { withContext(Dispatchers.IO) { fetch(c) } }
                    .onSuccess { data[c] = it; error = false }.onFailure { error = true }
            }
            delay(15 * 60_000) // alle 15 Minuten aktualisieren
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        StatusBar(showPercent = state.batteryPercent)
        if (flipped) {
            BackHandler { flipped = false }
            WeatherSettings(cities, fahrenheit,
                onChange = { cities = it; WeatherStore.save(ctx, it) },
                onUnit = { fahrenheit = it; WeatherStore.setFahrenheit(ctx, it) },
                onDone = { flipped = false })
        } else {
            val pager = rememberPagerState { cities.size.coerceAtLeast(1) }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                    val c = cities.getOrNull(i)
                    if (c != null) CityCard(c, data[c], fahrenheit, error && data[c] == null)
                }
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(cities.size) { i ->
                        Box(Modifier.size(7.dp).clip(CircleShape).background(if (i == pager.currentPage) Color.White else Color.White.copy(0.35f)))
                    }
                }
                // "i"-Knopf
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(14.dp).size(26.dp).clip(CircleShape)
                        .border(2.dp, Color.White.copy(0.8f), CircleShape).clickable { flipped = true },
                    contentAlignment = Alignment.Center,
                ) { BasicText("i", style = TextStyle(Color.White, 16.sp, FontWeight.Bold)) }
            }
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars.union(WindowInsets.ime)))
    }
}

private val shadowText = Shadow(Color.Black.copy(0.45f), Offset(0f, 2f), 3f)

@Composable
private fun CityCard(city: City, f: Forecast?, fahrenheit: Boolean, error: Boolean) {
    val day = f?.isDay ?: true
    val bg = if (day) listOf(Color(0xFF4F9BE6), Color(0xFF2B6FC4), Color(0xFF1C4F99))
             else listOf(Color(0xFF3E3C8A), Color(0xFF2A2766), Color(0xFF17153D))
    Column(
        Modifier.fillMaxSize().padding(10.dp).clip(RoundedCornerShape(10.dp))
            .background(Brush.verticalGradient(bg))
            .border(1.dp, Color.White.copy(0.35f), RoundedCornerShape(10.dp))
            .padding(bottom = 40.dp)
    ) {
        // Kopf: Stadt, Beschreibung, große Temperatur
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(city.name.substringBefore('|'), style = TextStyle(Color.White, 28.sp, FontWeight.Bold, shadow = shadowText),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText(f?.let { describe(it.code) } ?: if (error) "Keine Verbindung" else "Lädt …",
                    style = TextStyle(Color.White.copy(0.9f), 16.sp, FontWeight.Bold, shadow = shadowText))
                f?.days?.firstOrNull()?.let {
                    BasicText("H: ${deg(it.third.first, fahrenheit)}  T: ${deg(it.third.second, fahrenheit)}",
                        style = TextStyle(Color.White.copy(0.9f), 15.sp, shadow = shadowText))
                }
            }
            if (f != null) {
                WeatherIcon(f.code, f.isDay, Modifier.size(64.dp))
                BasicText(deg(f.temp, fahrenheit), style = TextStyle(Color.White, 58.sp, FontWeight.Light, shadow = shadowText))
            }
        }
        if (f == null) return@Column
        // Stundenleiste
        Row(
            Modifier.fillMaxWidth().background(Color.Black.copy(0.18f))
                .drawBehind {
                    drawLine(Color.White.copy(0.3f), Offset(0f, 0f), Offset(size.width, 0f), 2f)
                    drawLine(Color.Black.copy(0.3f), Offset(0f, size.height), Offset(size.width, size.height), 2f)
                }
                .horizontalScroll(rememberScrollState()).padding(vertical = 10.dp)
        ) {
            f.hours.forEachIndexed { i, (h, code, t) ->
                Column(Modifier.width(58.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText(if (i == 0) "Jetzt" else h, style = TextStyle(Color.White, 14.sp, FontWeight.Bold, shadow = shadowText))
                    WeatherIcon(code, f.hourDay.getOrElse(i) { true }, Modifier.size(34.dp).padding(vertical = 4.dp))
                    BasicText(deg(t, fahrenheit), style = TextStyle(Color.White, 16.sp, FontWeight.Bold, shadow = shadowText))
                }
            }
        }
        // Tage
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp)) {
            f.days.forEach { (name, code, mm) ->
                Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(name, Modifier.weight(1f), style = TextStyle(Color.White, 18.sp, FontWeight.Bold, shadow = shadowText))
                    WeatherIcon(code, true, Modifier.size(30.dp))
                    Spacer(Modifier.width(24.dp))
                    BasicText(deg(mm.first, fahrenheit), Modifier.width(44.dp), style = TextStyle(Color.White, 18.sp, FontWeight.Bold, shadow = shadowText))
                    BasicText(deg(mm.second, fahrenheit), Modifier.width(40.dp), style = TextStyle(Color.White.copy(0.6f), 18.sp, FontWeight.Bold))
                }
            }
        }
    }
}

/** Rückseite: Städte verwalten, Einheit wählen. */
@Composable
private fun WeatherSettings(
    cities: List<City>,
    fahrenheit: Boolean,
    onChange: (List<City>) -> Unit,
    onUnit: (Boolean) -> Unit,
    onDone: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<City>>(emptyList()) }
    LaunchedEffect(query) {
        if (query.length < 2) { results = emptyList(); return@LaunchedEffect }
        delay(350)
        results = withContext(Dispatchers.IO) { search(query) }
    }
    Column(
        Modifier.fillMaxSize().padding(10.dp).clip(RoundedCornerShape(10.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF3B3E45), Color(0xFF15161A))))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("Wetter", Modifier.weight(1f), style = TextStyle(Color.White, 22.sp, FontWeight.Bold))
            Box(
                Modifier.clip(RoundedCornerShape(5.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF6E9BE5), Color(0xFF2D63CE))))
                    .clickable(onClick = onDone).padding(horizontal = 14.dp, vertical = 6.dp)
            ) { BasicText("Fertig", style = TextStyle(Color.White, 14.sp, FontWeight.Bold)) }
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White)) {
            cities.forEach { c ->
                Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(24.dp).clip(CircleShape).background(Color(0xFFD32F2F))
                            .clickable(enabled = cities.size > 1) { onChange(cities - c) },
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(11.dp, 3.dp).background(Color.White)) }
                    Spacer(Modifier.width(10.dp))
                    BasicText(c.name.substringBefore('|'), style = TextStyle(Color.Black, 17.sp, FontWeight.Bold))
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFDDDDDD)))
            }
            // Suche
            BasicTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                textStyle = TextStyle(Color.Black, 17.sp),
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                decorationBox = { inner ->
                    if (query.isEmpty()) BasicText("Stadt hinzufügen …", style = TextStyle(Color(0xFF9A9A9A), 17.sp))
                    inner()
                },
            )
            results.forEach { r ->
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFEEEEEE)))
                Column(Modifier.fillMaxWidth().clickable { onChange(cities + r); query = "" }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    BasicText(r.name.substringBefore('|'), style = TextStyle(Color.Black, 16.sp, FontWeight.Bold))
                    BasicText(r.name.substringAfter('|', ""), style = TextStyle(Color(0xFF7A7A7A), 13.sp))
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText("Fahrenheit statt Celsius", Modifier.weight(1f), style = TextStyle(Color.Black, 16.sp, FontWeight.Bold))
            ClassicSwitch(fahrenheit, onUnit)
        }
        Spacer(Modifier.weight(1f))
        BasicText("Wetterdaten: Open-Meteo.com", Modifier.align(Alignment.CenterHorizontally), style = TextStyle(Color(0xFF9A9A9A), 12.sp))
    }
}
