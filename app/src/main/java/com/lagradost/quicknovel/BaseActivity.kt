package com.lagradost.quicknovel

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage

/**
 * BaseActivity – semua activity mewarisi kelas ini supaya otomatis terhubung ke Firebase.
 */
open class BaseActivity : AppCompatActivity() {

    protected lateinit var firebaseAuth: FirebaseAuth
    protected lateinit var firebaseDatabase: FirebaseDatabase
    protected lateinit var firebaseRoot: DatabaseReference
    protected lateinit var firebaseStorage: FirebaseStorage
    protected lateinit var firebaseFirestore: FirebaseFirestore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            firebaseAuth = FirebaseAuth.getInstance()
            firebaseDatabase = FirebaseDatabase.getInstance()
            firebaseStorage = FirebaseStorage.getInstance()
            firebaseFirestore = FirebaseFirestore.getInstance()

            firebaseRoot = firebaseDatabase.reference

            // 🔹 Panggil fungsi untuk memastikan akar ada
            initDatabaseRoot()

            // 🔹 (Opsional) Buat node user otomatis jika login
            firebaseAuth.currentUser?.let { user ->
                val userNode = firebaseRoot.child("users").child(user.uid)
                userNode.child("lastActive").setValue(System.currentTimeMillis())
            }

        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /** 🔹 Membuat akar database jika belum ada */
    protected fun initDatabaseRoot() {
        val appRoot = firebaseRoot.child("app_info")

        // Cek apakah node sudah ada
        appRoot.get().addOnSuccessListener { snapshot ->
            if (!snapshot.exists()) {
                val initialData = mapOf(
                    "status" to "connected",
                    "version" to BuildConfig.VERSION_NAME,
                    "createdAt" to System.currentTimeMillis()
                )
                appRoot.setValue(initialData)
            }
        }.addOnFailureListener {
            it.printStackTrace()
        }
    }

    protected fun isUserLoggedIn(): Boolean {
        return firebaseAuth.currentUser != null
    }

    protected fun getUserId(): String? {
        return firebaseAuth.currentUser?.uid
    }

    protected fun logoutUser() {
        firebaseAuth.signOut()
    }
}
