package com.xcleaner.app.core.engine

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.Calendar
import java.util.concurrent.TimeUnit

class AutomaticCleanupWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params){
 override suspend fun doWork():Result{
  val p=applicationContext.getSharedPreferences("griffin_schedule",Context.MODE_PRIVATE)
  if(!p.getBoolean("enabled",false))return Result.success()
  val root=android.os.Environment.getExternalStorageDirectory()
  SystemCleanerEngine().removeSafeJunk(root,7)
  AutomaticCleanup.schedule(applicationContext,p.getInt("hour",3),p.getInt("minute",0))
  return Result.success()
 }
}
object AutomaticCleanup{
 fun schedule(context:Context,hour:Int,minute:Int){
  context.getSharedPreferences("griffin_schedule",Context.MODE_PRIVATE).edit().putBoolean("enabled",true).putInt("hour",hour).putInt("minute",minute).apply()
  val now=Calendar.getInstance();val next=now.clone() as Calendar
  next.set(Calendar.HOUR_OF_DAY,hour);next.set(Calendar.MINUTE,minute);next.set(Calendar.SECOND,0);next.set(Calendar.MILLISECOND,0)
  if(!next.after(now))next.add(Calendar.DAY_OF_YEAR,1)
  val req=OneTimeWorkRequestBuilder<AutomaticCleanupWorker>().setInitialDelay((next.timeInMillis-now.timeInMillis).coerceAtLeast(1000),TimeUnit.MILLISECONDS).build()
  WorkManager.getInstance(context).enqueueUniqueWork("griffin_daily_cleanup",androidx.work.ExistingWorkPolicy.REPLACE,req)
 }
 fun cancel(context:Context){
  context.getSharedPreferences("griffin_schedule",Context.MODE_PRIVATE).edit().putBoolean("enabled",false).apply()
  WorkManager.getInstance(context).cancelUniqueWork("griffin_daily_cleanup")
 }
}
