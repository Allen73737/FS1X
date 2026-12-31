package dev.fs1x.companion

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Where a city is. */
data class Place(val name: String, val lat: Double, val lon: Double)
class Hour(val at: String, val temp: Int, val code: Int, val rain: Int?)
class Day(val date: String, val code: Int, val high: Int, val low: Int, val rain: Int?, val rise: String, val set: String)
/** One forecast. [raw] is the answer it was read from, kept so it can be shown again after a restart. */
class Sky(val place: Place, val now: Int, val code: Int, val feels: Int?, val damp: Int?, val wind: Int?, val hours: List<Hour>, val days: List<Day>, val raw: String) {
    val temp get() = "$now°"
    val words get() = "${Weather.sky(code)} in ${place.name}." + (days.firstOrNull()?.let { " High ${it.high}°, low ${it.low}°" + (it.rain?.let { r -> ", rain chance $r%" } ?: "") } ?: "")
}

/** Map positions of well-known cities, to two decimals, so most people never need the online lookup. */
object Cities {
    private const val TABLE = "Agartala|23.83|91.28;Agra|27.18|78.02;Ahmedabad|23.03|72.58;Aizawl|23.73|92.72;Ajmer|26.45|74.64;Alappuzha|9.50|76.34;Aligarh|27.88|78.08;Amritsar|31.63|74.87;Aurangabad|19.88|75.34;" +
        "Bengaluru|12.97|77.59;Bhopal|23.26|77.41;Bhubaneswar|20.27|85.84;Bikaner|28.02|73.31;Chandigarh|30.73|76.78;Chennai|13.08|80.27;Coimbatore|11.02|76.96;Cuttack|20.46|85.88;" +
        "Dehradun|30.32|78.03;Delhi|28.65|77.23;Dhanbad|23.80|86.43;Dibrugarh|27.48|94.91;Durgapur|23.55|87.32;Erode|11.34|77.72;Faridabad|28.41|77.31;Gandhinagar|23.22|72.65;Gangtok|27.33|88.61;" +
        "Gaya|24.80|85.00;Ghaziabad|28.67|77.42;Goa|15.49|73.83;Gorakhpur|26.76|83.37;Guntur|16.31|80.44;Gurugram|28.46|77.03;Guwahati|26.14|91.74;Gwalior|26.22|78.18;Hubballi|15.36|75.12;" +
        "Hyderabad|17.39|78.49;Imphal|24.82|93.94;Indore|22.72|75.86;Itanagar|27.08|93.61;Jabalpur|23.18|79.95;Jaipur|26.91|75.79;Jalandhar|31.33|75.58;Jammu|32.73|74.87;Jamshedpur|22.80|86.20;" +
        "Jodhpur|26.24|73.02;Kakinada|16.99|82.25;Kannur|11.87|75.37;Kanpur|26.45|80.33;Kasaragod|12.50|74.99;Kochi|9.93|76.27;Kohima|25.67|94.11;Kolhapur|16.70|74.24;Kolkata|22.57|88.36;" +
        "Kollam|8.89|76.61;Kota|25.21|75.86;Kottayam|9.59|76.52;Kozhikode|11.25|75.78;Leh|34.15|77.58;Lucknow|26.85|80.95;Ludhiana|30.90|75.86;Madurai|9.93|78.12;Malappuram|11.05|76.07;" +
        "Mangaluru|12.91|74.86;Meerut|28.98|77.71;Moradabad|28.84|78.77;Mumbai|19.08|72.88;Munnar|10.09|77.06;Mysuru|12.30|76.64;Nagpur|21.15|79.09;Nashik|20.00|73.79;Navi Mumbai|19.03|73.03;" +
        "Noida|28.54|77.39;Ooty|11.41|76.70;Palakkad|10.78|76.65;Pathanamthitta|9.26|76.79;Patna|25.59|85.14;Prayagraj|25.44|81.85;Puducherry|11.94|79.81;Pune|18.52|73.86;Raipur|21.25|81.63;" +
        "Rajkot|22.30|70.80;Ranchi|23.34|85.31;Salem|11.66|78.15;Shillong|25.58|91.89;Shimla|31.10|77.17;Siliguri|26.73|88.40;Solapur|17.66|75.91;Srinagar|34.08|74.80;Surat|21.17|72.83;" +
        "Thane|19.22|72.98;Thiruvananthapuram|8.52|76.94;Thrissur|10.53|76.21;Tiruchirappalli|10.79|78.70;Tirupati|13.63|79.42;Udaipur|24.59|73.71;Ujjain|23.18|75.78;Vadodara|22.31|73.18;" +
        "Varanasi|25.32|82.97;Vellore|12.92|79.13;Vijayawada|16.51|80.65;Visakhapatnam|17.69|83.22;Warangal|17.97|79.59;Wayanad|11.61|76.08;Abu Dhabi|24.45|54.38;Amsterdam|52.37|4.90;" +
        "Athens|37.98|23.73;Auckland|-36.85|174.76;Baghdad|33.31|44.37;Bangkok|13.76|100.50;Barcelona|41.39|2.17;Beijing|39.90|116.41;Berlin|52.52|13.40;Boston|42.36|-71.06;Brisbane|-27.47|153.03;" +
        "Brussels|50.85|4.35;Buenos Aires|-34.60|-58.38;Cairo|30.04|31.24;Cape Town|-33.92|18.42;Chicago|41.88|-87.63;Colombo|6.93|79.86;Copenhagen|55.68|12.57;Dallas|32.78|-96.80;Dhaka|23.81|90.41;" +
        "Doha|25.29|51.53;Dubai|25.20|55.27;Dublin|53.35|-6.26;Edinburgh|55.95|-3.19;Frankfurt|50.11|8.68;Geneva|46.20|6.14;Hanoi|21.03|105.85;Helsinki|60.17|24.94;Hong Kong|22.32|114.17;" +
        "Houston|29.76|-95.37;Istanbul|41.01|28.98;Jakarta|-6.21|106.85;Jeddah|21.49|39.19;Johannesburg|-26.20|28.05;Karachi|24.86|67.01;Kathmandu|27.72|85.32;Kuala Lumpur|3.14|101.69;" +
        "Kuwait City|29.38|47.98;Kyiv|50.45|30.52;Lagos|6.52|3.38;Lahore|31.55|74.34;Lisbon|38.72|-9.14;London|51.51|-0.13;Los Angeles|34.05|-118.24;Madrid|40.42|-3.70;Male|4.18|73.51;" +
        "Manama|26.23|50.59;Manchester|53.48|-2.24;Manila|14.60|120.98;Melbourne|-37.81|144.96;Mexico City|19.43|-99.13;Miami|25.76|-80.19;Milan|45.46|9.19;Moscow|55.76|37.62;Munich|48.14|11.58;" +
        "Muscat|23.59|58.41;Nairobi|-1.29|36.82;New York|40.71|-74.01;Osaka|34.69|135.50;Oslo|59.91|10.75;Paris|48.86|2.35;Perth|-31.95|115.86;Prague|50.08|14.44;Rio de Janeiro|-22.91|-43.17;" +
        "Riyadh|24.71|46.68;Rome|41.90|12.50;San Francisco|37.77|-122.42;Sao Paulo|-23.55|-46.63;Seattle|47.61|-122.33;Seoul|37.57|126.98;Shanghai|31.23|121.47;Sharjah|25.35|55.42;" +
        "Singapore|1.35|103.82;Stockholm|59.33|18.07;Sydney|-33.87|151.21;Taipei|25.03|121.57;Tehran|35.69|51.39;Tokyo|35.68|139.69;Toronto|43.65|-79.38;Vancouver|49.28|-123.12;Vienna|48.21|16.37;" +
        "Warsaw|52.23|21.01;Washington|38.91|-77.04;Zurich|47.38|8.54"
    val ALL: List<Place> by lazy { TABLE.split(";").map { val (n, a, b) = it.split("|"); Place(n, a.toDouble(), b.toDouble()) } }
    private val OLD = mapOf("bangalore" to "Bengaluru", "bombay" to "Mumbai", "calcutta" to "Kolkata", "madras" to "Chennai", "cochin" to "Kochi", "ernakulam" to "Kochi", "trivandrum" to "Thiruvananthapuram", "calicut" to "Kozhikode", "trichur" to "Thrissur",
        "alleppey" to "Alappuzha", "quilon" to "Kollam", "cannanore" to "Kannur", "palghat" to "Palakkad", "mysore" to "Mysuru", "mangalore" to "Mangaluru", "hubli" to "Hubballi", "new delhi" to "Delhi", "gurgaon" to "Gurugram", "allahabad" to "Prayagraj",
        "pondicherry" to "Puducherry", "trichy" to "Tiruchirappalli", "vizag" to "Visakhapatnam", "baroda" to "Vadodara", "benares" to "Varanasi", "simla" to "Shimla", "panaji" to "Goa", "udhagamandalam" to "Ooty", "new york city" to "New York", "nyc" to "New York", "washington dc" to "Washington")
    fun find(name: String): Place? { val q = name.trim().substringBefore(',').trim().lowercase(); val n = OLD[q] ?: q; return ALL.firstOrNull { it.name.equals(n, true) } }
    fun like(text: String): List<Place> { val q = text.trim(); return if (q.length < 2) emptyList() else ALL.filter { it.name.startsWith(q, true) }.take(6) }
}

