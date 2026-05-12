package com.example.coatracking

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.AnimationUtils
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class SplashScreenActivity : AppCompatActivity() {

    private val splashDurationMs = 1800L
    private val handler = Handler(Looper.getMainLooper())
    private val navigateRunnable = Runnable { navigateNext() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_splash_screen)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        playEntranceAnimations()
        handler.postDelayed(navigateRunnable, splashDurationMs)
    }

    private fun playEntranceAnimations() {
        val logoAnim = AnimationUtils.loadAnimation(this, R.anim.splash_logo_in)
        val textAnim = AnimationUtils.loadAnimation(this, R.anim.splash_text_in)
        findViewById<View>(R.id.logoCircle).startAnimation(logoAnim)
        findViewById<View>(R.id.txtBrand).startAnimation(textAnim)
        findViewById<View>(R.id.txtTagline).startAnimation(textAnim)
    }

    private fun navigateNext() {
        val session = SessionManager(this)
        val target = if (session.isLoggedIn()) {
            MainActivity::class.java
        } else {
            LoginActivity::class.java
        }
        startActivity(Intent(this, target).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    override fun onDestroy() {
        handler.removeCallbacks(navigateRunnable)
        super.onDestroy()
    }
}
