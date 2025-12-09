package com.lagradost.quicknovel

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.viewModels
import androidx.annotation.IdRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import androidx.preference.PreferenceManager
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.lagradost.nicehttp.Requests
import com.lagradost.nicehttp.ResponseParser
import com.lagradost.nicehttp.ignoreAllSSLErrors
import com.lagradost.quicknovel.BookDownloader2.openQuickStream
import com.lagradost.quicknovel.BookDownloader2Helper.checkWrite
import com.lagradost.quicknovel.BookDownloader2Helper.createQuickStream
import com.lagradost.quicknovel.BookDownloader2Helper.requestRW
import com.lagradost.quicknovel.CommonActivity
import com.lagradost.quicknovel.CommonActivity.activity
import com.lagradost.quicknovel.NotificationHelper.requestNotifications
import com.lagradost.quicknovel.databinding.ActivityMainBinding
import com.lagradost.quicknovel.mvvm.logError
import com.lagradost.quicknovel.providers.RedditProvider
import com.lagradost.quicknovel.ui.download.DownloadFragment
import com.lagradost.quicknovel.ui.result.ResultFragment
import com.lagradost.quicknovel.ui.search.SearchFragment
import com.lagradost.quicknovel.util.Apis.Companion.apis
import com.lagradost.quicknovel.util.Apis.Companion.printProviders
import com.lagradost.quicknovel.util.BackupUtils.setUpBackup
import com.lagradost.quicknovel.util.Coroutines.ioSafe
import com.lagradost.quicknovel.util.InAppUpdater.Companion.runAutoUpdate
import com.lagradost.quicknovel.util.ResultCached
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.lang.ref.WeakReference
import kotlin.reflect.KClass

class MainActivity : AppCompatActivity() {

    companion object {
        private var _mainActivity: WeakReference<MainActivity>? = null
        private var mainActivity
            get() = _mainActivity?.get()
            private set(value) {
                _mainActivity = WeakReference(value)
            }

        var app = Requests(
            OkHttpClient()
                .newBuilder()
                .ignoreAllSSLErrors()
                .build(),
            responseParser = object : ResponseParser {
                private val mapper: ObjectMapper = jacksonObjectMapper()
                    .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)

                override fun <T : Any> parse(text: String, kClass: KClass<T>): T =
                    mapper.readValue(text, kClass.java)

                override fun <T : Any> parseSafe(text: String, kClass: KClass<T>): T? =
                    try { mapper.readValue(text, kClass.java) } catch (_: Exception) { null }

                override fun writeValueAsString(obj: Any): String =
                    mapper.writeValueAsString(obj)
            }
        ).apply {
            defaultHeaders = mapOf("user-agent" to USER_AGENT)
        }

        fun loadResult(url: String, apiName: String, startAction: Int = 0) {
            (activity as? AppCompatActivity)?.loadResult(url, apiName, startAction)
        }

        fun loadPreviewPage(any: Any?) {
            when (any) {
                is DownloadFragment.DownloadDataLoaded -> CommonActivity.showToast("Preview ${any.name}")
                is ResultCached -> CommonActivity.showToast("Preview ${any.name}")
                else -> CommonActivity.showToast("Preview item tidak dikenali")
            }
        }

        fun AppCompatActivity.loadResultFromUrl(url: String?): Boolean {
            if (url == null) return false
            for (api in apis) {
                if (url.contains(api.mainUrl)) {
                    loadResult(url, api.name)
                    return true
                }
            }

            val reddit = RedditProvider()
            RedditProvider.getName(url)?.let { name ->
                try {
                    (this as? FragmentActivity)?.lifecycleScope?.launch {
                        val uri = withContext(Dispatchers.IO) {
                            createQuickStream(
                                QuickStreamData(
                                    QuickStreamMetaData("Not found", name, reddit.name),
                                    null,
                                    mutableListOf(ChapterData("Single Post", url, null, null))
                                )
                            )
                        }
                        openQuickStream(uri)
                    }
                } catch (e: Exception) {
                    logError(e)
                }
                return true
            }
            return false
        }

        fun FragmentActivity.loadResult(url: String, apiName: String, startAction: Int = 0) {
            SearchFragment.currentDialog?.dismiss()
            runOnUiThread {
                this.navigate(
                    R.id.global_to_navigation_results,
                    ResultFragment.newInstance(url, apiName, startAction)
                )
            }
        }

