package com.drb.bbstg

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        val tvCredit = findViewById<TextView>(R.id.tvCredit)
        val part1 = "Standard Treatment Guideline app created by "
        val part2 = "Dr. Bijoy Biswas"
        val fullText = part1 + part2

        val spannable = SpannableString(fullText)
        val saffronColor = Color.parseColor("#FF9933")
        val greenColor = Color.parseColor("#138808")

        spannable.setSpan(
            ForegroundColorSpan(saffronColor),
            0,
            part1.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        spannable.setSpan(
            ForegroundColorSpan(greenColor),
            part1.length,
            fullText.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )

        tvCredit.text = spannable

        Handler(Looper.getMainLooper()).postDelayed({
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }, 2200)
    }
}
