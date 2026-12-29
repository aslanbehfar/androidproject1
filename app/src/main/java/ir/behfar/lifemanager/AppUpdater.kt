package ir.behfar.lifemanager

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private const val RELEASE_API = "https://api.github.com/repos/aslanbehfar/androidproject1/releases/latest"
private const val UPDATE_APK_NAME = "LifeManager-release.apk"

private data class AppRelease(val versionCode: Int, val versionName: String, val apkUrl: String)

private object AppUpdater {
    suspend fun latest(): AppRelease? = withContext(Dispatchers.IO) {
        val connection = (URL(RELEASE_API).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "LifeManager-Android")
        }
        try {
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val assets = json.getJSONArray("assets")
            var apkUrl: String? = null
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                if (asset.optString("name") == UPDATE_APK_NAME) {
                    apkUrl = asset.optString("browser_download_url")
                    break
                }
            }
            val tag = json.optString("tag_name").removePrefix("v")
            val parts = tag.split(".")
            val code = Regex("""versionCode=(\\d+)""").find(json.optString("body"))?.groupValues?.getOrNull(1)?.toIntOrNull() ?: return@withContext null
            val name = parts.take(3).joinToString(".")
            if (apkUrl.isNullOrBlank()) null else AppRelease(code, name, apkUrl)
        } finally {
            connection.disconnect()
        }
    }

    suspend fun download(context: android.content.Context, url: String): File = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "updates").apply { mkdirs() }
        val destination = File(directory, "lifemanager-update.apk")
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 60000
            instanceFollowRedirects = true
        }
        try {
            connection.inputStream.use { input -> destination.outputStream().use { output -> input.copyTo(output) } }
        } finally {
            connection.disconnect()
        }
        destination
    }

    fun install(context: android.content.Context, apk: File) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }
}

@Composable
internal fun AppUpdateCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("برای دریافت آخرین نسخه، بررسی را بزن.") }
    var release by remember { mutableStateOf<AppRelease?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showInstallDialog by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxWidth().background(Color(0xFF151F32), RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SystemUpdate, null, tint = Color(0xFF42D6B2))
            Spacer(Modifier.width(8.dp))
            Text("به‌روزرسانی برنامه", color = Color(0xFFF4F7FC), fontSize = 14.sp)
        }
        Text(status, color = Color(0xFF91A0B8), fontSize = 11.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        status = "در حال بررسی نسخه جدید..."
                        try {
                            val latest = AppUpdater.latest()
                            val current = context.packageManager.getPackageInfo(context.packageName, 0).versionCode
                            if (latest == null) status = "هنوز نسخه‌ای در کانال انتشار ثبت نشده است."
                            else if (latest.versionCode <= current) status = "برنامه به‌روز است. نسخه فعلی: ${latest.versionName}"
                            else {
                                release = latest
                                status = "نسخه ${latest.versionName} آماده دریافت است."
                                showInstallDialog = true
                            }
                        } catch (e: Exception) {
                            status = "بررسی ناموفق بود؛ اتصال اینترنت را بررسی کن."
                        } finally { busy = false }
                    }
                }
            ) { Text("بررسی") }
            if (release != null) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            status = "اجازه نصب از این منبع را فعال کن و سپس دوباره «دانلود و نصب» را بزن."
                        } else {
                            scope.launch {
                                busy = true
                                status = "در حال دانلود به‌روزرسانی..."
                                try {
                                    val apk = AppUpdater.download(context, release!!.apkUrl)
                                    AppUpdater.install(context, apk)
                                    status = "فایل دریافت شد؛ مراحل نصب را در پنجره اندروید تأیید کن."
                                } catch (e: Exception) {
                                    status = "دانلود یا اجرای نصب ناموفق بود؛ دوباره تلاش کن."
                                } finally { busy = false }
                            }
                        }
                    }
                ) { Text("دانلود و نصب") }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if (showInstallDialog) {
        AlertDialog(
            onDismissRequest = { showInstallDialog = false },
            title = { Text("نسخه جدید موجود است") },
            text = { Text("نسخه ${release?.versionName} آماده نصب است. پس از دانلود، اندروید تأیید نصب را نمایش می‌دهد.") },
            confirmButton = { TextButton(onClick = { showInstallDialog = false }) { Text("متوجه شدم") } },
            containerColor = Color(0xFF1B2940),
            titleContentColor = Color(0xFFF4F7FC),
            textContentColor = Color(0xFFF4F7FC)
        )
    }
}