        fun Activity?.navigate(@IdRes navigation: Int, arguments: Bundle? = null) {
            try {
                if (this is FragmentActivity) {
                    val navHostFragment =
                        supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as? NavHostFragment
                    navHostFragment?.navController?.navigate(navigation, arguments)
                }
            } catch (t: Throwable) {
                logError(t)
            }
        }
    }

    private val viewModel: com.lagradost.quicknovel.ui.result.ResultViewModel by viewModels()
    private var bottomPreviewPopup: BottomSheetDialog? = null
    private var binding: ActivityMainBinding? = null
    private lateinit var firebaseAuth: FirebaseAuth
    private lateinit var firebaseRoot: DatabaseReference

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        firebaseAuth = FirebaseAuth.getInstance()
        if (firebaseAuth.currentUser == null) {
            startActivity(Intent(this, com.lagradost.quicknovel.ui.auth.LoginActivity::class.java))
            finish()
            return
        }

        val firebaseDatabase = FirebaseDatabase.getInstance()
        firebaseRoot = firebaseDatabase.reference
        val uid = firebaseAuth.currentUser?.uid ?: "anonymous"

        val appStructure = mapOf(
            "app_info" to mapOf(
                "status" to "connected",
                "version" to BuildConfig.VERSION_NAME,
                "lastOpened" to System.currentTimeMillis()
            ),
            "users" to mapOf(uid to mapOf(
                "email" to (firebaseAuth.currentUser?.email ?: "unknown"),
                "name" to (firebaseAuth.currentUser?.displayName ?: "User"),
                "role" to "user",
                "lastLogin" to System.currentTimeMillis()
            )),
            "downloads" to mapOf(uid to mapOf<String, Any>()),
            "search" to mapOf(uid to mapOf("recentSearches" to listOf<String>())),
            "history" to mapOf(uid to mapOf("lastOpenedNovel" to "", "lastPage" to 0)),
            "settings" to mapOf("maintenance_mode" to false),
            "activity" to mapOf<String, Any>()
        )

        firebaseRoot.updateChildren(appStructure)
            .addOnSuccessListener {
                Log.i("FirebaseInit", "✅ Struktur Firebase diperbarui.")
            }

        // 🔹 Tambahkan node otomatis bila belum ada
        val downloadsRef = firebaseRoot.child("downloads").child(uid)
        val searchRef = firebaseRoot.child("search").child(uid)
        downloadsRef.get().addOnSuccessListener {
            if (!it.exists()) downloadsRef.setValue(mapOf(
                "example_001" to mapOf("title" to "Contoh Novel", "author" to "Unknown")
            ))
        }
        searchRef.get().addOnSuccessListener {
            if (!it.exists()) searchRef.setValue(mapOf("recentSearches" to listOf("fantasi", "romantis")))
        }

        // === UI ===
        mainActivity = this
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        CommonActivity.loadThemes(this)
        CommonActivity.init(this)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding!!.root)

        setUpBackup()
        val navHostFragment =
            supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        val navController = navHostFragment.navController
        val navView: BottomNavigationView = findViewById(R.id.nav_view)

        val rippleColor = ColorStateList.valueOf(
            ContextCompat.getColor(this, android.R.color.holo_blue_light)
        )
        navView.itemRippleColor = rippleColor
        navView.itemActiveIndicatorColor = rippleColor
        navView.setupWithNavController(navController)
        // === ANIMASI SCALE + BOUNCE + FADE ===
        val bounceFadeAnim = android.view.animation.AnimationUtils.loadAnimation(this, R.anim.nav_item_bounce_fade)

        navView.setOnItemSelectedListener { item ->
            try {
                val v = navView.findViewById<android.view.View>(item.itemId)
                v?.startAnimation(bounceFadeAnim)
            } catch (_: Exception) { }

            // tetap jalankan navigasi lama
            androidx.navigation.ui.NavigationUI.onNavDestinationSelected(item, navController)
            true
        }


        // === ANIMASI SCALE ICON BOTTOM NAV ===
        val scaleAnim = android.view.animation.AnimationUtils.loadAnimation(this, R.anim.nav_item_scale)

        navView.setOnItemSelectedListener { item ->
            val handled = try {
                val view = navView.findViewById<android.view.View>(item.itemId)
                view?.startAnimation(scaleAnim)
                true
            } catch (e: Exception) {
                false
            }

            // Tetap gunakan navController supaya fungsi lama berjalan
            androidx.navigation.ui.NavigationUI.onNavDestinationSelected(item, navController)
            handled
        }


        // ✅ Pastikan fragment awal langsung tampil
        if (navController.currentDestination == null) {
            navController.navigate(R.id.navigation_homepage)
            Log.i("Navigation", "🏠 Memuat halaman awal (HomeFragment)")
        }

        // === Catat aktivitas
        navController.addOnDestinationChangedListener { _: NavController, destination: NavDestination, _: Bundle? ->
            val menuName = when (destination.id) {
                R.id.navigation_homepage -> "home"
                R.id.navigation_search -> "search"
                R.id.navigation_download -> "download"
                R.id.navigation_history -> "history"
                R.id.navigation_settings -> "settings"
                R.id.navigation_mainpage -> "mainpage"
                else -> "unknown"
            }
            val logData = mapOf("menu" to menuName, "userId" to uid, "timestamp" to System.currentTimeMillis())
            firebaseRoot.child("activity").push().setValue(logData)
            Log.d("FirebaseLog", "📖 Aktivitas tercatat: $menuName")
        }

        ioSafe { runAutoUpdate() }
        handleIntent(intent)
        if (!checkWrite()) requestRW()
        requestNotifications()
        printProviders()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            val clipData = intent.clipData
            val item = clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)
            val url = item?.text?.toString()

            if (item?.uri != null && loadResultFromUrl(item.uri.toString())) return
            if (url != null && loadResultFromUrl(url)) return
            if (text != null && loadResultFromUrl(text)) return
        }
        val data: String? = intent.data?.toString()
        if (data != null) loadResultFromUrl(data)
    }

    override fun onNewIntent(intent: Intent?) {
        handleIntent(intent)
        super.onNewIntent(intent)
    }
}