/** Open-Meteo needs no key. Only a city's name or map position is sent. */
object Weather {
    /** Older weather than this is not shown as today's. */
    const val FRESH = 3 * 3_600_000L
    fun fresh(at: Long, now: Long) = at > 0 && now - at in 0 until FRESH
    private fun find(city: String): Place {
        Cities.find(city)?.let { return it }
        val q = java.net.URLEncoder.encode(city, "UTF-8")
        val found = try { get("https://geocoding-api.open-meteo.com/v1/search?count=1&name=$q") } catch (e: IOException) { throw AiError("The lookup for smaller places isn’t answering. Try the nearest large city.") }
        val p = JSONObject(found).optJSONArray("results")?.optJSONObject(0) ?: throw AiError("Couldn’t find that city.")
        return Place(p.getString("name"), p.getDouble("latitude"), p.getDouble("longitude"))
    }
    suspend fun load(city: String, known: Place?): Sky = withContext(Dispatchers.IO) {
        try {
            val place = known ?: find(city)
            read(get("https://api.open-meteo.com/v1/forecast?latitude=${place.lat}&longitude=${place.lon}&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code" +
                "&hourly=temperature_2m,weather_code,precipitation_probability&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset&forecast_days=7&timezone=auto"), place)
        } catch (e: AiError) { throw e } catch (e: Exception) { throw AiError("Couldn’t load the weather. Check your internet connection.") }
    }
    /** Reads an answer. A value that is missing stays missing. Throws if the main ones are not there. */
    fun read(raw: String, place: Place): Sky {
        val j = JSONObject(raw); val c = j.getJSONObject("current"); val h = j.getJSONObject("hourly"); val d = j.getJSONObject("daily")
        fun JSONObject.whole(k: String) = optDouble(k, Double.NaN).takeIf { it.isFinite() }?.let { Math.round(it).toInt() }
        fun JSONArray?.whole(i: Int) = this?.optDouble(i, Double.NaN)?.takeIf { it.isFinite() }?.let { Math.round(it).toInt() }
        val from = c.getString("time").take(13); val times = h.getJSONArray("time")
        val hours = (0 until times.length()).filter { times.getString(it).take(13) >= from }.take(24).mapNotNull { i ->
            Hour(times.getString(i).drop(11), h.optJSONArray("temperature_2m").whole(i) ?: return@mapNotNull null, h.optJSONArray("weather_code").whole(i) ?: -1, h.optJSONArray("precipitation_probability").whole(i)) }
        val dates = d.getJSONArray("time")
        val days = (0 until dates.length()).mapNotNull { i ->
            Day(dates.getString(i), d.optJSONArray("weather_code").whole(i) ?: -1, d.optJSONArray("temperature_2m_max").whole(i) ?: return@mapNotNull null, d.optJSONArray("temperature_2m_min").whole(i) ?: return@mapNotNull null,
                d.optJSONArray("precipitation_probability_max").whole(i), d.optJSONArray("sunrise")?.optString(i).orEmpty().drop(11), d.optJSONArray("sunset")?.optString(i).orEmpty().drop(11)) }
        return Sky(place, c.whole("temperature_2m") ?: throw IOException("No temperature"), c.whole("weather_code") ?: -1, c.whole("apparent_temperature"), c.whole("relative_humidity_2m"), c.whole("wind_speed_10m"), hours, days, raw)
    }
    fun sky(code: Int) = when (code) { 0 -> "Clear"; 1, 2 -> "Partly cloudy"; 3 -> "Cloudy"; 45, 48 -> "Fog"; in 51..67, in 80..82 -> "Rain"; in 71..77, 85, 86 -> "Snow"; in 95..99 -> "Thunderstorm"; else -> "Mixed weather" }
    fun icon(code: Int) = when (code) { 0, 1 -> "sun"; in 51..67, in 80..82 -> "rain"; in 71..77, 85, 86 -> "snow"; in 95..99 -> "bolt"; else -> "cloud" }
    /** The next hour today or tomorrow when rain is likely, or null. */
    fun rainAt(s: Sky): Hour? = s.hours.firstOrNull { (it.rain ?: 0) >= 50 }
    private fun get(u: String): String { val c = URL(u).openConnection() as HttpURLConnection; try { c.connectTimeout = 15_000; c.readTimeout = 20_000; return c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() } }
}

