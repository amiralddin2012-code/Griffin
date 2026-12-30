package com.xcleaner.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import com.xcleaner.app.core.engine.SystemCleanerEngine
import com.xcleaner.app.core.model.AppThemePreset
import com.xcleaner.app.core.model.ScanItem
import com.xcleaner.app.ui.theme.GriffinTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    private var accessGranted by mutableStateOf(false)

    private fun hasStorageAccess(): Boolean = if (Build.VERSION.SDK_INT >= 30) {
        Environment.isExternalStorageManager()
    } else {
        checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        accessGranted = hasStorageAccess()
        setContent { GriffinApp() }
    }

    override fun onResume() {
        super.onResume()
        accessGranted = hasStorageAccess()
    }

    private fun requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            ActivityCompat.requestPermissions(this,
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 501)
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun GriffinApp() {
        var theme by remember { mutableStateOf(AppThemePreset.OCEAN_DARK) }
        var page by remember { mutableStateOf(0) }
        var scanning by remember { mutableStateOf(false) }
        var scanDone by remember { mutableStateOf(false) }
        var scanItems by remember { mutableStateOf<List<ScanItem>>(emptyList()) }
        var scanMessage by remember { mutableStateOf("") }
        var cleanMessage by remember { mutableStateOf("") }
        var showCleanConfirm by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val storage = remember { Environment.getExternalStorageDirectory() }
        val stats = remember(accessGranted, page, scanDone) {
            android.os.StatFs(storage.path)
        }
        val total = stats.totalBytes.coerceAtLeast(1L)
        val used = (total - stats.availableBytes).coerceAtLeast(0L)

        GriffinTheme(theme) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text("Griffin")
                                Text("CLEANING APP", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    )
                },
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(selected = page == 0, onClick = { page = 0 },
                            icon = { Text("⌂") }, label = { Text("الرئيسية") })
                        NavigationBarItem(selected = page == 1, onClick = { page = 1 },
                            icon = { Text("⚒") }, label = { Text("الأدوات") })
                        NavigationBarItem(selected = page == 2, onClick = { page = 2 },
                            icon = { Text("⚙") }, label = { Text("الإعدادات") })
                    }
                }
            ) { padding ->
                when (page) {
                    0 -> LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("حالة مساحة التخزين", style = MaterialTheme.typography.titleLarge)
                                    Text("المستخدم: ${Formatter.formatFileSize(this@MainActivity, used)}")
                                    Text("المتاح: ${Formatter.formatFileSize(this@MainActivity, stats.availableBytes)}")
                                    LinearProgressIndicator(progress = { used.toFloat() / total.toFloat() },
                                        modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("الفحص والتنظيف", style = MaterialTheme.typography.titleLarge)
                                    Text("افحص المجلدات المشتركة بحثاً عن ملفات مؤقتة معروفة. لن تُحذف ملفاتك أثناء الفحص.")
                                    Button(
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = !scanning,
                                        onClick = {
                                            if (!accessGranted) requestStorageAccess()
                                            else scope.launch {
                                                scanning = true
                                                scanDone = false
                                                scanMessage = ""
                                                try {
                                                    scanItems = withContext(Dispatchers.IO) {
                                                        SystemCleanerEngine().scan(storage,
                                                            System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000)
                                                    }
                                                    scanDone = true
                                                    val bytes = scanItems.sumOf { it.sizeBytes }
                                                    scanMessage = "اكتمل الفحص: ${scanItems.size} ملفاً مرشحاً، ${Formatter.formatFileSize(this@MainActivity, bytes)}."
                                                } catch (e: Exception) {
                                                    scanMessage = "تعذر إكمال الفحص: ${e.localizedMessage ?: "خطأ غير معروف"}"
                                                } finally { scanning = false }
                                            }
                                        }
                                    ) { Text(if (scanning) "جارٍ الفحص…" else "فحص الملفات المؤقتة") }
                                    if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
                                    if (scanMessage.isNotBlank()) Text(scanMessage)
                                    if (scanDone && scanItems.isNotEmpty()) {
                                        OutlinedButton(onClick = { page = 1 }, modifier = Modifier.fillMaxWidth()) {
                                            Text("عرض نتائج الفحص")
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("تحسين آمن", style = MaterialTheme.typography.titleLarge)
                                    Text("يمكن لـ Griffin تنظيف ذاكرته المؤقتة الخاصة فقط. لا يستطيع Android السماح للتطبيق بحذف ذاكرة التطبيقات الأخرى تلقائياً.")
                                    Button(onClick = { showCleanConfirm = true }, modifier = Modifier.fillMaxWidth()) {
                                        Text("تنظيف ذاكرة Griffin")
                                    }
                                    if (cleanMessage.isNotBlank()) Text(cleanMessage)
                                }
                            }
                        }
                        item {
                            if (!accessGranted) {
                                OutlinedCard(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("إذن الوصول إلى الملفات مطلوب للفحص")
                                        Button(onClick = { requestStorageAccess() }) { Text("منح الإذن") }
                                    }
                                }
                            }
                        }
                    }
                    1 -> LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item { Text("الأدوات", style = MaterialTheme.typography.headlineMedium) }
                        item {
                            OutlinedCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("نتائج فحص الملفات المؤقتة", style = MaterialTheme.typography.titleMedium)
                                    Text(if (scanDone) "${scanItems.size} ملفاً" else "لم يتم إجراء فحص بعد")
                                    Text("لا يتم حذف أي ملف من هذه القائمة تلقائياً.")
                                }
                            }
                        }
                        items(scanItems.take(250)) { item ->
                            ListItem(
                                headlineContent = { Text(item.file.name) },
                                supportingContent = { Text(item.file.parent ?: "") },
                                trailingContent = { Text(Formatter.formatFileSize(this@MainActivity, item.sizeBytes)) }
                            )
                            Divider()
                        }
                        if (scanItems.size > 250) item { Text("يتم عرض أول 250 نتيجة فقط من أصل ${scanItems.size}.") }
                    }
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item { Text("الإعدادات", style = MaterialTheme.typography.headlineMedium) }
                        item {
                            Text("المظهر", style = MaterialTheme.typography.titleLarge)
                            Text("اختر أحد المظاهر الأربعة.")
                        }
                        items(AppThemePreset.entries.toList()) { preset ->
                            FilterChip(
                                selected = theme == preset,
                                onClick = { theme = preset },
                                label = { Text(when (preset) {
                                    AppThemePreset.EMERALD_LIGHT -> "Emerald"
                                    AppThemePreset.OCEAN_DARK -> "Ocean"
                                    AppThemePreset.AMBER_WARM -> "Amber"
                                    AppThemePreset.CRIMSON_CONTRAST -> "Crimson"
                                }) }
                            )
                        }
                        item {
                            OutlinedButton(onClick = { requestStorageAccess() }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (accessGranted) "إدارة إذن الملفات" else "منح إذن الوصول للملفات")
                            }
                        }
                        item {
                            Text("الإصدار 1.0.0 • Griffin Cleaning App",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (showCleanConfirm) {
                AlertDialog(
                    onDismissRequest = { showCleanConfirm = false },
                    title = { Text("تنظيف ذاكرة Griffin؟") },
                    text = { Text("سيتم حذف الملفات المؤقتة الخاصة بهذا التطبيق فقط. لن تُحذف صورك أو مستنداتك أو ملفات التطبيقات الأخرى.") },
                    confirmButton = {
                        TextButton(onClick = {
                            showCleanConfirm = false
                            scope.launch {
                                val before = cacheBytes(cacheDir) + (externalCacheDir?.let { cacheBytes(it) } ?: 0L)
                                withContext(Dispatchers.IO) {
                                    cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                                    externalCacheDir?.listFiles()?.forEach { it.deleteRecursively() }
                                }
                                val after = cacheBytes(cacheDir) + (externalCacheDir?.let { cacheBytes(it) } ?: 0L)
                                cleanMessage = "تم تنظيف ذاكرة Griffin وتحرير نحو ${Formatter.formatFileSize(this@MainActivity, (before - after).coerceAtLeast(0L))}."
                            }
                        }) { Text("تنظيف") }
                    },
                    dismissButton = { TextButton(onClick = { showCleanConfirm = false }) { Text("إلغاء") } }
                )
            }
        }
    }

    private fun cacheBytes(dir: File): Long =
        if (!dir.exists()) 0L else dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
