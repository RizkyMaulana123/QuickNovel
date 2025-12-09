package com.lagradost.quicknovel.ui.settings

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.animation.AnimationUtils
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.lagradost.quicknovel.APIRepository.Companion.providersActive
import com.lagradost.quicknovel.CommonActivity.showToast
import com.lagradost.quicknovel.R
import com.lagradost.quicknovel.mvvm.logError
import com.lagradost.quicknovel.mvvm.safe
import com.lagradost.quicknovel.ui.auth.LoginActivity
import com.lagradost.quicknovel.util.Apis.Companion.apis
import com.lagradost.quicknovel.util.Apis.Companion.getApiProviderLangSettings
import com.lagradost.quicknovel.util.Apis.Companion.getApiSettings
import com.lagradost.quicknovel.util.BackupUtils.backup
import com.lagradost.quicknovel.util.BackupUtils.restorePrompt
import com.lagradost.quicknovel.util.Coroutines.ioSafe
import com.lagradost.quicknovel.util.InAppUpdater.Companion.runAutoUpdate
import com.lagradost.quicknovel.util.SingleSelectionHelper.showBottomDialog
import com.lagradost.quicknovel.util.SingleSelectionHelper.showDialog
import com.lagradost.quicknovel.util.SingleSelectionHelper.showMultiDialog
import com.lagradost.quicknovel.util.SubtitleHelper
import com.lagradost.safefile.MediaFileContentType
import com.lagradost.safefile.SafeFile
import java.io.File

class SettingsFragment : PreferenceFragmentCompat() {

    // ============================================================
    // 🔹 Fungsi tambahan untuk mencatat aktivitas setting ke Firebase
    // ============================================================
    private fun logSettingAction(action: String, detail: String = "") {
        try {
            val auth = FirebaseAuth.getInstance()
            val user = auth.currentUser
            val uid = user?.uid ?: "anonymous"
            val email = user?.email ?: "unknown"

            val logData = mapOf(
                "userId" to uid,
                "email" to email,
                "action" to action,
                "detail" to detail,
                "timestamp" to System.currentTimeMillis(),
                "status" to "success"
            )

            val dbRef = FirebaseDatabase.getInstance().reference
            dbRef.child("activity").child(uid).child("settings_logs").push().setValue(logData)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    companion object {
        fun showSearchProviders(context: Context?) {
            if (context == null) return
            val apiNames = apis.map { it.name }

            context.apply {
                val active = getApiSettings()
                showMultiDialog(
                    apiNames,
                    apiNames.mapIndexed { index, s -> index to active.contains(s) }
                        .filter { it.second }
                        .map { it.first }.toList(),
                    getString(R.string.search_providers),
                    {}, // dismiss callback
                ) { list ->
                    val settingsManager = PreferenceManager.getDefaultSharedPreferences(this)
                    val edit = settingsManager.edit()
                    edit.putStringSet(
                        getString(R.string.search_providers_list_key),
                        list.map { apiNames[it] }.toSet()
                    )
                    edit.apply()
                    providersActive = getApiSettings()
                }
            }
        }

        fun getDefaultDir(context: Context): SafeFile? {
            return SafeFile.fromMedia(context, MediaFileContentType.Downloads)?.gotoDirectory("Epub")
        }

        private fun basePathToFile(context: Context, path: String?): SafeFile? {
            return when {
                path.isNullOrBlank() -> getDefaultDir(context)
                path.startsWith("content://") -> SafeFile.fromUri(context, path.toUri())
                else -> SafeFile.fromFilePath(
                    context,
                    path.removePrefix(Environment.getExternalStorageDirectory().path)
                        .removePrefix(File.separator)
                        .removeSuffix(File.separator) + File.separator
                )
            }
        }

        fun Context.getBasePath(): Pair<SafeFile?, String?> {
            val settingsManager = PreferenceManager.getDefaultSharedPreferences(this)
            val basePathSetting =
                settingsManager.getString(getString(R.string.download_path_key), null)
            return basePathToFile(this, basePathSetting) to basePathSetting
        }
    }

    private val pathPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri == null) return@registerForActivityResult
            val context = context ?: return@registerForActivityResult
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
            val file = SafeFile.fromUri(context, uri)
            val filePath = file?.filePath()
            PreferenceManager.getDefaultSharedPreferences(context)
                .edit().putString(getString(R.string.download_path_key), uri.toString()).apply()
            (filePath ?: uri.toString()).let {
                PreferenceManager.getDefaultSharedPreferences(context)
                    .edit().putString(getString(R.string.download_path_pref), it).apply()
            }
        }

