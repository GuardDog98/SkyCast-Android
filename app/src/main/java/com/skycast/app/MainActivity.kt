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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.TimeZone

private const val NEW_YEAR_CHANNEL_ID = "new_year_countdown"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNewYearNotificationChannel()
        setContent {
            MaterialTheme {
                SkyCastScreen()
            }
        }
    }

    private fun createNewYearNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NEW_YEAR_CHANNEL_ID,
                "New Year countdown",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "A quick update on the time left until New Year" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

@Composable
fun SkyCastScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val preferences = remember { context.getSharedPreferences("skycast_preferences", Context.MODE_PRIVATE) }
    val savedCity = remember {
        CityLocation(
            name = preferences.getString("city_name", "Baku") ?: "Baku",
            country = preferences.getString("city_country", "Azerbaijan") ?: "Azerbaijan",
            latitude = preferences.getFloat("city_latitude", 40.4093f).toDouble(),
            longitude = preferences.getFloat("city_longitude", 49.8671f).toDouble()
        )
    }
    var selectedCity by remember { mutableStateOf(savedCity) }
    var weather by remember { mutableStateOf<WeatherData?>(null) }
    var forecast by remember { mutableStateOf<List<DailyForecast>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var forecastLoading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var searchText by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<CityLocation>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var displayName by remember { mutableStateOf(preferences.getString("display_name", "") ?: "") }
    var language by remember { mutableStateOf(preferences.getString("language", "EN") ?: "EN") }
    var refreshKey by remember { mutableIntStateOf(0) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000)
        }
    }

    LaunchedEffect(selectedCity, refreshKey) {
        loading = true
        error = null
        try {
            val result = withContext(Dispatchers.IO) {
                WeatherApi.getWeather(selectedCity.latitude, selectedCity.longitude)
            }
            weather = result
        } catch (_: Exception) {
            error = tr(language, "Unable to load weather data", "Hava məlumatlarını yükləmək mümkün olmadı", "Не удалось загрузить погоду")
        } finally {
            loading = false
        }
        forecastLoading = true
        try {
            forecast = ForecastApi.getForecast(selectedCity.latitude, selectedCity.longitude)
        } catch (_: Exception) {
            forecast = emptyList()
        } finally {
            forecastLoading = false
        }
    }

    val currentTime = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val isNight = currentTime.get(Calendar.HOUR_OF_DAY) < 6 || currentTime.get(Calendar.HOUR_OF_DAY) >= 18
    val nextYear = Calendar.getInstance(TimeZone.getTimeZone("Asia/Baku")).apply { timeInMillis = nowMillis }.get(Calendar.YEAR) + 1
    val target = Calendar.getInstance(TimeZone.getTimeZone("Asia/Baku")).apply {
        clear()
        set(Calendar.YEAR, nextYear)
        set(Calendar.MONTH, Calendar.JANUARY)
        set(Calendar.DAY_OF_MONTH, 1)
    }
    var timeLeft = (target.timeInMillis - nowMillis).coerceAtLeast(0L)
    val daysLeft = (timeLeft / 86_400_000L).toInt()
    timeLeft %= 86_400_000L
    val hoursLeft = (timeLeft / 3_600_000L).toInt()
    timeLeft %= 3_600_000L
    val minutesLeft = (timeLeft / 60_000L).toInt()
    timeLeft %= 60_000L
    val secondsLeft = (timeLeft / 1000L).toInt()

    val notifyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) postCountdownNotification(context, language, daysLeft, hoursLeft, minutesLeft)
    }

    val condition = weather?.let { WeatherUtils.getWeatherDescription(it.weatherCode) } ?: "Loading..."
    val weatherEmoji = weather?.let { WeatherUtils.getWeatherEmoji(it.weatherCode) } ?: "🌤️"
    val seasonalAdvice = weather?.let { adviceFor(it, language) }
    val greeting = when (language) {
        "AZ" -> "${if (displayName.isBlank()) "Yeni iliniz" else "$displayName, yeni iliniz"} mübarək, $nextYear!"
        "RU" -> "С Новым годом${if (displayName.isBlank()) "" else ", $displayName"}! $nextYear"
        else -> "Happy New Year${if (displayName.isBlank()) "" else ", $displayName"}! $nextYear"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    if (isNight) listOf(Color(0xFF07152F), Color(0xFF173B63), Color(0xFF527A9A))
                    else listOf(Color(0xFF1976D2), Color(0xFF64B5F6), Color(0xFFE3F2FD))
                )
            )
    ) {
        Snowfall(modifier = Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(18.dp))
            Text("SkyCast", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(tr(language, "Your weather companion", "Hava yoldaşınız", "Ваш погодный помощник"), color = Color.White, fontSize = 14.sp)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = {
                language = when (language) { "EN" -> "AZ"; "AZ" -> "RU"; else -> "EN" }
                preferences.edit().putString("language", language).apply()
            }) { Text("🌐 $language", color = Color.White) }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF101D38).copy(alpha = 0.94f))
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("🎉 $greeting 🎉", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFD700), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        CountdownValue(daysLeft, tr(language, "Days", "Gün", "Дней"))
                        CountdownValue(hoursLeft, tr(language, "Hours", "Saat", "Часов"))
                        CountdownValue(minutesLeft, tr(language, "Mins", "Dəq", "Мин"))
                        CountdownValue(secondsLeft, tr(language, "Secs", "San", "Сек"))
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = {
                        val message = "$greeting ✨ $daysLeft days, $hoursLeft hours and $minutesLeft minutes to go!"
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, message)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, tr(language, "Share your greeting", "Təbriki paylaş", "Поделиться поздравлением")))
                    }) { Text(tr(language, "Share greeting card", "Təbrik kartını paylaş", "Поделиться открыткой"), color = Color.White) }
                    OutlinedButton(onClick = {
                        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                            notifyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            postCountdownNotification(context, language, daysLeft, hoursLeft, minutesLeft)
                        }
                    }) { Text("🔔 ${tr(language, "Send countdown notification", "Geri sayım bildirişi göndər", "Отправить уведомление с отсчётом")}", color = Color.White) }
                }
            }

            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = displayName,
                onValueChange = {
                    displayName = it
                    preferences.edit().putString("display_name", it).apply()
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(tr(language, "Your name for the greeting", "Təbrikdə göstəriləcək ad", "Ваше имя для поздравления")) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                shape = RoundedCornerShape(16.dp)
            )

            Spacer(Modifier.height(16.dp))
            Text("📍 ${selectedCity.name}, ${selectedCity.country}", fontSize = 22.sp, color = Color.White, fontWeight = FontWeight.Medium)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = searchText,
                    onValueChange = { searchText = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text(tr(language, "Search city", "Şəhər axtar", "Найти город")) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    searchError = null
                    searchResults = emptyList()
                    if (searchText.isBlank()) {
                        searchError = tr(language, "Enter a city name", "Şəhər adı daxil edin", "Введите название города")
                    } else {
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                            val result = withContext(Dispatchers.IO) { runCatching { GeocodingApi.searchCity(searchText.trim()) } }
                            result.onSuccess { cities ->
                                searchResults = cities
                                if (cities.isEmpty()) searchError = tr(language, "No cities found", "Şəhər tapılmadı", "Города не найдены")
                            }.onFailure {
                                searchError = tr(language, "Search failed. Check your connection.", "Axtarış alınmadı. İnternet bağlantısını yoxlayın.", "Ошибка поиска. Проверьте подключение.")
                            }
                        }
                    }
                }) { Text("Go") }
            }
            searchError?.let { Text(it, color = Color.White, modifier = Modifier.padding(4.dp)) }
            searchResults.forEach { city ->
                TextButton(
                    onClick = {
                        selectedCity = city
                        searchText = ""
                        searchResults = emptyList()
                        preferences.edit()
                            .putString("city_name", city.name)
                            .putString("city_country", city.country)
                            .putFloat("city_latitude", city.latitude.toFloat())
                            .putFloat("city_longitude", city.longitude.toFloat())
                            .apply()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("${city.name}, ${city.country}", color = Color.White) }
            }

            Spacer(Modifier.height(16.dp))
            Text(weatherEmoji, fontSize = 76.sp)
            if (loading) {
                CircularProgressIndicator(color = Color.White)
            } else if (weather != null) {
                Text("${weather!!.temperature.toInt()}°", fontSize = 72.sp, color = Color.White, fontWeight = FontWeight.Light)
                Text(condition, fontSize = 22.sp, color = Color.White)
            } else {
                Text(error ?: tr(language, "Weather unavailable", "Hava məlumatı yoxdur", "Погода недоступна"), color = Color.White)
            }
            if (!loading) {
                Button(onClick = { refreshKey++ }, modifier = Modifier.padding(top = 8.dp)) {
                    Text(tr(language, "Refresh weather", "Havanı yenilə", "Обновить погоду"))
                }
            }

            weather?.let { current ->
                Spacer(Modifier.height(16.dp))
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.94f))) {
                    Column(Modifier.padding(16.dp)) {
                        Text(tr(language, "New Year weather tips", "Yeni il üçün hava məsləhətləri", "Советы на Новый год"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFF17233A))
                        Spacer(Modifier.height(8.dp))
                        Text(seasonalAdvice ?: adviceFor(current, language), color = Color(0xFF263238))
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(tr(language, "7-day forecast", "7 günlük proqnoz", "Прогноз на 7 дней"), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            if (forecastLoading) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.padding(12.dp))
            } else if (forecast.isEmpty()) {
                Text(tr(language, "Forecast unavailable. Pull refresh to try again.", "Proqnoz yoxdur. Yenidən yoxlamaq üçün havanı yeniləyin.", "Прогноз недоступен. Обновите погоду, чтобы повторить."), color = Color.White, textAlign = TextAlign.Center)
            } else {
                forecast.forEach { day ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.94f))) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(day.date.takeLast(5), color = Color.DarkGray, fontWeight = FontWeight.Medium)
                            Text(WeatherUtils.getWeatherEmoji(day.weatherCode), fontSize = 22.sp)
                            Text("${day.minTemperature.toInt()}° / ${day.maxTemperature.toInt()}°", color = Color.DarkGray)
                            Text("☔ ${day.precipitationProbability}%", color = Color.DarkGray, fontSize = 12.sp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(tr(language, "Weather data by Open-Meteo", "Hava məlumatları: Open-Meteo", "Погодные данные: Open-Meteo"), color = Color.White, fontSize = 12.sp)
            Spacer(Modifier.height(20.dp))
        }
    }
}

