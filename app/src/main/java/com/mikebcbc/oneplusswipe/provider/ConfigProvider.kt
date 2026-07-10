package com.mikebcbc.oneplusswipe.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.util.Log
import com.mikebcbc.oneplusswipe.BuildConfig

class ConfigProvider : ContentProvider() {
    
    private val LAUNCHER_PACKAGE = "com.android.launcher"

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val context = context ?: return null
        
        // Security: Restrict access to launcher and this app
        val callingPkg = callingPackage
        if (callingPkg != null && callingPkg != context.packageName && callingPkg != LAUNCHER_PACKAGE) {
            return null
        }

        val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val type = sp.getString("redirect_type", "drawer") ?: "drawer"
        val pkg = sp.getString("custom_package", "") ?: ""
        
        if (BuildConfig.DEBUG) {
            Log.d("OnePlusSwipe", "ConfigProvider queried by $callingPkg: type=$type, pkg=$pkg")
        }

        val cursor = MatrixCursor(arrayOf("key", "value"))
        cursor.addRow(arrayOf("redirect_type", type))
        cursor.addRow(arrayOf("custom_package", pkg))
        return cursor
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.dir/config"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
