package com.xcleaner.app.core.engine
import com.xcleaner.app.core.model.ScanItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
enum class ScanMode { ALL, TEMP, MEDIA, DOCUMENTS, INSTALLERS, LARGE, OLD, EMPTY, CHAT_APPS, RISKY }
class SystemCleanerEngine {
 private val categories=mapOf("صور" to setOf("jpg","jpeg","png","gif","webp","bmp","heic","heif","tif","tiff","raw"),"فيديو" to setOf("mp4","mkv","mov","avi","webm","3gp","m4v","mpeg","mpg","ts"),"صوت وموسيقى" to setOf("mp3","m4a","aac","wav","flac","ogg","opus","wma","amr","mid","midi"),"مستندات" to setOf("pdf","doc","docx","xls","xlsx","ppt","pptx","txt","rtf","odt","csv"),"أرشيفات" to setOf("zip","rar","7z","tar","gz","bz2"),"تطبيقات" to setOf("apk","apks","xapk"))
 private val temp=setOf("tmp","temp","log","bak","part","partial","crdownload")
 private val media=categories["صور"].orEmpty()+categories["فيديو"].orEmpty()+categories["صوت وموسيقى"].orEmpty()
 private val largeLimit=100L*1024L*1024L
 suspend fun scan(root:File,olderThan:Long=0L,mode:ScanMode=ScanMode.ALL):List<ScanItem> = withContext(Dispatchers.IO) {
  val results=mutableListOf<ScanItem>(); val queue=ArrayDeque<Pair<File,Int>>(); val cutoff=System.currentTimeMillis()-TimeUnit.DAYS.toMillis(180); queue.add(root to 0)
  while(queue.isNotEmpty()&&results.size<20000){val(dir,depth)=queue.removeFirst(); val children=try{dir.listFiles()?.toList().orEmpty()}catch(_:SecurityException){emptyList()}
   for(file in children){
    if(file.isDirectory){if(depth<14&&file.name !in setOf("data","obb",".GriffinTrash","LOST.DIR"))queue.add(file to depth+1);continue}
    if(!file.isFile||!file.canRead())continue
    val ext=file.extension.lowercase();val path=file.absolutePath.lowercase();val cat=categories.entries.firstOrNull{ext in it.value}?.key
    val isTemp=ext in temp&&(olderThan==0L||file.lastModified()<olderThan);val isMedia=ext in media
    val chat=(path.contains("/whatsapp/")||path.contains("/telegram/"))&&isMedia
    val doubleExt=file.name.matches(Regex("(?i).+\\.(jpg|jpeg|png|pdf|mp4|mp3)\\.(apk|dex|jar|sh|js|exe)"))
    val risky=doubleExt||(ext in setOf("dex","jar","sh","so","js","apk","xapk")&&(file.name.startsWith(".")||file.length()==0L||file.name.contains("payload",true)))
    val match=when(mode){ScanMode.ALL->isTemp||cat!=null;ScanMode.TEMP->isTemp;ScanMode.MEDIA->isMedia;ScanMode.DOCUMENTS->ext in categories["مستندات"].orEmpty()||ext in categories["أرشيفات"].orEmpty();ScanMode.INSTALLERS->ext in categories["تطبيقات"].orEmpty();ScanMode.LARGE->file.length()>=largeLimit;ScanMode.OLD->file.lastModified() in 1 until cutoff;ScanMode.EMPTY->file.length()==0L;ScanMode.CHAT_APPS->chat;ScanMode.RISKY->risky}
    if(match){val reason=when(mode){ScanMode.TEMP->"مؤقت";ScanMode.MEDIA->cat?:"وسائط";ScanMode.DOCUMENTS->cat?:"مستندات";ScanMode.INSTALLERS->"تطبيقات";ScanMode.LARGE->"ملفات كبيرة";ScanMode.OLD->"ملفات قديمة";ScanMode.EMPTY->"ملفات فارغة";ScanMode.CHAT_APPS->if(path.contains("whatsapp"))"وسائط واتساب" else "وسائط تلجرام";ScanMode.RISKY->"مؤشر خطورة - مراجعة يدوية";ScanMode.ALL->if(isTemp)"مؤقت" else cat?:"ملف"};results.add(ScanItem(file,file.length(),reason))}
    if(results.size>=20000)break
   }
  };results
 }
 fun trashRoot(root:File)=File(root,".GriffinTrash").apply{mkdirs()}
 suspend fun moveToTrash(root:File,file:File)=withContext(Dispatchers.IO){if(!file.exists()||!file.isFile||!file.absolutePath.startsWith(root.canonicalPath+File.separator))return@withContext false
  val t=trashRoot(root);val id=UUID.randomUUID().toString();val dest=File(t,id+"_"+file.name);val meta=File(t,id+".path")
  try{meta.writeText(file.absolutePath);if(file.renameTo(dest))true else{meta.delete();false}}catch(_:Exception){meta.delete();false}}
 suspend fun listTrash(root:File)=withContext(Dispatchers.IO){trashRoot(root).listFiles()?.filter{it.isFile&&!it.extension.equals("path",true)}?.sortedByDescending{it.lastModified()}.orEmpty()}
 suspend fun restoreFromTrash(root:File,trashed:File)=withContext(Dispatchers.IO){val id=trashed.name.substringBefore("_");val meta=File(trashRoot(root),"$id.path");if(!meta.exists())return@withContext false
  try{val original=File(meta.readText());if(!original.absolutePath.startsWith(root.canonicalPath+File.separator))return@withContext false;original.parentFile?.mkdirs();val target=if(original.exists())File(original.parentFile,"restored_${original.name}")else original;val ok=trashed.renameTo(target);if(ok)meta.delete();ok}catch(_:Exception){false}}
 suspend fun deletePermanently(file:File)=withContext(Dispatchers.IO){try{val id=file.name.substringBefore("_");val ok=file.delete();if(ok)File(file.parentFile,"$id.path").delete();ok}catch(_:Exception){false}}
}