private fun tr(language: String, english: String, azerbaijani: String, russian: String): String = when (language) {
    "AZ" -> azerbaijani
    "RU" -> russian
    else -> english
}

private fun adviceFor(weather: WeatherData, language: String): String {
    val cold = weather.temperature <= 5
    val wet = weather.weatherCode in setOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82, 85, 86)
    val windy = weather.windSpeed >= 25
    return when (language) {
        "AZ" -> buildString {
            append(if (cold) "İsti palto, şərf və əlcək geyinin. " else "Hava mülayimdir; qat-qat geyinmək rahat olacaq. ")
            if (wet) append("Çətir və suya davamlı ayaqqabı götürün. ")
            if (windy) append("Külək güclüdür, açıq havada ehtiyatlı olun. ")
            append("Bayram səfərindən əvvəl proqnozu yenidən yoxlayın.")
        }
        "RU" -> buildString {
            append(if (cold) "Наденьте тёплое пальто, шарф и перчатки. " else "Погода мягкая; одевайтесь слоями для комфорта. ")
            if (wet) append("Возьмите зонт и непромокаемую обувь. ")
            if (windy) append("На улице ветрено — будьте осторожны. ")
            append("Перед праздничной поездкой проверьте прогноз ещё раз.")
        }
        else -> buildString {
            append(if (cold) "Wear a warm coat, scarf, and gloves. " else "Conditions are mild; layers will keep you comfortable. ")
            if (wet) append("Bring an umbrella and waterproof shoes. ")
            if (windy) append("Winds are strong, so take care outdoors. ")
            append("Check the forecast again before your holiday trip.")
        }
    }
}

