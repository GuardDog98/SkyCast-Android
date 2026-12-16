package com.skycast.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNotificationChannel()
        setContent {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                SkyCastApp(
                    onShare = ::shareGreeting,
                    onCountdown = ::showCountdownNotification
                )
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                "countdown",
                "New Year countdown",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            manager.createNotificationChannel(channel)
        }
    }

    private fun showCountdownNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }

        val now = Calendar.getInstance()
        val newYear = (now.clone() as Calendar).apply {
            add(Calendar.YEAR, 1)
            set(Calendar.MONTH, Calendar.JANUARY)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val seconds = ((newYear.timeInMillis - now.timeInMillis) / 1000).coerceAtLeast(0)
        val days = seconds / 86400
        val hours = (seconds % 86400) / 3600

        val notification = NotificationCompat.Builder(this, "countdown")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("New Year countdown")
            .setContentText("$days days and $hours hours to go")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        getSystemService(NotificationManager::class.java)
            .notify(1001, notification)
    }

    private fun shareGreeting(greeting: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, greeting)
        }
        startActivity(Intent.createChooser(intent, "Share greeting"))
    }
}

@Composable
private fun SkyCastApp(
    onShare: (String) -> Unit,
    onCountdown: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("skycast", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val weatherRepository = remember { WeatherRepository() }
    val forecastRepository = remember { ForecastRepository() }

    var search by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<CityLocation>>(emptyList()) }
    var selectedCity by remember { mutableStateOf<CityLocation?>(null) }
    var weather by remember { mutableStateOf<WeatherData?>(null) }
    var forecast by remember { mutableStateOf<List<DailyForecast>>(emptyList()) }
    var greetingName by remember {
        mutableStateOf(prefs.getString("greeting_name", "") ?: "")
    }
    var language by remember { mutableStateOf(prefs.getString("language", "en") ?: "en") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun loadSelected(city: CityLocation) {
        selectedCity = city
        prefs.edit()
            .putString("city_name", city.name)
            .putString("city_country", city.country)
            .putFloat("city_latitude", city.latitude.toFloat())
            .putFloat("city_longitude", city.longitude.toFloat())
            .apply()
        loading = true
        error = null
        scope.launch {
            val weatherResult = weatherRepository.getWeather(city)
            val forecastResult = forecastRepository.getForecast(city.latitude, city.longitude)
            weatherResult.fold(
                onSuccess = { weather = it },
                onFailure = { error = it.message ?: "Unable to load weather" }
            )
            forecastResult.fold(
                onSuccess = { forecast = it },
                onFailure = {
                    if (error == null) error = it.message ?: "Unable to load forecast"
                }
            )
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        val savedName = prefs.getString("city_name", null)
        val savedLatitude = prefs.getFloat("city_latitude", Float.NaN)
        val savedLongitude = prefs.getFloat("city_longitude", Float.NaN)
        if (savedName != null && !savedLatitude.isNaN() && !savedLongitude.isNaN()) {
            loadSelected(
                CityLocation(
                    name = savedName,
                    country = prefs.getString("city_country", "") ?: "",
                    latitude = savedLatitude.toDouble(),
                    longitude = savedLongitude.toDouble()
                )
            )
        } else {
            loadSelected(CityLocation("Baku", "Azerbaijan", 40.4093, 49.8671))
        }
    }

    val isNight = weather == null && java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY).let {
        it < 6 || it >= 18
    } || weather != null && java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY).let {
        it < 6 || it >= 18
    }
    val gradient = if (isNight) {
        Brush.verticalGradient(listOf(Color(0xFF0D47A1), Color(0xFF263238)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF42A5F5), Color(0xFFE3F2FD)))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(gradient)
    ) {
        AnimatedSnow()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "SkyCast",
                color = Color.White,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Search city") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (search.isBlank()) return@Button
                        loading = true
                        error = null
                        scope.launch {
                            weatherRepository.searchCity(search).fold(
                                onSuccess = {
                                    results = it
                                    if (it.isNotEmpty()) loadSelected(it.first())
                                    if (it.isEmpty()) error = "City not found"
                                },
                                onFailure = { error = it.message ?: "Search failed" }
                            )
                            loading = false
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Search")
                }
                Button(onClick = { onCountdown() }) {
                    Text("Countdown")
                }
            }

            if (results.size > 1) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.92f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        results.take(5).forEach { city ->
                            Text(
                                text = "${city.name}, ${city.country}",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { loadSelected(city) }
                                    .padding(vertical = 8.dp),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            if (loading) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Color.White)
                }
            }

            error?.let {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEBEE)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = it,
                        modifier = Modifier.padding(16.dp),
                        color = Color(0xFFB71C1C)
                    )
                }
            }

            weather?.let { current ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.94f))
                ) {
                    CurrentWeatherCard(
                        city = selectedCity,
                        weather = current,
                        onRefresh = {
                            selectedCity?.let { loadSelected(it) }
                        }
                    )
                }
            }

            if (forecast.isNotEmpty()) {
                ForecastCard(forecast)
            }

            GreetingCard(
                name = greetingName,
                language = language,
                onNameChange = {
                    greetingName = it
                    prefs.edit().putString("greeting_name", it).apply()
                },
                onLanguageChange = {
                    language = it
                    prefs.edit().putString("language", it).apply()
                },
                onShare = onShare
            )
        }
    }
}

