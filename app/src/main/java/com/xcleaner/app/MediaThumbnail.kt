package com.xcleaner.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.os.Build
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun MediaThumbnail(file: File) {
    val bitmapState = produceState<Bitmap?>(initialValue = null, file.absolutePath, file.lastModified()) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                when (file.extension.lowercase()) {
                    "jpg","jpeg","png","webp","gif","bmp","heic","heif" -> BitmapFactory.decodeFile(file.absolutePath)
                    "mp4","mkv","mov","avi","webm","3gp","m4v" ->
                        if (Build.VERSION.SDK_INT >= 29) ThumbnailUtils.createVideoThumbnail(file, Size(256,256), null)
                        else @Suppress("DEPRECATION") ThumbnailUtils.createVideoThumbnail(file.absolutePath, android.provider.MediaStore.Images.Thumbnails.MINI_KIND)
                    else -> null
                }
            }.getOrNull()
        }
    }
    Surface(Modifier.size(64.dp), shape=MaterialTheme.shapes.medium, tonalElevation=2.dp) {
        val bitmap=bitmapState.value
        if(bitmap!=null) Image(bitmap.asImageBitmap(),contentDescription=file.name,contentScale=ContentScale.Crop)
        else Box(contentAlignment=Alignment.Center) {
            Text(when(file.extension.lowercase()) {
                "mp3","wav","m4a","ogg","flac","aac","opus" -> "♫"
                "pdf" -> "PDF"
                "apk","xapk","apks" -> "APK"
                "mp4","mkv","mov","avi","webm","3gp","m4v" -> "▶"
                else -> "FILE"
            })
        }
    }
}
