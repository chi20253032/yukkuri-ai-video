package com.mintplay.mcultimate

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saves a photo-mode picture: to the shared gallery on Android 10+, else to the app's own pictures folder (no permission needed). */
object PhotoSaver {
    fun save(ctx: Context, bmp: Bitmap): String {
        val name = "MCU_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + ".png"
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MinecraftUltimate"); put(MediaStore.Images.Media.IS_PENDING, 1) }
            val cr = ctx.contentResolver; val u = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: throw java.io.IOException("insert")
            try { cr.openOutputStream(u)!!.use { check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) }; v.clear(); v.put(MediaStore.Images.Media.IS_PENDING, 0); cr.update(u, v, null, null) }
            catch (e: Exception) { cr.delete(u, null, null); throw e }
            return "写真を保存しました（ピクチャ / MinecraftUltimate）"
        }
        val d = File(ctx.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "MinecraftUltimate").apply { mkdirs() }
        File(d, name).outputStream().use { check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        return "写真をアプリのフォルダに保存しました"
    }
}