private fun hour(t: String): String = try { LocalDateTime.parse("2000-01-01T$t").format(DateTimeFormatter.ofPattern("h a")) } catch (e: Exception) { t }
private fun minute(t: String): String = try { LocalDateTime.parse("2000-01-01T$t").format(DateTimeFormatter.ofPattern("h:mm a")) } catch (e: Exception) { "--" }

@Composable fun WeatherTool(back: @Composable () -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var city by rememberSaveable { mutableStateOf("") }; var editing by rememberSaveable { mutableStateOf(Store.city.isEmpty()) }; var busy by remember { mutableStateOf(false) }; var note by remember { mutableStateOf("") }
    fun load(name: String) { if (name.isBlank() || busy) return; busy = true; note = ""; scope.launch { try { val n = name.trim(); Store.setWeather(n, Weather.load(n, Store.place.takeIf { n == Store.city })); editing = false; city = "" } catch (e: AiError) { note = e.message!! } finally { busy = false } } }
    LaunchedEffect(Unit) { if (Store.city.isNotEmpty() && System.currentTimeMillis() - Store.weatherAt > 20 * 60_000) load(Store.city) }
    val s = Store.sky.takeIf { Store.weatherNow.first.isNotEmpty() }
    Page("Weather", s?.place?.name ?: "For your city, from Open-Meteo", back) {
        if (editing) Tile {
            Head("Your city"); Input(city, "City") { city = it }
            Wrap { Cities.like(city).forEach { p -> Quiet(p.name) { load(p.name) } } }
            Small("Only the city’s name or map position is sent, to Open-Meteo.")
            Wrap { Go(if (busy) "Loading…" else "Show weather", !busy && city.isNotBlank()) { load(city) }; if (Store.city.isNotEmpty()) Quiet("Cancel") { editing = false } }
        }
        if (note.isNotEmpty()) Small(note, Cream)
        if (s == null) { if (!editing) Tile { Head(if (busy) "Loading…" else "No recent forecast"); Small("FS1 X doesn’t show weather older than three hours."); Wrap { Go("Try again", !busy) { load(Store.city) }; Quiet("Change city") { editing = true } } } }
        else {
            Tile {
                Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(s.temp, fontSize = 86.sp, lineHeight = 92.sp, fontWeight = FontWeight(250)); Text(Weather.sky(s.code), style = MaterialTheme.typography.titleLarge) }; Glyph(Weather.icon(s.code), size = 84.dp, tint = Aqua) }
                Small(listOfNotNull(s.feels?.let { "Feels like $it°" }, s.damp?.let { "humidity $it%" }, s.wind?.let { "wind $it km/h" }).joinToString(", "))
                Weather.rainAt(s)?.let { Text("Rain is likely around ${hour(it.at)}", color = Cream) }
            }
            if (s.hours.isNotEmpty()) Tile {
                Head("Next 24 hours"); val top = s.hours.maxOf { it.temp }; val low = s.hours.minOf { it.temp }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp)) { s.hours.forEach { h ->
                    Column(Modifier.width(46.dp).semantics(true) { contentDescription = "${hour(h.at)}, ${h.temp} degrees, ${Weather.sky(h.code)}" }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${h.temp}°"); Box(Modifier.height(70.dp).width(8.dp).clip(RoundedCornerShape(4.dp)).background(Field), Alignment.BottomCenter) { Box(Modifier.fillMaxWidth().fillMaxHeight(.15f + .85f * (h.temp - low) / (top - low).coerceAtLeast(1)).clip(RoundedCornerShape(4.dp)).background(Brush.verticalGradient(listOf(Coral, Aqua)))) }
                        Spacer(Modifier.height(6.dp)); Glyph(Weather.icon(h.code), size = 22.dp, tint = Soft); Text(h.rain?.let { "$it%" } ?: "", fontSize = 12.sp, color = Soft); Text(hour(h.at), fontSize = 12.sp, color = Soft, maxLines = 1)
                    }
                } }
            }
            if (s.days.isNotEmpty()) Tile {
                Head("Next days"); val top = s.days.maxOf { it.high }; val low = s.days.minOf { it.low }; val span = (top - low).coerceAtLeast(1).toFloat()
                s.days.forEachIndexed { i, d -> Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (i == 0) "Today" else LocalDate.parse(d.date).format(DateTimeFormatter.ofPattern("EEE")), Modifier.width(58.dp)); Glyph(Weather.icon(d.code), Weather.sky(d.code), 22.dp, Aqua)
                    Text(d.rain?.let { "$it%" } ?: "", Modifier.width(48.dp).padding(start = 8.dp), fontSize = 13.sp, color = Soft); Text("${d.low}°", Modifier.width(36.dp), color = Soft)
                    BoxWithConstraints(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Field)) { Box(Modifier.offset(x = maxWidth * ((d.low - low) / span)).width((maxWidth * ((d.high - d.low) / span)).coerceAtLeast(8.dp)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(Brush.horizontalGradient(listOf(Aqua, Coral)))) }
                    Text("${d.high}°", Modifier.width(44.dp).padding(start = 10.dp))
                } }
            }
            s.days.firstOrNull()?.let { d -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Tile(Modifier.weight(1f)) { Small("Sunrise"); Text(minute(d.rise), style = MaterialTheme.typography.titleLarge) }; Tile(Modifier.weight(1f)) { Small("Sunset"); Text(minute(d.set), style = MaterialTheme.typography.titleLarge) } } }
            Small("Read at ${clock(Store.weatherAt)}, from Open-Meteo")
            Wrap { Go(if (busy) "Loading…" else "Refresh", !busy) { load(Store.city) }; Quiet("Change city") { editing = true }; Quiet("To wrist") { c.toWrist("Weather", "${s.temp} ${s.words}") } }
        }
    }
}
