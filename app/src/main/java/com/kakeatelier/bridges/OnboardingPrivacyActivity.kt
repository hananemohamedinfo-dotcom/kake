package com.kakeatelier.bridges

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import com.kakeatelier.bridges.analytics.AnalyticsTracker
import com.kakeatelier.bridges.data.ProgressRepository
import com.kakeatelier.bridges.databinding.ActivityOnboardingPrivacyBinding
import com.kakeatelier.bridges.engine.ChapterSeason
import com.kakeatelier.bridges.monetization.AdConfig
import com.kakeatelier.bridges.ui.ThemePalette

/**
 * Full-screen first-launch Privacy Policy & Terms consent screen.
 * Requires explicit opt-in before launching the interactive tutorial and Level 1.
 */
class OnboardingPrivacyActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOnboardingPrivacyBinding
    private lateinit var progressRepo: ProgressRepository
    private var palette: ThemePalette = ThemePalette.PORCELAIN_INDIGO

    override fun onCreate(savedInstanceState: Bundle?) {
        progressRepo = ProgressRepository(applicationContext)
        ThemePalette.applySavedLocaleIfNeeded(progressRepo.getLanguageTag())
        super.onCreate(savedInstanceState)

        binding = ActivityOnboardingPrivacyBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyTheme()
        setupInteractions()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishAffinity()
            }
        })
    }

    private fun applyTheme() {
        palette = ThemePalette.forTheme(progressRepo.getSelectedTheme())
        palette.applySystemBars(this)

        binding.privacyRoot.setBackgroundColor(palette.canvas)
        binding.privacyBadge.configure(palette, ChapterSeason.KYOTO_HARBOR)

        binding.tvPrivacyBrand.setTextColor(palette.numeral)
        binding.tvPrivacyTitle.setTextColor(palette.numeral)
        binding.tvPrivacySubtitle.setTextColor(palette.mutedText)

        val cards = listOf(
            Triple(binding.cardPrivacyOffline, binding.tvPrivacyCard1Title, binding.tvPrivacyCard1Body),
            Triple(binding.cardPrivacyAds, binding.tvPrivacyCard2Title, binding.tvPrivacyCard2Body),
            Triple(binding.cardPrivacyNoAccount, binding.tvPrivacyCard3Title, binding.tvPrivacyCard3Body)
        )
        for ((card, title, body) in cards) {
            card.background = palette.sculptedCard(
                context = this,
                fillColor = palette.surfaceTile,
                strokeColor = palette.gridLine,
                cornerRadiusDp = 14f,
                strokeWidthDp = 1f
            )
            title.setTextColor(palette.numeral)
            body.setTextColor(palette.mutedText)
        }

        binding.btnOpenPrivacyPolicy.background = palette.interactiveSurface(
            context = this,
            fillColor = palette.surfaceSubtle,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 999f,
            strokeWidthDp = 1f
        )
        binding.tvPrivacyLink.setTextColor(palette.bridge)
        binding.ivPrivacyLinkIcon.setColorFilter(palette.bridge)

        binding.privacyFooterDivider.setBackgroundColor(palette.gridLine)
        binding.privacyFooter.setBackgroundColor(palette.surfaceTile)

        binding.checkboxPrivacyAgree.setTextColor(palette.numeral)
        binding.checkboxPrivacyAgree.buttonTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(palette.primaryButton, palette.mutedText)
        )

        binding.btnPrivacyAccept.setTextColor(palette.onPrimaryButton)
        binding.btnPrivacyAccept.background = palette.interactiveSurface(
            context = this,
            fillColor = palette.primaryButton,
            strokeColor = palette.primaryButton,
            cornerRadiusDp = 14f,
            strokeWidthDp = 0f
        )
        syncAcceptButtonState(binding.checkboxPrivacyAgree.isChecked)
    }

    private fun setupInteractions() {
        binding.btnOpenPrivacyPolicy.setOnClickListener {
            try {
                val intent = Intent(Intent.ACTION_VIEW, AdConfig.PRIVACY_POLICY_URL.toUri())
                startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, R.string.kake_browser_unavailable, Toast.LENGTH_SHORT).show()
            }
        }

        binding.checkboxPrivacyAgree.setOnCheckedChangeListener { _, isChecked ->
            syncAcceptButtonState(isChecked)
        }

        binding.btnPrivacyAccept.setOnClickListener {
            if (!binding.checkboxPrivacyAgree.isChecked) return@setOnClickListener
            progressRepo.setPrivacyAccepted(true)
            AnalyticsTracker.init(applicationContext)
            AnalyticsTracker.logPrivacyAccepted()
            startActivity(TutorialActivity.createOnboardingIntent(this))
            finish()
        }
    }

    private fun syncAcceptButtonState(enabled: Boolean) {
        binding.btnPrivacyAccept.isEnabled = enabled
        binding.btnPrivacyAccept.alpha = if (enabled) 1f else 0.42f
    }

    companion object {
        fun createIntent(context: Context): Intent {
            return Intent(context, OnboardingPrivacyActivity::class.java)
        }
    }
}