private fun postCountdownNotification(context: Context, language: String, days: Int, hours: Int, minutes: Int) {
    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    val title = tr(language, "New Year countdown 🎉", "Yeni il geri sayımı 🎉", "Обратный отсчёт до Нового года 🎉")
    val body = tr(language, "$days days, $hours hours and $minutes minutes to go!", "$days gün, $hours saat, $minutes dəqiqə qalıb!", "Осталось: $days дн., $hours ч. и $minutes мин.!")
    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        android.app.Notification.Builder(context, NEW_YEAR_CHANNEL_ID)
    } else {
        @Suppress("DEPRECATION")
        android.app.Notification.Builder(context)
    }
    val notification = builder
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle(title)
        .setContentText(body)
        .setStyle(android.app.Notification.BigTextStyle().bigText(body))
        .setAutoCancel(true)
        .build()
    (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(1001, notification)
}

@Composable
private fun Snowfall(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "snow")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(7000, easing = LinearEasing), repeatMode = RepeatMode.Restart),
        label = "snowfall"
    )
    Canvas(modifier = modifier) {
        val flakes = 42
        repeat(flakes) { index ->
            val x = ((index * 73f) % size.width)
            val yProgress = (progress + index * 0.137f) % 1f
            val y = yProgress * size.height
            val radius = 1.5f + (index % 4) * 0.7f
            drawCircle(Color.White.copy(alpha = 0.25f + (index % 5) * 0.1f), radius, Offset(x, y))
        }
    }
}

@Composable
fun CountdownValue(value: Int, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("%02d".format(value), fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFD700))
        Text(label, fontSize = 11.sp, color = Color.White)
    }
}

@Composable
fun WeatherInfo(icon: String, title: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(icon, fontSize = 25.sp)
        Text(title, fontSize = 11.sp, color = Color.Gray)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.DarkGray)
    }
}