    private fun PreferenceFragmentCompat?.getPref(id: Int): Preference? {
        if (this == null) return null
        return try {
            findPreference(getString(id))
        } catch (e: Exception) {
            logError(e); null
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings, rootKey)
        val settingsManager = PreferenceManager.getDefaultSharedPreferences(requireContext())

        // 🔹 Search Providers
        findPreference<Preference>(getString(R.string.search_providers_list_key))?.setOnPreferenceClickListener {
            showSearchProviders(requireContext())
            logSettingAction("open_search_providers")
            true
        }

        // 🔹 Provider Language
        findPreference<Preference>(getString(R.string.provider_lang_key))?.setOnPreferenceClickListener {
            val langs = apis.map { it.lang }.distinct()
            val names = langs.map { SubtitleHelper.fromTwoLettersToLanguage(it) ?: it }
            val current = requireContext().getApiProviderLangSettings()

            requireActivity().showMultiDialog(
                names,
                langs.mapIndexedNotNull { i, v -> if (current.contains(v)) i else null },
                "Provider Language",
                {},
            ) { selected ->
                val newLangs = selected.map { langs[it] }.toSet()
                settingsManager.edit().putStringSet(getString(R.string.provider_lang_key), newLangs).apply()
                Toast.makeText(requireContext(), "Bahasa provider diperbarui", Toast.LENGTH_SHORT).show()
                logSettingAction("change_provider_language", newLangs.joinToString(", "))
            }
            true
        }

        // 🔹 Theme
        findPreference<Preference>(getString(R.string.theme_key))?.setOnPreferenceClickListener {
            val themeNames = resources.getStringArray(R.array.themes_names)
            val themeValues = resources.getStringArray(R.array.themes_names_values)
            val current = settingsManager.getString(getString(R.string.theme_key), themeValues.first())

            requireActivity().showBottomDialog(
                themeNames.toList(),
                themeValues.indexOf(current),
                "Theme",
                false,
                {},
            ) {
                settingsManager.edit().putString(getString(R.string.theme_key), themeValues[it]).apply()
                requireActivity().recreate()
                logSettingAction("change_theme", themeNames[it])
            }
            true
        }

        // 🔹 Primary Color
        findPreference<Preference>(getString(R.string.primary_color_key))?.setOnPreferenceClickListener {
            val colorNames = resources.getStringArray(R.array.themes_overlay_names)
            val colorValues = resources.getStringArray(R.array.themes_overlay_names_values)
            val current = settingsManager.getString(getString(R.string.primary_color_key), colorValues.first())

            requireActivity().showDialog(
                colorNames.toList(),
                colorValues.indexOf(current),
                "Primary Color",
                true,
                {},
            ) {
                settingsManager.edit().putString(getString(R.string.primary_color_key), colorValues[it]).apply()
                requireActivity().recreate()
                logSettingAction("change_primary_color", colorNames[it])
            }
            true
        }

        // 🔹 Rating Format (baru ditambahkan)
        findPreference<ListPreference>(getString(R.string.rating_format_key))?.setOnPreferenceChangeListener { _, newValue ->
            val value = newValue.toString()
            Toast.makeText(requireContext(), "Rating format diubah ke: $value", Toast.LENGTH_SHORT).show()
            logSettingAction("change_rating_format", value)
            true
        }

        // 🔹 Library Display Mode (baru ditambahkan)
        findPreference<ListPreference>(getString(R.string.download_format_key))?.setOnPreferenceChangeListener { _, newValue ->
            val value = newValue.toString()
            Toast.makeText(requireContext(), "Tampilan perpustakaan diubah ke: $value", Toast.LENGTH_SHORT).show()
            logSettingAction("change_library_display_mode", value)
            true
        }

        // 🔹 Backup dan Restore
        getPref(R.string.backup_key)?.setOnPreferenceClickListener {
            activity?.backup()
            Toast.makeText(requireContext(), "Backup dimulai...", Toast.LENGTH_SHORT).show()
            logSettingAction("backup_data")
            true
        }

        getPref(R.string.restore_key)?.setOnPreferenceClickListener {
            activity?.restorePrompt()
            Toast.makeText(requireContext(), "Memulihkan data...", Toast.LENGTH_SHORT).show()
            logSettingAction("restore_data")
            true
        }

        // 🔹 Manual Update
        val updatePref = findPreference<Preference>(getString(R.string.manual_check_update_key))
        updatePref?.setOnPreferenceClickListener {
            ioSafe {
                if (true != activity?.runAutoUpdate(false)) {
                    showToast("Tidak ada pembaruan", Toast.LENGTH_SHORT)
                }
                logSettingAction("manual_check_update")
            }
            true
        }

        // ============================================================
        // 🔹 Logout (tetap berfungsi seperti semula)
        // ============================================================
        val logoutPreference = findPreference<Preference>("logout_key")
        logoutPreference?.setOnPreferenceClickListener {
            val context = requireContext()
            val animFadeOut = AnimationUtils.loadAnimation(context, android.R.anim.fade_out)
            view?.startAnimation(animFadeOut)

            AlertDialog.Builder(context)
                .setTitle("Konfirmasi Logout")
                .setMessage("Apakah Anda yakin ingin keluar dari akun ini?")
                .setPositiveButton("Ya") { _, _ ->
                    val auth = FirebaseAuth.getInstance()

                    try {
                        val dbRef = FirebaseDatabase.getInstance().reference
                        val user = auth.currentUser
                        val uid = user?.uid ?: "anonymous"
                        val email = user?.email ?: "unknown"

                        val logoutData = mapOf(
                            "type" to "logout",
                            "userId" to uid,
                            "email" to email,
                            "timestamp" to System.currentTimeMillis(),
                            "status" to "Logout sukses"
                        )

                        dbRef.child("activity").child(uid).child("logout_logs").push()
                            .setValue(logoutData)
                        logSettingAction("logout")
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }

                    auth.signOut()
                    Toast.makeText(context, "Logout berhasil", Toast.LENGTH_SHORT).show()

                    val intent = Intent(context, LoginActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)

                    requireActivity().overridePendingTransition(
                        R.anim.slide_in_right,
                        R.anim.slide_out_left
                    )
                    requireActivity().finish()
                }
                .setNegativeButton("Batal", null)
                .show()
            true
        }
    }
}
