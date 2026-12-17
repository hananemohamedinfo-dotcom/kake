package com.kakeatelier.bridges

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import com.kakeatelier.bridges.data.ProgressRepository
import com.kakeatelier.bridges.databinding.ActivityPrivacyPolicyBinding
import com.kakeatelier.bridges.monetization.RemoteAdConfigManager
import com.kakeatelier.bridges.ui.ThemePalette
import java.util.Locale

/**
 * Built-in offline-capable bilingual Privacy Policy viewer.
 * Guarantees users NEVER encounter a 404 page when reviewing Privacy Policy, while still
 * allowing a live external HTTPS URL override from Firebase Remote Config (`privacy_policy_url`).
 */
class PrivacyPolicyActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPrivacyPolicyBinding
    private lateinit var progressRepo: ProgressRepository

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        progressRepo = ProgressRepository(applicationContext)
        ThemePalette.applySavedLocaleIfNeeded(progressRepo.getLanguageTag())
        super.onCreate(savedInstanceState)

        binding = ActivityPrivacyPolicyBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val palette = ThemePalette.forTheme(progressRepo.getSelectedTheme())
        palette.applySystemBars(this)
        binding.privacyViewerRoot.setBackgroundColor(palette.canvas)
        binding.btnPrivacyViewerBack.setColorFilter(palette.numeral)
        binding.tvPrivacyViewerTitle.setTextColor(palette.numeral)
        binding.privacyViewerDivider.setBackgroundColor(palette.gridLine)
        binding.btnPrivacyViewerBack.setOnClickListener { finish() }

        val webSettings = binding.webViewPrivacy.settings
        webSettings.javaScriptEnabled = true
        webSettings.allowFileAccess = false
        webSettings.allowContentAccess = false
        @Suppress("DEPRECATION")
        webSettings.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        webSettings.allowUniversalAccessFromFileURLs = false
        webSettings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        webSettings.domStorageEnabled = false
        webSettings.useWideViewPort = true
        webSettings.loadWithOverviewMode = true
        webSettings.textZoom = 100

        binding.webViewPrivacy.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
                if (scheme == "file" && uri.path?.endsWith("index.html") == true) {
                    finish()
                    return true
                }
                if (scheme == "https" || scheme == "mailto") {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, uri))
                    } catch (_: ActivityNotFoundException) {
                        // Safe no-op
                    }
                    return true
                }
                return false
            }
        }

        val activeLang = progressRepo.getLanguageTag().ifBlank { Locale.getDefault().language }
        val hash = if (activeLang.startsWith("ar", ignoreCase = true)) "#ar" else "#en"
        binding.webViewPrivacy.loadUrl("file:///android_asset/privacy.html$hash")
    }

    override fun onDestroy() {
        binding.webViewPrivacy.destroy()
        super.onDestroy()
    }

    companion object {
        fun open(context: Context) {
            val externalUrl = RemoteAdConfigManager.currentSnapshot(context).resolveExternalPrivacyPolicyUrl()
            if (externalUrl != null) {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, externalUrl.toUri()))
                    return
                } catch (_: ActivityNotFoundException) {
                    // Fall through to bundled offline Privacy Policy viewer
                }
            }
            context.startActivity(Intent(context, PrivacyPolicyActivity::class.java))
        }
    }
}