@Composable
private fun CurrentWeatherCard(
    city: CityLocation?,
    weather: WeatherData,
    onRefresh: () -> Unit
) {
    Column(modifier = Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = city?.let { "${it.name}, ${it.country}" } ?: "Current weather",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = WeatherUtils.getWeatherEmoji(weather.weatherCode),
            fontSize = 58.sp
        )
        Text(
            text = "${weather.temperature.toInt()}°C",
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = WeatherUtils.getWeatherDescription(weather.weatherCode),
            color = Color(0xFF455A64)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            WeatherMetric("Humidity", "${weather.humidity}%")
            WeatherMetric("Wind", "${weather.windSpeed.toInt()} km/h")
        }
        Spacer(modifier = Modifier.height(12.dp))
        Button(onClick = onRefresh) { Text("Refresh weather") }
    }
}

@Composable
private fun WeatherMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, fontWeight = FontWeight.Bold)
        Text(text = label, color = Color(0xFF607D8B), fontSize = 12.sp)
    }
}

@Composable
private fun ForecastCard(forecast: List<DailyForecast>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.94f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "7-Day Forecast",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            forecast.take(7).forEach { day ->
                val date = runCatching {
                    SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(
                        SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(day.date) ?: Date()
                    )
                }.getOrElse { day.date }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = date,
                        modifier = Modifier.weight(1f),
                        fontSize = 14.sp
                    )
                    Text(
                        text = WeatherUtils.getWeatherEmoji(day.weatherCode),
                        fontSize = 22.sp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${day.maxTemperature.toInt()}° / ${day.minTemperature.toInt()}°",
                        modifier = Modifier.width(90.dp),
                        textAlign = TextAlign.End,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${day.precipitationProbability}% rain",
                        modifier = Modifier.width(72.dp),
                        textAlign = TextAlign.End,
                        fontSize = 12.sp,
                        color = Color(0xFF607D8B)
                    )
                }
            }
        }
    }
}

@Composable
private fun GreetingCard(
    name: String,
    language: String,
    onNameChange: (String) -> Unit,
    onLanguageChange: (String) -> Unit,
    onShare: (String) -> Unit
) {
    val greeting = when (language) {
        "az" -> "Yeni iliniz mübarək${if (name.isBlank()) "" else ", $name"}!"
        "ru" -> "С Новым годом${if (name.isBlank()) "" else ", $name"}!"
        else -> "Happy New Year${if (name.isBlank()) "" else ", $name"}!"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF8E1))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("New Year greeting", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = name,
                onValueChange = onNameChange,
                label = { Text("Your name") },
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("en" to "EN", "az" to "AZ", "ru" to "RU").forEach { (code, label) ->
                    Button(
                        onClick = { onLanguageChange(code) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(label)
                    }
                }
            }
            Text(
                text = greeting,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFB71C1C)
            )
            Button(
                onClick = { onShare(greeting) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Share greeting")
            }
        }
    }
}

@Composable
private fun AnimatedSnow() {
    val transition = rememberInfiniteTransition(label = "snow")
    val offset by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "snowfall"
    )
    Box(modifier = Modifier.fillMaxSize()) {
        for (index in 0 until 18) {
            val x = (index * 67 % 360).dp
            val y = ((index * 41 + (offset * 700).toInt()) % 900).dp
            Text(
                text = "✦",
                modifier = Modifier
                    .offset(x = x, y = y)
                    .size(12.dp),
                color = Color.White.copy(alpha = 0.45f),
                fontSize = (10 + index % 4).sp
            )
        }
    }
}