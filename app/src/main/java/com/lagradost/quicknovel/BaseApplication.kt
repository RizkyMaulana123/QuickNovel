package com.lagradost.quicknovel

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.lagradost.quicknovel.DataStore.getKey
import com.lagradost.quicknovel.DataStore.getKeys
import com.lagradost.quicknovel.DataStore.removeKey
import com.lagradost.quicknovel.DataStore.removeKeys
import com.lagradost.quicknovel.DataStore.setKey
import java.lang.ref.WeakReference

class BaseApplication : Application() {

    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base)
        context = base
    }

    override fun onCreate() {
        super.onCreate()

        // 🔹 Inisialisasi Firebase agar seluruh app bisa akses FirebaseAuth, Database, dll
        FirebaseApp.initializeApp(this)

        // 🔹 Debug log: cek apakah user sudah login
        val currentUser = FirebaseAuth.getInstance().currentUser
        if (currentUser != null) {
            println("✅ Firebase aktif: user login sebagai ${currentUser.email}")
        } else {
            println("⚠️ Firebase aktif tapi belum ada user login")
        }
    }

    companion object {
        /** Gunakan untuk mendapatkan activity dari context */
        tailrec fun Context.getActivity(): Activity? = this as? Activity
            ?: (this as? ContextWrapper)?.baseContext?.getActivity()

        private var _context: WeakReference<Context>? = null
        var context
            get() = _context?.get()
            set(value) {
                _context = WeakReference(value)
            }

        // === Fitur DataStore bawaan ===
        fun removeKeys(folder: String): Int? {
            return context?.removeKeys(folder)
        }

        fun <T> setKey(path: String, value: T) {
            context?.setKey(path, value)
        }

        fun <T> setKey(folder: String, path: String, value: T) {
            context?.setKey(folder, path, value)
        }

        inline fun <reified T : Any> getKey(path: String, defVal: T?): T? {
            return context?.getKey(path, defVal)
        }

        inline fun <reified T : Any> getKey(path: String): T? {
            return context?.getKey(path)
        }

        fun <T : Any> getKeyClass(path: String, valueType: Class<T>): T? {
            return context?.getKey(path, valueType)
        }

        fun <T : Any> setKeyClass(path: String, value: T) {
            context?.setKey(path, value)
        }

        inline fun <reified T : Any> getKey(folder: String, path: String): T? {
            return context?.getKey(folder, path)
        }

        inline fun <reified T : Any> getKey(folder: String, path: String, defVal: T?): T? {
            return context?.getKey(folder, path, defVal)
        }

        fun getKeys(folder: String): List<String>? {
            return context?.getKeys(folder)
        }

        fun removeKey(folder: String, path: String) {
            context?.removeKey(folder, path)
        }

        fun removeKeyClass(path: String) {
            context?.removeKey(path)
        }

        fun removeKey(path: String) {
            context?.removeKey(path)
        }
    }
}
