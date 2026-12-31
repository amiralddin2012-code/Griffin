package com.xcleaner.app

import android.Manifest
import android.app.TimePickerDialog
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import com.xcleaner.app.core.engine.AutomaticCleanup
import com.xcleaner.app.core.engine.ScanMode
import com.xcleaner.app.core.engine.SystemCleanerEngine
import com.xcleaner.app.core.model.AppThemePreset
import com.xcleaner.app.core.model.ScanItem
import com.xcleaner.app.ui.theme.GriffinTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    private var accessGranted by mutableStateOf(false)
    private var usageAccessState by mutableStateOf(false)
    private var batteryExemptState by mutableStateOf(false)
    private var notificationsGranted by mutableStateOf(false)
    private fun hasStorageAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
            (Build.VERSION.SDK_INT > 28 || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        accessGranted=hasStorageAccess()
        usageAccessState=usageAccessGranted()
        batteryExemptState=isIgnoringBatteryOptimizations()
        notificationsGranted=Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED
        setContent { GriffinApp() }
    }
    override fun onResume() {
        super.onResume()
        val storageNow=hasStorageAccess()
        val usageNow=usageAccessGranted()
        if(storageNow && !accessGranted) Toast.makeText(this,"تم منح صلاحية الوصول إلى الملفات بنجاح",Toast.LENGTH_SHORT).show()
        if(usageNow && !usageAccessState) Toast.makeText(this,"تم منح صلاحية إحصاءات الاستخدام بنجاح",Toast.LENGTH_SHORT).show()
        accessGranted=storageNow
        usageAccessState=usageNow
        batteryExemptState=isIgnoringBatteryOptimizations()
        notificationsGranted=Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !notificationsGranted) {
            ActivityCompat.requestPermissions(this,arrayOf(Manifest.permission.POST_NOTIFICATIONS),502)
        } else Toast.makeText(this,"إذن الإشعارات مفعّل بالفعل أو غير مطلوب على هذا الإصدار",Toast.LENGTH_SHORT).show()
    }

    private fun requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try { startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:$packageName"))) }
            catch (_:Exception) { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        } else ActivityCompat.requestPermissions(this,arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE,Manifest.permission.WRITE_EXTERNAL_STORAGE),501)
    }
    private fun donate() = runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://www.buymeacoffee.com/"))) }.onFailure { Toast.makeText(this,"تعذر فتح موقع Buy Me a Coffee",Toast.LENGTH_LONG).show() }
    private fun shareApp() {
        val send=Intent(Intent.ACTION_SEND).apply{type="text/plain";putExtra(Intent.EXTRA_TEXT,"Griffin — منظف ومدير ملفات مجاني بدون إعلانات أو مشتريات.")}
        startActivity(Intent.createChooser(send,"مشاركة Griffin"))
    }
    private fun openUsageAccess()=startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    private fun openBackgroundSettings() {
        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName"))) }
            .onFailure { Toast.makeText(this,"تعذر فتح إعدادات التطبيق",Toast.LENGTH_LONG).show() }
    }
    private fun isIgnoringBatteryOptimizations():Boolean =
        Build.VERSION.SDK_INT < 23 || (getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)
    private fun requestBatteryExemption() {
        if (Build.VERSION.SDK_INT < 23 || isIgnoringBatteryOptimizations()) {
            Toast.makeText(this,"السماح باستثناء تحسين البطارية مفعّل بالفعل",Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            startActivity(Intent("android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",Uri.parse("package:$packageName")))
        }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                .onFailure { Toast.makeText(this,"تعذر فتح إعدادات البطارية",Toast.LENGTH_LONG).show() }
        }
    }
    private fun openBatterySettings() {
        val actions=listOf("android.intent.action.POWER_USAGE_SUMMARY","android.settings.BATTERY_SETTINGS",Settings.ACTION_SETTINGS)
        val target=actions.firstOrNull { action -> Intent(action).resolveActivity(packageManager)!=null }
        if(target==null) Toast.makeText(this,"تعذر فتح إعدادات البطارية على هذا الجهاز",Toast.LENGTH_LONG).show()
        else runCatching { startActivity(Intent(target)) }.onFailure {
            Toast.makeText(this,"تعذر فتح إعدادات البطارية",Toast.LENGTH_LONG).show()
        }
    }
    private fun usageAccessGranted():Boolean {
        val appOps=getSystemService(APP_OPS_SERVICE) as android.app.AppOpsManager
        @Suppress("DEPRECATION")
        return appOps.checkOpNoThrow("android:get_usage_stats",android.os.Process.myUid(),packageName)==android.app.AppOpsManager.MODE_ALLOWED
    }
    private fun recentAppUsage():List<UsageStats> {
        val manager=getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
        val now=System.currentTimeMillis()
        return manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY,now-86400000L,now).orEmpty()
            .filter{it.totalTimeInForeground>0 && it.packageName!=packageName}.sortedByDescending{it.totalTimeInForeground}.take(15)
    }
    private fun installedApps():List<ApplicationInfo> =
        packageManager.getInstalledApplications(PackageManager.GET_META_DATA).filter{it.packageName!=packageName}
            .sortedBy{packageManager.getApplicationLabel(it).toString().lowercase()}

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable private fun GriffinApp() {
        val prefs=remember{getSharedPreferences("griffin_settings",MODE_PRIVATE)}
        var language by remember{mutableStateOf(prefs.getString("language","ar")?:"ar")}
        var theme by remember{mutableStateOf(runCatching{AppThemePreset.valueOf(prefs.getString("theme",AppThemePreset.OCEAN_DARK.name)!!)}.getOrDefault(AppThemePreset.OCEAN_DARK))}
        var splash by remember{mutableStateOf(true)}
        var page by remember{mutableIntStateOf(0)}
        var scanning by remember{mutableStateOf(false)}
        var progress by remember{mutableIntStateOf(0)}
        var scanMode by remember{mutableStateOf(ScanMode.CLEANUP)}
        var results by remember{mutableStateOf<List<ScanItem>>(emptyList())}
        var selected by remember{mutableStateOf<Set<File>>(emptySet())}
        var filter by remember{mutableStateOf("الكل")}
        var message by remember{mutableStateOf("")}
        var trash by remember{mutableStateOf<List<File>>(emptyList())}
        var usage by remember{mutableStateOf<List<UsageStats>>(emptyList())}
        var apps by remember{mutableStateOf<List<ApplicationInfo>>(emptyList())}
        var languageDialog by remember{mutableStateOf(false)}
        var themeDialog by remember{mutableStateOf(false)}
        var deleteDialog by remember{mutableStateOf(false)}
        var uninstallTarget by remember{mutableStateOf<ApplicationInfo?>(null)}
        var permanent by remember{mutableStateOf(false)}
        val ar=language=="ar"
        fun t(a:String,e:String)=if(ar)a else e
        val scope=rememberCoroutineScope()
        val root=remember{Environment.getExternalStorageDirectory()}
        val engine=remember{SystemCleanerEngine()}
        val stats=remember(page,accessGranted){android.os.StatFs(root.path)}
        val total=stats.totalBytes.coerceAtLeast(1L)
        val used=(total-stats.availableBytes).coerceAtLeast(0L)
        val categories=if(scanMode==ScanMode.CLEANUP)
            listOf("الكل","مؤقت","مخلفات","بقايا تطبيقات","مجلدات فارغة","تطبيقات APK","صور مصغرة")
        else listOf("الكل","مؤقت","مخلفات","صور","فيديو","صوت","مستندات","أرشيفات","تطبيقات APK","ملفات أخرى")
        val filtered=results.filter{filter=="الكل" || it.reason.contains(filter,true)}

        fun runScan(mode:ScanMode) {
            if(!hasStorageAccess()){message=t("امنح صلاحية الوصول من بطاقة الصلاحيات أدناه.","Grant storage access from the permissions card below.");page=0;return}
            scanMode=mode;page=1;scanning=true;progress=0;selected=emptySet();filter="الكل";message=""
            scope.launch {
                try { results=engine.scan(root,mode=mode,installedPackageNames=packageManager.getInstalledPackages(0).map{it.packageName}.toSet(),onProgress={progress=it});message=t("اكتمل البحث: ","Search complete: ")+results.size+t(" نتيجة."," results.") }
                catch(e:Exception){message=t("تعذر إكمال البحث: ","Search failed: ")+(e.localizedMessage?:"Unknown error")}
                finally{scanning=false;progress=100}
            }
        }
        fun loadTrash(){scope.launch{trash=engine.listTrash(root)}}
        LaunchedEffect(Unit){delay(7000);splash=false}

        GriffinTheme(theme) {
            if(splash) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.background,MaterialTheme.colorScheme.surface))),contentAlignment=Alignment.Center) {
                    Column(Modifier.fillMaxWidth().padding(28.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(14.dp)) {
                        Image(painterResource(R.drawable.griffin_logo),contentDescription="Griffin",modifier=Modifier.size(132.dp))
                        Text("Griffin",style=MaterialTheme.typography.headlineLarge,fontWeight=FontWeight.ExtraBold,color=MaterialTheme.colorScheme.onBackground)
                        Text(t("دعمك يساعدنا على إبقاء التطبيق مجانياً وبدون إعلانات أو خيارات شراء","Your support keeps Griffin free, ad-free and without in-app purchases"),color=MaterialTheme.colorScheme.onBackground)
                        Text(t("صُنع هذا التطبيق بحب ♥️","Made with love ♥️"),color=MaterialTheme.colorScheme.onBackground)
                        Text("جميع الحقوق محفوظة للمطور ©pointtech",color=MaterialTheme.colorScheme.onBackground)
                        Text("pointtech91@gmail.com",color=MaterialTheme.colorScheme.onBackground)
                        Button(onClick={donate()},modifier=Modifier.fillMaxWidth()){Text(t("تبرع لنا ❤️","Donate ❤️"))}
                        Text(t("سيبدأ التطبيق بعد 7 ثوانٍ","The app will open after 7 seconds"),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onBackground)
                    }
                }
            } else {
                Scaffold(
                    topBar={TopAppBar(title={Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Image(painterResource(R.drawable.griffin_logo),null,Modifier.size(40.dp))
                        Column{Text("Griffin",fontWeight=FontWeight.Bold);Text(t("تنظيف ذكي • مدير الملفات","Smart cleaner • File manager"),style=MaterialTheme.typography.labelSmall)}
                    }},actions={TextButton(onClick={donate()}){Text(t("تبرع ❤️","Donate ❤️"))}})},
                    bottomBar={NavigationBar{
                        NavigationBarItem(selected=page==0,onClick={page=0},icon={Text("⌂")},label={Text(t("الرئيسية","Home"))}
                        )
                        NavigationBarItem(selected=page==1,onClick={page=1},icon={Text("⌕")},label={Text(t("النتائج","Results"))})
                        NavigationBarItem(selected=page==2,onClick={page=2},icon={Text("⚙")},label={Text(t("الإعدادات","Settings"))})
                    }}
                ){padding->
                    when(page){
                        0->LazyColumn(Modifier.fillMaxSize().padding(padding).padding(14.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                            item{
                                Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(22.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer)){
                                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                        Text(t("مساحة التخزين","Storage overview"),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                                        Text(t("المستخدم: ","Used: ")+Formatter.formatFileSize(this@MainActivity,used))
                                        Text(t("المتاح: ","Free: ")+Formatter.formatFileSize(this@MainActivity,stats.availableBytes))
                                        LinearProgressIndicator(progress={(used.toFloat()/total).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
                                    }
                                }
                            }
                            item{
                                Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(22.dp)){
                                    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                        Text(t("الأذونات المطلوبة","Required permissions"),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                                        Text(if(accessGranted)t("الوصول إلى الملفات: مفعّل","File access: granted")else t("الوصول إلى الملفات: مطلوب لبدء الفحص وإدارة الملفات","File access: needed for scanning and file management"))
                                        Button(onClick={page=6},modifier=Modifier.fillMaxWidth()){Text(t("عرض جميع الأذونات وإدارتها","View and manage all permissions"))}
                                        Text(t("تُمنح صلاحية الوصول الواسع من إعدادات Android بقرارك. لا يمكن للتطبيق الوصول إلى مجلدات Android/data الخاصة أو فرض صلاحيات مدير مطلقة.","Broad file access is granted by you in Android Settings. Android/data private app folders and unrestricted administrator privileges are unavailable to ordinary apps."),style=MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            item{Text(t("ماذا تريد أن تفعل؟","What would you like to do?"),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)}
                            item{
                                val tiles=listOf(
                                    Triple("📁",t("مدير الملفات","File manager"),{runScan(ScanMode.FILES)}),
                                    Triple("🔋",t("استهلاك البطارية","Battery usage"),{openBatterySettings()}),
                                    Triple("📦",t("إلغاء تثبيت التطبيقات","Uninstall apps"),{apps=installedApps();page=4}),
                                    Triple("🖼️",t("الصور المكررة","Duplicate photos"),{runScan(ScanMode.DUPLICATES)}),
                                    Triple("🌄",t("صور منخفضة الجودة","Low quality photos"),{runScan(ScanMode.LOW_QUALITY)}),
                                    Triple("🗑️",t("سلة Griffin","Griffin Trash"),{loadTrash();page=5}),
                                )
                                Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                                    tiles.chunked(3).forEach{row->
                                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                            row.forEach{tile->
                                                Card(onClick={tile.third()},modifier=Modifier.weight(1f).height(112.dp),shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant)){
                                                    Column(Modifier.fillMaxSize().padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                                                        Text(tile.first,style=MaterialTheme.typography.headlineMedium)
                                                        Text(tile.second,style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.SemiBold)
                                                    }
                                                }
                                            }
                                            repeat(3-row.size){Spacer(Modifier.weight(1f))}
                                        }
                                    }
                                }
                            }
                            item{
                                Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp)){
                                    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                        Text(t("التنظيف الآمن","Safe cleanup"),fontWeight=FontWeight.Bold)
                                        Text(t("افحص الملفات المؤقتة ومخلفات cache والمصغرات أولاً. راجع النتائج وحدد ما تريد نقله إلى سلة Griffin؛ لن تُحذف ملفاتك الشخصية تلقائياً.","Scan temporary files, cache leftovers and thumbnails first. Review the results and choose what to move to Griffin Trash; personal files are never deleted automatically."))
                                        Button(onClick={runScan(ScanMode.CLEANUP)},modifier=Modifier.fillMaxWidth()){Text(t("فحص الملفات غير المهمة","Scan junk files"))}
                                        if(message.isNotBlank())Text(message)
                                    }
                                }
                            }
                        }
                        1->LazyColumn(Modifier.fillMaxSize().padding(padding).padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                            item{Text(t("نتائج البحث","Search results"),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)}
                            item{Text(if(scanMode==ScanMode.CLEANUP)t("بحث التنظيف","Cleanup scan")else t("مدير الملفات","File manager"))}
                            item{if(scanning){LinearProgressIndicator(progress={progress/100f},modifier=Modifier.fillMaxWidth());Text("$progress%  •  "+t("جارٍ فحص الملفات","Scanning files"))}else Text(message)}
                            item{
                                Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                                    categories.chunked(3).forEach{row->Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                                        row.forEach{cat->FilterChip(selected=filter==cat,onClick={filter=cat},label={Text(if(ar)cat else when(cat){"الكل"->"All";"مؤقت"->"Temp";"مخلفات"->"Cache";"صور"->"Images";"فيديو"->"Video";"صوت"->"Audio";"مستندات"->"Docs";"أرشيفات"->"Archives";"تطبيقات APK"->"APK";else->"Other files"})})}
                                    }}
                                }
                            }
                            item{Text(t("العناصر: ","Items: ")+filtered.size)}
                            items(filtered.take(5000),key={it.file.absolutePath}){item->
                                Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp)){
                                    Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically){
                                        Checkbox(checked=selected.contains(item.file),onCheckedChange={checked->selected=if(checked)selected+item.file else selected-item.file})
                                        MediaThumbnail(item.file)
                                        Column(Modifier.weight(1f).padding(start=8.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
                                            Text(item.file.name,maxLines=1,fontWeight=FontWeight.SemiBold)
                                            Text(item.reason,style=MaterialTheme.typography.labelSmall)
                                            Text(Formatter.formatFileSize(this@MainActivity,item.sizeBytes),style=MaterialTheme.typography.labelSmall)
                                            Text(item.file.parent?: "",maxLines=1,style=MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                            item{
                                Button(enabled=selected.isNotEmpty(),onClick={permanent=false;deleteDialog=true},modifier=Modifier.fillMaxWidth()){Text(t("نقل المحدد إلى السلة","Move selected to Trash"))}
                                OutlinedButton(enabled=selected.isNotEmpty(),onClick={permanent=true;deleteDialog=true},modifier=Modifier.fillMaxWidth()){Text(t("حذف نهائي للمحدد","Permanently delete selected"))}
                            }
                        }
                        2->LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                            item{Text(t("الإعدادات","Settings"),style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)}
                            item{Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){OutlinedButton(onClick={languageDialog=true},modifier=Modifier.weight(1f)){Text(t("🌐 اللغة","🌐 Language"))};OutlinedButton(onClick={themeDialog=true},modifier=Modifier.weight(1f)){Text(t("🎨 الثيمات","🎨 Themes"))}}}
                            item{Text(t("Griffin مجاني، بدون إعلانات أو مشتريات داخل التطبيق.","Griffin is free, ad-free and has no in-app purchases."))}
                            item{Text(t("صُنع هذا التطبيق بحب ♥️ • جميع الحقوق محفوظة ©pointtech","Made with love ♥️ • All rights reserved ©pointtech"))}
                            item{Text("pointtech91@gmail.com")}
                            item{Button(onClick={donate()},modifier=Modifier.fillMaxWidth()){Text(t("تبرع لنا ❤️","Donate ❤️"))}}
                            item{OutlinedButton(onClick={shareApp()},modifier=Modifier.fillMaxWidth()){Text(t("مشاركة التطبيق","Share app"))}}
                            item{OutlinedButton(onClick={startActivity(Intent(Intent.ACTION_SENDTO,Uri.parse("mailto:pointtech91@gmail.com?subject=Griffin%20Support")))},modifier=Modifier.fillMaxWidth()){Text(t("اتصل بنا","Contact us"))}}
                            item{Card(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){Text(t("الأذونات والصلاحيات","Permissions and access"),fontWeight=FontWeight.Bold);Text(t("راجع الأذونات المطلوبة وحالتها. الأذونات الممنوحة تختفي من قائمة الطلبات.","Review required access and its status. Granted permissions disappear from the pending requests list."));Button(onClick={page=6},modifier=Modifier.fillMaxWidth()){Text(t("إدارة الأذونات","Manage permissions"))}}}}
                            item{Divider();Text(t("العمل في الخلفية والبطارية","Background operation and battery"),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)}
                            item{Text(t("اسمح لـ Griffin بالعمل في الخلفية، وأزل تقييد تحسين البطارية حتى يتمكن WorkManager من تنفيذ الفحص المجدول بأفضل فرصة ممكنة. قد يؤخر Android التنفيذ رغم ذلك.","Allow Griffin to run in the background and exempt it from battery optimization so WorkManager has the best chance to run scheduled scans. Android may still delay execution."),style=MaterialTheme.typography.bodySmall)}
                            item{Text(if(batteryExemptState)t("استثناء تحسين البطارية: مفعّل","Battery optimization exemption: enabled")else t("استثناء تحسين البطارية: غير مفعّل","Battery optimization exemption: not enabled"))}
                            item{Button(onClick={openBackgroundSettings()},modifier=Modifier.fillMaxWidth()){Text(t("السماح بالعمل في الخلفية","Allow background activity"))}}
                            item{OutlinedButton(onClick={requestBatteryExemption()},modifier=Modifier.fillMaxWidth()){Text(t("السماح باستخدام البطارية دون قيود","Allow unrestricted battery use"))}}
                            item{Divider();Text(t("التنظيف التلقائي المجدول","Scheduled automatic cleanup"),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)}
                            item{Text(t("يشغّل تنظيفاً آمناً للملفات المؤقتة ومخلفات cache القديمة ومصغرات التخزين المؤقت فقط.","Runs safe cleanup for old temporary files, cache leftovers and thumbnail cache only."),style=MaterialTheme.typography.bodySmall)}
                            item{Button(onClick={
                                TimePickerDialog(this@MainActivity,{_,hour,minute->AutomaticCleanup.schedule(this@MainActivity,hour,minute);message=t("تم ضبط التنظيف اليومي.","Daily cleanup scheduled.")},3,0,true).show()
                            },modifier=Modifier.fillMaxWidth()){Text(t("تحديد وقت التنظيف اليومي","Set daily cleanup time"))}}
                            item{OutlinedButton(onClick={AutomaticCleanup.cancel(this@MainActivity);message=t("تم إلغاء الجدولة.","Schedule cancelled.")},modifier=Modifier.fillMaxWidth()){Text(t("إلغاء التنظيف المجدول","Cancel scheduled cleanup"))}}
                        }
                        6->LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                            item{Text(t("الأذونات والصلاحيات","Permissions and access"),style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)}
                            item{Text(t("امنح الأذونات التي تحتاجها للميزات التي تريد استخدامها. يمكنك رفض الأذونات الاختيارية دون تعطيل تنظيف الملفات الأساسي.","Grant only the access needed for the features you want. Optional access can be denied without disabling core file cleanup."),style=MaterialTheme.typography.bodyMedium)}
                            if(!accessGranted){
                                item{
                                    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.errorContainer)){
                                        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                            Text(t("الوصول إلى الملفات والتخزين","Files and storage access"),fontWeight=FontWeight.Bold)
                                            Text(t("مطلوب لفحص الملفات المشتركة وتصنيفها ونقل الملفات إلى سلة Griffin أو حذفها بعد تأكيدك. على Android 11 فأحدث ستفتح صفحة وصول جميع الملفات في إعدادات النظام.","Required to scan and classify shared files, move items to Griffin Trash, or delete them after confirmation. On Android 11 and later, Android Settings will open for All files access."))
                                            Button(onClick={requestStorageAccess()},modifier=Modifier.fillMaxWidth()){Text(t("سماح بالوصول إلى الملفات","Allow file access"))}
                                        }
                                    }
                                }
                            }
                            item{
                                Card(Modifier.fillMaxWidth()){
                                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                        Text(t("الإشعارات","Notifications"),fontWeight=FontWeight.Bold)
                                        Text(if(notificationsGranted)t("إذن الإشعارات مفعّل؛ يمكن عرض تنبيهات الفحص والجدولة.","Notifications are enabled for scan and schedule alerts.")else t("يتيح عرض تنبيهات انتهاء الفحص وحالة المهام المجدولة.","Allows Griffin to show scan completion and scheduled-task alerts."))
                                        Button(onClick={requestNotificationPermission()},modifier=Modifier.fillMaxWidth(),enabled=!notificationsGranted){Text(if(notificationsGranted)t("الإذن مفعّل","Permission granted")else t("السماح بالإشعارات","Allow notifications"))}
                                    }
                                }
                            }
                            item{
                                Card(Modifier.fillMaxWidth()){
                                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                        Text(t("تشغيل Griffin في الخلفية","Background operation"),fontWeight=FontWeight.Bold)
                                        Text(t("يفتح صفحة معلومات التطبيق في Android؛ فعّل السماح بنشاط الخلفية من إعدادات البطارية إذا كان جهازك يقيّد التطبيق.","Opens Android App info; enable background activity in Battery settings if your device restricts the app."))
                                        Button(onClick={openBackgroundSettings()},modifier=Modifier.fillMaxWidth()){Text(t("فتح إعدادات العمل بالخلفية","Open background settings"))}
                                        Text(if(batteryExemptState)t("استثناء البطارية مفعّل","Battery exemption enabled")else t("استثناء البطارية غير مفعّل؛ قد يتأخر الفحص المجدول","Battery exemption is off; scheduled scans may be delayed"))
                                        OutlinedButton(onClick={requestBatteryExemption()},modifier=Modifier.fillMaxWidth()){Text(t("السماح باستخدام البطارية دون قيود","Allow unrestricted battery use"))}
                                    }
                                }
                            }
                            if(!usageAccessGranted()){
                                item{
                                    Card(Modifier.fillMaxWidth()){
                                        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                                            Text(t("إحصاءات استخدام التطبيقات — اختياري","App usage statistics — optional"),fontWeight=FontWeight.Bold)
                                            Text(t("يسمح بعرض وقت استخدام التطبيقات خلال آخر 24 ساعة. لا يقيس استهلاك البطارية الفعلي، ويمكنك استخدام بقية ميزات Griffin بدونه.","Allows Griffin to show app foreground usage over the last 24 hours. It does not measure actual battery drain. Other Griffin features work without it."))
                                            Button(onClick={openUsageAccess()},modifier=Modifier.fillMaxWidth()){Text(t("سماح بإحصاءات الاستخدام","Allow usage access"))}
                                        }
                                    }
                                }
                            }
                            if(accessGranted && usageAccessGranted()){
                                item{
                                    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.secondaryContainer)){
                                        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                            Text(t("تم منح أذونات التخزين وإحصاءات الاستخدام","Storage and usage access granted"),fontWeight=FontWeight.Bold)
                                            Text(t("لا توجد أذونات أساسية معلّقة. استثناء تحسين البطارية اختياري لكنه يساعد على تقليل تأخير الفحص المجدول.","No core access is pending. Battery optimization exemption is optional but helps reduce scheduled-scan delays."))
                                        }
                                    }
                                }
                            } else {
                                item{Text(t("بعد الموافقة، ارجع إلى Griffin؛ سيحدّث التطبيق الحالة تلقائياً ويعرض إشعار تأكيد.","After approving access, return to Griffin. Permission status refreshes automatically and a confirmation toast appears."),style=MaterialTheme.typography.bodySmall)}
                            }
                            item{OutlinedButton(onClick={page=2},modifier=Modifier.fillMaxWidth()){Text(t("العودة إلى الإعدادات","Back to settings"))}}
                        }
                        3->LazyColumn(Modifier.fillMaxSize().padding(padding).padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                            item{Text(t("التطبيقات الأكثر استخداماً","Most-used apps"),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)}
                            item{Text(t("ترتيب تقديري حسب وقت الاستخدام خلال آخر 24 ساعة، وليس قياساً مباشراً لاستهلاك البطارية. لقراءة الاستهلاك الفعلي افتح صفحة بطارية النظام.","Estimated ranking by foreground usage in the last 24 hours, not direct battery measurements. Use Android Battery settings for actual battery usage."),style=MaterialTheme.typography.bodySmall)}
                            item{if(!usageAccessGranted())Button(onClick={openUsageAccess()}){Text(t("منح صلاحية إحصاءات الاستخدام","Grant usage access"))}}
                            items(usage,key={it.packageName}){u->ListItem(headlineContent={Text(runCatching{packageManager.getApplicationLabel(packageManager.getApplicationInfo(u.packageName,0)).toString()}.getOrDefault(u.packageName))},supportingContent={Text(u.packageName)},trailingContent={Text((u.totalTimeInForeground/60000).toString()+" min")})}
                            item{Button(onClick={openBatterySettings()},modifier=Modifier.fillMaxWidth()){Text(t("فتح إعدادات استهلاك البطارية في Android","Open Android battery usage settings"))}}
                        }
                        4->LazyColumn(Modifier.fillMaxSize().padding(padding).padding(12.dp)){
                            item{Text(t("التطبيقات المثبتة","Installed apps"),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)}
                            items(apps,key={it.packageName}){app->
                                Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                    val appIcon=remember(app.packageName){runCatching{app.loadIcon(packageManager).toBitmap()}.getOrNull()}
                                    if(appIcon!=null) Image(bitmap=appIcon.asImageBitmap(),contentDescription=packageManager.getApplicationLabel(app).toString(),modifier=Modifier.size(56.dp))
                                    else Surface(Modifier.size(56.dp),shape=MaterialTheme.shapes.medium){Box(contentAlignment=Alignment.Center){Text("APP")}}
                                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                                        Text(packageManager.getApplicationLabel(app).toString(),fontWeight=FontWeight.SemiBold)
                                        Text(app.packageName,style=MaterialTheme.typography.bodySmall)
                                    }
                                    TextButton(onClick={uninstallTarget=app}){Text(t("إلغاء التثبيت","Uninstall"))}
                                }
                            }
                        }
                        5->LazyColumn(Modifier.fillMaxSize().padding(padding).padding(12.dp)){
                            item{Text(t("سلة Griffin","Griffin Trash"),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)}
                            items(trash,key={it.absolutePath}){file->ListItem(headlineContent={Text(file.name.substringAfter("_",file.name))},supportingContent={Text(Formatter.formatFileSize(this@MainActivity,file.length()))},trailingContent={TextButton(onClick={scope.launch{engine.restoreFromTrash(root,file);trash=engine.listTrash(root)}}){Text(t("استعادة","Restore"))}})}
                            if(trash.isEmpty())item{Text(t("السلة فارغة","Trash is empty"))}
                        }
                    }
                }
            }
            if (languageDialog) {
                AlertDialog(
                    onDismissRequest = { languageDialog = false },
                    title = { Text(t("اختر اللغة", "Choose language")) },
                    text = {
                        Column {
                            TextButton(onClick = {
                                language = "ar"
                                prefs.edit().putString("language", "ar").apply()
                                languageDialog = false
                            }) { Text("العربية") }
                            TextButton(onClick = {
                                language = "en"
                                prefs.edit().putString("language", "en").apply()
                                languageDialog = false
                            }) { Text("English") }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { languageDialog = false }) { Text(t("إغلاق", "Close")) }
                    }
                )
            }
            if (themeDialog) {
                AlertDialog(
                    onDismissRequest = { themeDialog = false },
                    title = { Text(t("اختر المظهر", "Choose theme")) },
                    text = {
                        Column {
                            AppThemePreset.entries.forEach { preset ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(
                                        selected = theme == preset,
                                        onClick = {
                                            theme = preset
                                            prefs.edit().putString("theme", preset.name).apply()
                                        }
                                    )
                                    Text(preset.name)
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { themeDialog = false }) { Text(t("تم", "Done")) }
                    }
                )
            }
            if (uninstallTarget != null) {
                val target=uninstallTarget!!
                AlertDialog(
                    onDismissRequest={uninstallTarget=null},
                    title={Text(t("تأكيد إلغاء التثبيت","Confirm uninstall"))},
                    text={Text(t("هل تريد فتح شاشة Android لإلغاء تثبيت التطبيق ","Open Android's uninstall screen for ")+packageManager.getApplicationLabel(target).toString()+t("؟","?")+t(" لن يتم إلغاء التثبيت دون موافقتك في شاشة النظام."," The app will not be removed without your confirmation in Android."))},
                    confirmButton={TextButton(onClick={
                        uninstallTarget=null
                        runCatching{startActivity(Intent(Intent.ACTION_DELETE,Uri.parse("package:"+target.packageName)))}
                            .onFailure{Toast.makeText(this@MainActivity,t("تعذر فتح شاشة إلغاء التثبيت","Could not open uninstall screen"),Toast.LENGTH_LONG).show()}
                    }){Text(t("متابعة","Continue"))}},
                    dismissButton={TextButton(onClick={uninstallTarget=null}){Text(t("إلغاء","Cancel"))}}
                )
            }
            if (deleteDialog) {
                AlertDialog(
                    onDismissRequest = { deleteDialog = false },
                    title = { Text(if (permanent) t("حذف نهائي", "Permanent deletion") else t("نقل إلى السلة", "Move to Trash")) },
                    text = {
                        Text(
                            t("سيتم تطبيق العملية على ", "Apply this action to ") + selected.size +
                                t(" ملفاً. راجع اختيارك قبل المتابعة.\n", " files. Review your selection before continuing.\n") +
                                if (permanent) t("تحذير: الحذف نهائي ولا يمكن استعادة الملفات بعد تنفيذه.", "Warning: permanent deletion cannot be undone.") else t("يمكنك استعادة الملفات لاحقاً من سلة Griffin.", "You can restore these files later from Griffin Trash.")
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            deleteDialog = false
                            scope.launch {
                                val targets = selected.toList()
                                val done = if (permanent) targets.count { engine.deletePermanently(it) }
                                    else targets.count { engine.moveToTrash(root, it) }
                                results = results.filterNot { selected.contains(it.file) }
                                selected = emptySet()
                                message = t("تمت معالجة ", "Processed ") + done + t(" ملفاً", " files")
                                trash = engine.listTrash(root)
                            }
                        }) { Text(t("تأكيد", "Confirm")) }
                    },
                    dismissButton = {
                        TextButton(onClick = { deleteDialog = false }) { Text(t("إلغاء", "Cancel")) }
                    }
                )
            }
        }
    }
}
