package com.xcleaner.app.core.engine

import android.graphics.BitmapFactory
import com.xcleaner.app.core.model.ScanItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class ScanMode { CLEANUP, FILES, TEMP, UNIMPORTANT, MEDIA, DOCUMENTS, INSTALLERS, LARGE, OLD, EMPTY, EMPTY_DIRS, THUMBNAILS, DUPLICATES, LOW_QUALITY, CHAT_APPS, RISKY }

class SystemCleanerEngine {
    private val categories = mapOf(
        "صور" to setOf("jpg","jpeg","png","gif","webp","bmp","heic","heif","tif","tiff","raw"),
        "فيديو" to setOf("mp4","mkv","mov","avi","webm","3gp","m4v","mpeg","mpg","ts"),
        "صوت" to setOf("mp3","m4a","aac","wav","flac","ogg","opus","wma","amr","mid","midi"),
        "مستندات" to setOf("pdf","doc","docx","xls","xlsx","ppt","pptx","txt","rtf","odt","csv"),
        "أرشيفات" to setOf("zip","rar","7z","tar","gz","bz2"),
        "تطبيقات APK" to setOf("apk","apks","xapk")
    )
    private val tempExtensions = setOf("tmp","temp","log","bak","part","partial","crdownload","cache","old","dmp","swp","swo")
    private val cacheNames = setOf("cache","caches",".cache","temp","tmp",".tmp","thumbnails",".thumbnails","logs","code_cache","app_cache")
    private val largeLimit = 100L * 1024L * 1024L
    private val excluded = setOf("Android/data","Android/obb",".GriffinTrash")
    private val protectedEmptyRoots = setOf("DCIM","Pictures","Movies","Music","Documents","Download","Android")

