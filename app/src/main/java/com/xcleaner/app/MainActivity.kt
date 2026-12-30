package com.xcleaner.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.app.TimePickerDialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.util.Size
import android.os.Environment
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import com.xcleaner.app.core.engine.SystemCleanerEngine
import com.xcleaner.app.core.engine.ScanMode
import com.xcleaner.app.core.engine.AutomaticCleanup
import com.xcleaner.app.core.model.AppThemePreset
import com.xcleaner.app.core.model.ScanItem
import com.xcleaner.app.ui.theme.GriffinTheme
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    private var accessGranted by mutableStateOf(false)
    private fun hasStorageAccess() = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
            (Build.VERSION.SDK_INT > 28 || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED)
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); accessGranted = hasStorageAccess(); setContent { GriffinApp() } }
    override fun onResume() { super.onResume(); accessGranted = hasStorageAccess() }
    private fun requestUsageAccess() { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
    private fun requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try { startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))) }
            catch (_: Exception) { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        } else ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), 501)
    }
    private fun openExternal(url: String) { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    private fun shareApp() {
        val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "جرّب تطبيق Griffin لتنظيف وإدارة الملفات.") }
        startActivity(Intent.createChooser(send, "مشاركة Griffin"))
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable private fun GriffinApp() {
        var theme by remember { mutableStateOf(AppThemePreset.OCEAN_DARK) }
        var page by remember { mutableIntStateOf(0) }
        var scanning by remember { mutableStateOf(false) }
        var scanMode by remember { mutableStateOf(ScanMode.ALL) }
        var scanItems by remember { mutableStateOf<List<ScanItem>>(emptyList()) }
        var trashItems by remember { mutableStateOf<List<File>>(emptyList()) }
        var selected by remember { mutableStateOf<Set<File>>(emptySet()) }
        var selectedCategory by remember { mutableStateOf("الكل") }
        var message by remember { mutableStateOf("") }
        var showDeleteDialog by remember { mutableStateOf(false) }
        var permanent by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val root = remember { Environment.getExternalStorageDirectory() }
        val engine = remember { SystemCleanerEngine() }
        val stats = remember(page, accessGranted) { android.os.StatFs(root.path) }
        val total = stats.totalBytes.coerceAtLeast(1L)
        val used = (total - stats.availableBytes).coerceAtLeast(0L)
        val categories = listOf("الكل","صور","فيديو","صوت وموسيقى","مستندات","أرشيفات","تطبيقات","مؤقت")
        val shown = scanItems.filter { selectedCategory == "الكل" || it.reason == selectedCategory }

        GriffinTheme(theme) {
            Scaffold(topBar = { TopAppBar(title = { Column { Text("Griffin"); Text("CLEANING APP", style = MaterialTheme.typography.labelSmall) } }) },
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(page == 0, { page = 0 }, { Text("⌂") }, label = { Text("الرئيسية") })
                        NavigationBarItem(page == 1, { page = 1; scope.launch { trashItems = engine.listTrash(root) } }, { Text("▦") }, label = { Text("الملفات") })
                        NavigationBarItem(page == 2, { page = 2 }, { Text("⚙") }, label = { Text("الإعدادات") })
                    }
                }) { padding ->
                when (page) {
                    0 -> LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
                                Text("مساحة التخزين", style = MaterialTheme.typography.titleLarge)
                                Text("المستخدم: ${Formatter.formatFileSize(this@MainActivity, used)}")
                                Text("المتاح: ${Formatter.formatFileSize(this@MainActivity, stats.availableBytes)}")
                                LinearProgressIndicator(progress = { used.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                            } }
                        }
                        item {
                            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("البحث والفحص الشامل", style = MaterialTheme.typography.titleLarge)
                                Text("اختر نوع الفحص: شامل، وسائط، مستندات، تطبيقات، ملفات كبيرة، قديمة أو فارغة.")
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilterChip(scanMode == ScanMode.ALL, { scanMode = ScanMode.ALL }, { Text("شامل") })
                                        FilterChip(scanMode == ScanMode.MEDIA, { scanMode = ScanMode.MEDIA }, { Text("وسائط") })
                                        FilterChip(scanMode == ScanMode.DOCUMENTS, { scanMode = ScanMode.DOCUMENTS }, { Text("مستندات") })
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilterChip(scanMode == ScanMode.INSTALLERS, { scanMode = ScanMode.INSTALLERS }, { Text("ملفات APK") })
                                        FilterChip(scanMode == ScanMode.LARGE, { scanMode = ScanMode.LARGE }, { Text("كبيرة +100MB") })
                                        FilterChip(scanMode == ScanMode.OLD, { scanMode = ScanMode.OLD }, { Text("قديمة +180 يوم") })
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilterChip(scanMode == ScanMode.EMPTY, { scanMode = ScanMode.EMPTY }, { Text("فارغة") })
                                        FilterChip(scanMode == ScanMode.TEMP, { scanMode = ScanMode.TEMP }, { Text("مؤقتة") })
                                    }
                                }
                                Button(enabled = !scanning, modifier = Modifier.fillMaxWidth(), onClick = {
                                    if (!accessGranted) requestStorageAccess() else scope.launch {
                                        scanning = true; message = ""; selected = emptySet()
                                        try { scanItems = engine.scan(root, mode = scanMode); message = "اكتمل الفحص: ${scanItems.size} ملفاً قابلاً للمراجعة." }
                                        catch (e: Exception) { message = "تعذر الفحص: ${e.localizedMessage}" }
                                        finally { scanning = false }
                                    }
                                }) { Text(if (scanning) "جارٍ الفحص…" else "ابدأ الفحص الشامل") }
                                if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
                                if (message.isNotBlank()) Text(message)
                                if (!accessGranted) OutlinedButton(onClick = { requestStorageAccess() }) { Text("منح إذن الوصول للتخزين") }
                                if (scanItems.isNotEmpty()) OutlinedButton(onClick = { page = 1 }) { Text("استعراض النتائج") }
                            } }
                        }
                        item {
                            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("سلة محذوفات Griffin", style = MaterialTheme.typography.titleLarge)
                                Text("استعادة الملفات أو حذفها نهائياً.")
                                OutlinedButton(onClick = { page = 1; scope.launch { trashItems = engine.listTrash(root) } }) { Text("فتح سلة المهملات") }
                            } }
                        }
                    }
                    1 -> LazyColumn(Modifier.fillMaxSize().padding(padding).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { Text("الملفات", style = MaterialTheme.typography.headlineMedium) }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(selectedCategory == "الكل", { selectedCategory = "الكل" }, { Text("الكل") })
                                FilterChip(selectedCategory == "صور", { selectedCategory = "صور" }, { Text("صور") })
                                FilterChip(selectedCategory == "فيديو", { selectedCategory = "فيديو" }, { Text("فيديو") })
                            }
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(selectedCategory == "صوت وموسيقى", { selectedCategory = "صوت وموسيقى" }, { Text("صوت") })
                                FilterChip(selectedCategory == "مؤقت", { selectedCategory = "مؤقت" }, { Text("مؤقت") })
                                TextButton(onClick = { selectedCategory = "الكل"; scope.launch { trashItems = engine.listTrash(root) } }) { Text("السلة") }
                            }
                        }
                        item { Text("نتائج الفحص: ${shown.size} ملف", style = MaterialTheme.typography.titleMedium) }
                        items(shown.take(3000), key = { it.file.absolutePath }) { item ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(selected.contains(item.file), { on -> selected = if (on) selected + item.file else selected - item.file })
                                Column(Modifier.weight(1f)) {
                                    MediaThumbnail(item.file)
                                    Text(item.file.name, maxLines = 1)
                                    Text("${item.reason} • ${Formatter.formatFileSize(this@MainActivity, item.sizeBytes)}", style = MaterialTheme.typography.labelSmall)
                                    Text(item.file.parent ?: "", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Divider()
                        }
                        item {
                            Button(enabled = selected.isNotEmpty(), onClick = { permanent = false; showDeleteDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("نقل المحدد إلى السلة (${selected.size})") }
                            OutlinedButton(enabled = selected.isNotEmpty(), onClick = { permanent = true; showDeleteDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("حذف نهائي للمحدد") }
                        }
                        item { Divider(); Text("سلة المهملات", style = MaterialTheme.typography.titleLarge) }
                        if (trashItems.isEmpty()) item { Text("السلة فارغة") }
                        items(trashItems, key = { it.absolutePath }) { file ->
                            ListItem(headlineContent = { Text(file.name.substringAfter("_", file.name), maxLines = 1) },
                                supportingContent = { Text(Formatter.formatFileSize(this@MainActivity, file.length())) },
                                trailingContent = { Row {
                                    TextButton(onClick = { scope.launch { if (engine.restoreFromTrash(root,file)) trashItems = engine.listTrash(root) } }) { Text("استعادة") }
                                    TextButton(onClick = { scope.launch { engine.deletePermanently(file); trashItems = engine.listTrash(root) } }) { Text("نهائي") }
                                } })
                        }
                    }
                    else -> LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item { Text("الإعدادات", style = MaterialTheme.typography.headlineMedium) }
                        item { Text(if (accessGranted) "إذن إدارة الملفات: مفعّل" else "إذن إدارة الملفات: غير مفعّل") }
                        item { Button(onClick = { requestStorageAccess() }, modifier = Modifier.fillMaxWidth()) { Text("إدارة صلاحيات التخزين والوصول للملفات") } }
                        item { Text("صلاحية بيانات الاستخدام اختيارية وتُمنح من إعدادات أندرويد، ولا تمنح Griffin صلاحيات مدير مطلقة.") }
                        item { OutlinedButton(onClick = { requestUsageAccess() }, modifier = Modifier.fillMaxWidth()) { Text("فتح إعدادات صلاحية بيانات الاستخدام") } }
                        item { Text("المظهر", style = MaterialTheme.typography.titleLarge) }
                        items(AppThemePreset.entries.toList()) { p -> FilterChip(theme == p, { theme = p }, { Text(p.name) }) }
                        item { Divider(); Text("التنظيف المجدول", style = MaterialTheme.typography.titleLarge) }
                        item { Text("ينظف Griffin الملفات المؤقتة القديمة التي يمكن الوصول إليها فقط. لا يحذف صورك أو محادثاتك أو بيانات التطبيقات الخاصة تلقائياً.") }
                        item { Button(onClick = { TimePickerDialog(this@MainActivity, { _, h, m -> AutomaticCleanup.schedule(this@MainActivity,h,m); message = "تم ضبط التنظيف اليومي على %02d:%02d".format(h,m) }, 3, 0, true).show() }, modifier = Modifier.fillMaxWidth()) { Text("تحديد وقت التنظيف اليومي") } }
                        item { OutlinedButton(onClick = { AutomaticCleanup.cancel(this@MainActivity); message = "تم إلغاء الجدولة" }, modifier = Modifier.fillMaxWidth()) { Text("إلغاء التنظيف المجدول") } }
                        item { Text(message) }
                        item { Divider(); Text("تنظيف بيانات التطبيقات", style = MaterialTheme.typography.titleLarge) }
                        item { Text("أندرويد لا يسمح بمسح بيانات التطبيقات الأخرى بصمت. افتح صفحة التطبيق لمسح ذاكرة التخزين المؤقت أو البيانات يدوياً.") }
                        item { OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:com.whatsapp"))) }, modifier = Modifier.fillMaxWidth()) { Text("إدارة مساحة واتساب") } }
                        item { OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:org.telegram.messenger"))) }, modifier = Modifier.fillMaxWidth()) { Text("إدارة مساحة تلجرام") } }
                        item { OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_APPLICATION_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) { Text("إدارة جميع التطبيقات") } }
                        item { Divider(); Text("حول Griffin", style = MaterialTheme.typography.titleLarge) }
                        item { OutlinedButton(onClick = { openExternal("market://details?id=$packageName") }, modifier = Modifier.fillMaxWidth()) { Text("👍 أعجبني التطبيق") } }
                        item { OutlinedButton(onClick = { shareApp() }, modifier = Modifier.fillMaxWidth()) { Text("مشاركة التطبيق") } }
                        item { OutlinedButton(onClick = { openExternal("mailto:pointtech91@gmail.com?subject=Griffin%20Support") }, modifier = Modifier.fillMaxWidth()) { Text("اتصل بنا") } }
                        item { OutlinedButton(onClick = { openExternal("https://www.buymeacoffee.com/") }, modifier = Modifier.fillMaxWidth()) { Text("تبرع لنا") } }
                    }
                }
            }
            if (showDeleteDialog) AlertDialog(
                onDismissRequest = { showDeleteDialog = false },
                title = { Text(if (permanent) "تأكيد الحذف النهائي" else "نقل إلى سلة المهملات") },
                text = { Text(if (permanent) "سيتم حذف ${selected.size} ملفاً نهائياً ولا يمكن استعادتها." else "سيتم نقل ${selected.size} ملفاً إلى سلة Griffin ويمكن استعادتها لاحقاً.") },
                confirmButton = { TextButton(onClick = {
                    showDeleteDialog = false
                    scope.launch {
                        val targets = selected.toList()
                        val done = if (permanent) targets.count { it.delete() } else targets.count { engine.moveToTrash(root,it) }
                        scanItems = scanItems.filterNot { selected.contains(it.file) }; selected = emptySet()
                        trashItems = engine.listTrash(root); message = "تم تنفيذ العملية على $done ملفاً."
                    }
                }) { Text("تأكيد") } },
                dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("إلغاء") } }
            )
        }
    }
}
