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
        val read = checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        val write = if (Build.VERSION.SDK_INT <= 28)
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED else true
        read && write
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
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            val permissions = if (Build.VERSION.SDK_INT <= 28)
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            ActivityCompat.requestPermissions(this, permissions, 501)
        }
    }

    private fun openAppStorageSettings(packageName: String) {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun GriffinApp() {
        var theme by remember { mutableStateOf(AppThemePreset.OCEAN_DARK) }
        var page by remember { mutableIntStateOf(0) }
        var scanning by remember { mutableStateOf(false) }
        var scanDone by remember { mutableStateOf(false) }
        var scanItems by remember { mutableStateOf<List<ScanItem>>(emptyList()) }
        var selectedFiles by remember { mutableStateOf<Set<File>>(emptySet()) }
        var scanMessage by remember { mutableStateOf("") }
        var cleanMessage by remember { mutableStateOf("") }
        var showCleanConfirm by remember { mutableStateOf(false) }
        var installedApps by remember { mutableStateOf<List<android.content.pm.ApplicationInfo>>(emptyList()) }
        val scope = rememberCoroutineScope()
        val storage = remember { Environment.getExternalStorageDirectory() }
        val stats = remember(accessGranted, page, scanDone) { android.os.StatFs(storage.path) }
        val total = stats.totalBytes.coerceAtLeast(1L)
        val used = (total - stats.availableBytes).coerceAtLeast(0L)

        GriffinTheme(theme) {
            Scaffold(
                topBar = {
                    TopAppBar(title = {
                        Column {
                            Text("Griffin")
                            Text("CLEANING APP", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary)
                        }
                    })
                },
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(selected = page == 0, onClick = { page = 0 }, icon = { Text("⌂") }, label = { Text("الرئيسية") })
                        NavigationBarItem(selected = page == 1, onClick = {
                            page = 1
                            installedApps = try {
                                @Suppress("DEPRECATION")
                                packageManager.getInstalledApplications(0).filter { it.packageName != packageName }
                                    .sortedBy { packageManager.getApplicationLabel(it).toString().lowercase() }
                            } catch (_: Exception) { emptyList() }
                        }, icon = { Text("▦") }, label = { Text("الأدوات") })
                        NavigationBarItem(selected = page == 2, onClick = { page = 2 }, icon = { Text("⚙") }, label = { Text("الإعدادات") })
                    }
                }
            ) { padding ->
                when (page) {
                    0 -> LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("مساحة التخزين", style = MaterialTheme.typography.titleLarge)
                                    Text("المستخدم: ${Formatter.formatFileSize(this@MainActivity, used)}")
                                    Text("المتاح: ${Formatter.formatFileSize(this@MainActivity, stats.availableBytes)}")
                                    LinearProgressIndicator(progress = { used.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("فحص الملفات المؤقتة", style = MaterialTheme.typography.titleLarge)
                                    Text("يفحص Griffin الملفات المؤقتة المعروفة في مساحة التخزين المشتركة. لا يحذف شيئاً أثناء الفحص.")
                                    Button(
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = !scanning,
                                        onClick = {
                                            if (!accessGranted) requestStorageAccess()
                                            else scope.launch {
                                                scanning = true
                                                scanDone = false
                                                selectedFiles = emptySet()
                                                try {
                                                    scanItems = withContext(Dispatchers.IO) {
                                                        SystemCleanerEngine().scan(storage, System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000)
                                                    }
                                                    scanDone = true
                                                    scanMessage = "اكتمل الفحص: ${scanItems.size} ملفاً مؤقتاً."
                                                } catch (e: Exception) {
                                                    scanMessage = "تعذر الفحص: ${e.localizedMessage ?: "خطأ غير معروف"}"
                                                } finally { scanning = false }
                                            }
                                        }
                                    ) { Text(if (scanning) "جارٍ الفحص…" else "ابدأ الفحص") }
                                    if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
                                    if (scanMessage.isNotBlank()) Text(scanMessage)
                                    if (scanDone) OutlinedButton(onClick = { page = 1 }, modifier = Modifier.fillMaxWidth()) {
                                        Text("عرض النتائج والملفات")
                                    }
                                }
                            }
                        }
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("إدارة التطبيقات", style = MaterialTheme.typography.titleLarge)
                                    Text("يمكن فتح إعدادات أي تطبيق لمراجعة مساحة التخزين ومسح بياناته يدوياً بموافقتك.")
                                    Button(onClick = { page = 1; installedApps = try {
                                        @Suppress("DEPRECATION")
                                        packageManager.getInstalledApplications(0).filter { it.packageName != packageName }
                                    } catch (_: Exception) { emptyList() } }, modifier = Modifier.fillMaxWidth()) {
                                        Text("عرض التطبيقات المثبتة")
                                    }
                                }
                            }
                        }
                        item {
                            if (!accessGranted) OutlinedCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("يلزم منح إذن الوصول إلى الملفات")
                                    Button(onClick = { requestStorageAccess() }) { Text("فتح إعدادات الإذن") }
                                }
                            }
                        }
                    }
                    1 -> LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { Text("الأدوات", style = MaterialTheme.typography.headlineMedium) }
                        item { Text("نتائج الملفات المؤقتة", style = MaterialTheme.typography.titleMedium) }
                        if (scanItems.isEmpty()) item { Text(if (scanDone) "لم يتم العثور على ملفات مؤقتة مطابقة." else "لم يتم إجراء فحص بعد.") }
                        items(scanItems) { item ->
                            val checked = selectedFiles.contains(item.file)
                            Card(Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Checkbox(checked = checked, onCheckedChange = { on ->
                                        selectedFiles = if (on) selectedFiles + item.file else selectedFiles - item.file
                                    })
                                    Column(Modifier.weight(1f)) {
                                        Text(item.file.name, style = MaterialTheme.typography.bodyMedium)
                                        Text(item.file.parent ?: "", style = MaterialTheme.typography.labelSmall)
                                        Text(Formatter.formatFileSize(this@MainActivity, item.sizeBytes), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                        if (scanItems.isNotEmpty()) item {
                            Button(onClick = { showCleanConfirm = true }, enabled = selectedFiles.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                                Text("حذف الملفات المحددة (${selectedFiles.size})")
                            }
                        }
                        item { Divider(); Text("التطبيقات المثبتة", style = MaterialTheme.typography.titleLarge) }
                        if (installedApps.isEmpty()) item { Text("تعذر تحميل التطبيقات أو لا توجد نتائج.") }
                        items(installedApps, key = { it.packageName }) { app ->
                            ListItem(
                                headlineContent = { Text(packageManager.getApplicationLabel(app).toString()) },
                                supportingContent = { Text(app.packageName) },
                                trailingContent = { TextButton(onClick = { openAppStorageSettings(app.packageName) }) { Text("التخزين") } }
                            )
                            Divider()
                        }
                        item {
                            Text("من صفحة معلومات التطبيق في Android يمكنك اختيار التخزين ثم مسح البيانات أو ذاكرة التخزين المؤقت. لا يسمح Android للتطبيقات العادية بمسح بيانات التطبيقات الأخرى بصمت.")
                        }
                    }
                    else -> LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        item { Text("الإعدادات", style = MaterialTheme.typography.headlineMedium) }
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("صلاحيات التخزين", style = MaterialTheme.typography.titleLarge)
                                    Text(if (accessGranted) "إذن الوصول الواسع إلى الملفات: ممنوح" else "إذن الوصول الواسع إلى الملفات: غير ممنوح")
                                    Button(onClick = { requestStorageAccess() }, modifier = Modifier.fillMaxWidth()) {
                                        Text("إدارة إذن الوصول إلى التخزين")
                                    }
                                    Text("Android 13+ يستخدم أيضاً أذونات الصور والفيديو والصوت عند الوصول الانتقائي. إذن إدارة كل الملفات هو إذن خاص يجب تفعيله يدوياً من إعدادات النظام.")
                                }
                            }
                        }
                        item { Text("المظهر", style = MaterialTheme.typography.titleLarge) }
                        items(AppThemePreset.entries.toList()) { preset ->
                            FilterChip(selected = theme == preset, onClick = { theme = preset }, label = {
                                Text(when (preset) {
                                    AppThemePreset.EMERALD_LIGHT -> "Emerald"
                                    AppThemePreset.OCEAN_DARK -> "Ocean"
                                    AppThemePreset.AMBER_WARM -> "Amber"
                                    AppThemePreset.CRIMSON_CONTRAST -> "Crimson"
                                })
                            })
                        }
                    }
                }
            }
            if (showCleanConfirm) {
                AlertDialog(
                    onDismissRequest = { showCleanConfirm = false },
                    title = { Text("تأكيد حذف الملفات") },
                    text = { Text("سيتم حذف ${selectedFiles.size} ملفاً مؤقتاً حددتها بنفسك. لا يمكن التراجع عن الحذف.") },
                    confirmButton = {
                        TextButton(onClick = {
                            showCleanConfirm = false
                            scope.launch {
                                val targets = selectedFiles.toList()
                                val deleted = withContext(Dispatchers.IO) { targets.count { it.isFile && it.delete() } }
                                scanItems = scanItems.filterNot { selectedFiles.contains(it.file) }
                                selectedFiles = emptySet()
                                scanMessage = "تم حذف $deleted من الملفات المحددة."
                                cleanMessage = scanMessage
                            }
                        }) { Text("حذف") }
                    },
                    dismissButton = { TextButton(onClick = { showCleanConfirm = false }) { Text("إلغاء") } }
                )
            }
        }
    }
}