    suspend fun scan(
        root: File,
        olderThan: Long = 0L,
        mode: ScanMode = ScanMode.FILES,
        installedPackageNames: Set<String> = emptySet(),
        onProgress: (Int) -> Unit = {}
    ): List<ScanItem> = withContext(Dispatchers.IO) {
        val all = mutableListOf<File>()
        val emptyDirs = mutableListOf<File>()
        val orphanAppRoots = mutableListOf<File>()
        val queue = ArrayDeque<Pair<File,Int>>()
        val mediaRoot = File(root, "Android/media")
        if (mediaRoot.isDirectory) {
            mediaRoot.listFiles()?.filter { it.isDirectory && it.name.matches(Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")) }
                ?.filter { it.name !in installedPackageNames }
                ?.forEach { orphanAppRoots.add(it) }
        }
        queue.add(root to 0)
        while(queue.isNotEmpty() && all.size < 100000) {
            val (dir,depth)=queue.removeFirst()
            val rawChildren=try{dir.listFiles()}catch(_:SecurityException){null}
            val children=rawChildren?.toList().orEmpty()
            if(dir!=root && rawChildren!=null && rawChildren.isEmpty() && dir.name !in protectedEmptyRoots) emptyDirs.add(dir)
            for(f in children) {
                if(f.isDirectory) {
                    val rel=runCatching{f.relativeTo(root).path}.getOrDefault(f.name).replace(File.separatorChar,'/')
                    if(depth<18 && excluded.none{rel==it || rel.startsWith("$it/")}) queue.add(f to depth+1)
                } else if(f.isFile && f.canRead()) all.add(f)
            }
        }
        val results=mutableListOf<ScanItem>()
        val cutoff=System.currentTimeMillis()-TimeUnit.DAYS.toMillis(180)
        val duplicateHashes=mutableMapOf<String,MutableList<File>>()
        val total=(all.size+emptyDirs.size).coerceAtLeast(1)
        all.forEachIndexed { index,file ->
            val ext=file.extension.lowercase()
            val path=file.absolutePath.lowercase().replace('\\','/')
            val category=categories.entries.firstOrNull{ext in it.value}?.key
            val pathParts=path.split('/')
            val inCache=pathParts.any{it in cacheNames}
            val lowerName=file.name.lowercase()
            val tempName=(file.name.startsWith(".") || file.name.startsWith("~" + 36.toChar())) && (ext in tempExtensions || lowerName.contains("temp") || lowerName.contains("cache") || lowerName in setOf(".tmp",".temp",".part",".partial",".log",".bak")) || file.name.startsWith("temp",true) || file.name.startsWith("tmp",true)
            val temp=(ext in tempExtensions || tempName) && (olderThan==0L || file.lastModified()<olderThan)
            val thumbnail=pathParts.any{it==".thumbnails" || it=="thumbnails"} || file.name.startsWith(".thumb",true) || file.name.startsWith("thumb_",true)
            val installer=ext in categories["تطبيقات APK"].orEmpty()
            val orphanApp=orphanAppRoots.any{path.startsWith(it.absolutePath.lowercase().replace('\\','/')+"/")}
            val media=category in setOf("صور","فيديو","صوت")
            val chat=(path.contains("/whatsapp/")||path.contains("/telegram/"))&&media
            val doubleExt=file.name.matches(Regex("(?i).+\\.(jpg|jpeg|png|pdf|mp4|mp3)\\.(apk|dex|jar|sh|js|exe)"))
            val risky=doubleExt || (ext in setOf("dex","jar","sh","so","js","apk","xapk") && file.name.contains("payload",true))
            val match=when(mode) {
                ScanMode.CLEANUP -> temp || inCache || thumbnail || installer || orphanApp
                ScanMode.FILES -> true
                ScanMode.TEMP -> temp
                ScanMode.UNIMPORTANT -> inCache || thumbnail
                ScanMode.MEDIA -> media
                ScanMode.DOCUMENTS -> ext in categories["مستندات"].orEmpty()
                ScanMode.INSTALLERS -> installer
                ScanMode.LARGE -> file.length()>=largeLimit
                ScanMode.OLD -> file.lastModified() in 1 until cutoff
                ScanMode.EMPTY -> file.length()==0L
                ScanMode.THUMBNAILS -> thumbnail
                ScanMode.CHAT_APPS -> chat
                ScanMode.RISKY -> risky
                ScanMode.EMPTY_DIRS, ScanMode.DUPLICATES, ScanMode.LOW_QUALITY -> false
            }
            if(match) {
                val reason=when {
                    orphanApp -> "بقايا تطبيقات غير مثبتة"
                    thumbnail -> "صور مصغرة مخبأة"
                    installer -> "تطبيقات APK - ملف تثبيت"
                    temp -> "ملف مؤقت"
                    inCache -> "مخلفات ذاكرة مؤقتة للتطبيق"
                    mode==ScanMode.CHAT_APPS && path.contains("whatsapp")->"وسائط واتساب"
                    mode==ScanMode.CHAT_APPS && path.contains("telegram")->"وسائط تلجرام"
                    mode==ScanMode.RISKY->"مؤشر خطورة للمراجعة"
                    else->category ?: "ملفات أخرى"
                }
                results.add(ScanItem(file,file.length(),reason))
            }
            if(mode==ScanMode.DUPLICATES && ext in categories["صور"].orEmpty()) {
                val hash=runCatching{sha256(file)}.getOrNull()
                if(hash!=null) duplicateHashes.getOrPut(hash){mutableListOf()}.add(file)
            }
            if(mode==ScanMode.LOW_QUALITY && ext in categories["صور"].orEmpty()) {
                val options=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                runCatching{BitmapFactory.decodeFile(file.absolutePath,options)}
                if(options.outWidth in 1..640 || options.outHeight in 1..480 || file.length()<45_000L)
                    results.add(ScanItem(file,file.length(),"صورة منخفضة الدقة - راجعها"))
            }
            if(index%20==0 || index==all.lastIndex) onProgress(((index+1)*100/total).coerceIn(0,99))
        }
        if(mode==ScanMode.DUPLICATES) duplicateHashes.values.filter{it.size>1}.forEach{group->
            group.drop(1).forEach{results.add(ScanItem(it,it.length(),"صورة مكررة"))}
        }
        if(mode==ScanMode.EMPTY_DIRS || mode==ScanMode.CLEANUP) {
            emptyDirs.forEach{results.add(ScanItem(it,0L,"مجلدات فارغة"))}
        }
        onProgress(100)
        results.distinctBy{it.file.absolutePath}
    }

    private fun sha256(file:File):String {
        val digest=MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use{input->val buffer=ByteArray(8192);while(true){val n=input.read(buffer);if(n<0)break;digest.update(buffer,0,n)}}
        return digest.digest().joinToString(""){"%02x".format(it)}
    }

    fun trashRoot(root:File)=File(root,".GriffinTrash").apply{mkdirs()}
    suspend fun moveToTrash(root:File,file:File)=withContext(Dispatchers.IO){
        val safeRoot=runCatching{root.canonicalPath}.getOrDefault(root.absolutePath)
        val safeFile=runCatching{file.canonicalPath}.getOrDefault(file.absolutePath)
        if(!file.exists() || !(file.isFile || (file.isDirectory && file.list()?.isEmpty()==true)) || !safeFile.startsWith(safeRoot+File.separator))return@withContext false
        val trash=trashRoot(root);val id=UUID.randomUUID().toString()
        val destination=File(trash,id+"_"+file.name);val metadata=File(trash,id+".path")
        try{metadata.writeText(file.absolutePath);if(file.renameTo(destination))true else{metadata.delete();false}}catch(_:Exception){metadata.delete();false}
    }
    suspend fun removeSafeJunk(root:File,olderThanDays:Int=7)=withContext(Dispatchers.IO){
        val cutoff=System.currentTimeMillis()-TimeUnit.DAYS.toMillis(olderThanDays.toLong())
        var removed=0
        val q=ArrayDeque<Pair<File,Int>>();q.add(root to 0);val dirs=mutableListOf<File>()
        while(q.isNotEmpty()){
            val (dir,depth)=q.removeFirst()
            val children=runCatching{dir.listFiles()?.toList().orEmpty()}.getOrDefault(emptyList())
            for(f in children){
                if(f.isDirectory){
                    val relative=runCatching{f.relativeTo(root).path.replace(File.separatorChar,'/')}.getOrDefault(f.name)
                    val protected=relative=="Android/data" || relative.startsWith("Android/data/") ||
                        relative=="Android/obb" || relative.startsWith("Android/obb/") ||
                        f.name in setOf(".GriffinTrash","DCIM","Pictures","Movies","Music","Documents","Download")
                    if(!protected && depth<18){q.add(f to depth+1);dirs.add(f)}
                }
                else if(f.isFile && f.lastModified()<cutoff){
                    val ext=f.extension.lowercase();val parent=f.parentFile?.name?.lowercase()
                    val safeTemp=ext in setOf("tmp","temp","part","partial","crdownload","dmp","swp","swo") ||
                        f.name.startsWith("temp",true) || f.name.startsWith("tmp",true) ||
                        (f.name.startsWith(".") && (f.name.contains("temp",true) || f.name.contains("cache",true)))
                    val safeThumb=parent in setOf(".thumbnails","thumbnails") && ext in setOf("jpg","jpeg","png","webp")
                    val safeCache=parent in setOf("cache","caches",".cache","temp","tmp","logs","code_cache","app_cache")
                    if((safeTemp||safeThumb||safeCache)&&runCatching{f.delete()}.getOrDefault(false))removed++
                }
            }
        }
        dirs.sortedByDescending{it.path.length}.forEach{d->if(d.exists()&&d.list()?.isEmpty()==true)runCatching{d.delete()}}
        removed
    }
    suspend fun listTrash(root:File)=withContext(Dispatchers.IO){trashRoot(root).listFiles()?.filter{it.exists()&&!it.extension.equals("path",true)}?.sortedByDescending{it.lastModified()}.orEmpty()}
    suspend fun restoreFromTrash(root:File,trashed:File)=withContext(Dispatchers.IO){
        val id=trashed.name.substringBefore("_");val metadata=File(trashRoot(root),id+".path")
        if(!metadata.exists())return@withContext false
        try{val original=File(metadata.readText());val safeRoot=runCatching{root.canonicalPath}.getOrDefault(root.absolutePath);val safe=runCatching{original.canonicalPath}.getOrDefault(original.absolutePath)
            if(!safe.startsWith(safeRoot+File.separator))return@withContext false
            original.parentFile?.mkdirs();val target=if(original.exists())File(original.parentFile,"restored_"+original.name)else original
            val ok=trashed.renameTo(target);if(ok)metadata.delete();ok
        }catch(_:Exception){false}
    }
    suspend fun deletePermanently(file:File)=withContext(Dispatchers.IO){try{val id=file.name.substringBefore("_");val ok=file.delete();if(ok)File(file.parentFile,id+".path").delete();ok}catch(_:Exception){false}}
}
