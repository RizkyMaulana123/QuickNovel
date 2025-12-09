package com.lagradost.quicknovel.ui.auth

import android.content.Intent
import android.os.Bundle
import android.util.Patterns
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.lagradost.quicknovel.databinding.ActivityRegisterBinding
import com.lagradost.quicknovel.MainActivity

class RegisterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRegisterBinding
    private lateinit var auth: FirebaseAuth
    private lateinit var database: DatabaseReference

    private lateinit var googleClient: GoogleSignInClient
    private val GOOGLE_REQ = 2001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance().reference

        setupGoogle()

        // ==========================
        // REGISTER DENGAN EMAIL
        // ==========================
        binding.btnRegister.setOnClickListener {
            val name = binding.etRegName.text.toString().trim()
            val email = binding.etRegEmail.text.toString().trim()
            val password = binding.etRegPassword.text.toString().trim()

            if (name.isEmpty() || email.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Isi semua kolom", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                Toast.makeText(this, "Email tidak valid", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (password.length < 6) {
                Toast.makeText(this, "Password minimal 6 karakter", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            registerWithEmail(name, email, password)
        }

        // ==========================
        // GOOGLE REGISTER
        // ==========================
        findViewById<LinearLayout>(com.lagradost.quicknovel.R.id.btnGoogleRegister)
            .setOnClickListener {
                googleClient.signOut()
                startActivityForResult(googleClient.signInIntent, GOOGLE_REQ)
            }

        // LINK ke LOGIN PAGE
        binding.tvToLogin.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }
    }

    private fun registerWithEmail(name: String, email: String, password: String) {
        auth.createUserWithEmailAndPassword(email, password)
            .addOnSuccessListener {
                saveUserToDatabase(name, email, null)
            }
            .addOnFailureListener {
                Toast.makeText(this, it.message, Toast.LENGTH_LONG).show()
            }
    }

    private fun saveUserToDatabase(name: String?, email: String?, photo: String?) {
        val uid = auth.currentUser?.uid ?: return

        val userData = mapOf(
            "name" to (name ?: "User"),
            "email" to (email ?: ""),
            "photo" to (photo ?: ""),
            "role" to "user",
            "createdAt" to System.currentTimeMillis()
        )

        database.child("users").child(uid).updateChildren(userData)
            .addOnSuccessListener {
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            }
            .addOnFailureListener {
                Toast.makeText(this, "Gagal menyimpan data user", Toast.LENGTH_SHORT).show()
            }
    }

    // GOOGLE
    private fun setupGoogle() {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .build()

        googleClient = GoogleSignIn.getClient(this, gso)
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)

        if (req == GOOGLE_REQ) {
            try {
                val task = GoogleSignIn.getSignedInAccountFromIntent(data)
                val account = task.getResult(ApiException::class.java)

                if (account != null) {
                    val name = account.displayName
                    val email = account.email
                    val photo = account.photoUrl?.toString()

                    saveUserToDatabase(name, email, photo)
                } else {
                    Toast.makeText(this, "Akun Google tidak ditemukan", Toast.LENGTH_SHORT).show()
                }

            } catch (e: Exception) {
                Toast.makeText(this, "Google login gagal", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
