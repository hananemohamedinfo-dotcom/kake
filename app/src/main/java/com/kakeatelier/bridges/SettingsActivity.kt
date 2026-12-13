package com.kakeatelier.bridges

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import com.google.android.material.chip.Chip
import com.kakeatelier.bridges.data.ProgressRepository
import com.kakeatelier.bridges.databinding.ActivitySettingsBinding
import com.kakeatelier.bridges.engine.ChapterSeason
import com.kakeatelier.bridges.engine.PaperTheme
import com.kakeatelier.bridges.monetization.AdConfig
import com.kakeatelier.bridges.monetization.BillingManager
import com.kakeatelier.bridges.monetization.ConsentAndAdsManager
import com.kakeatelier.bridges.ui.ChapterBadgeView
import com.kakeatelier.bridges.ui.ThemePalette

/**
 * Dedicated spacious full-screen Preferences Activity.
 * Houses Appearance (auto-chapter theme + 6-theme gallery), Audio & Haptics,
 * 6-Language selector, Replay Tutorial, Remove Ads IAP, Restore Purchases,
 * UMP Privacy Options, and Privacy Policy.
 */
class SettingsActivity : AppCompatActivity() {

    private data class LanguageOption(val tag: String, val labelRes: Int)

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var progressRepo: ProgressRepository
    private lateinit var adsManager: ConsentAndAdsManager
    private lateinit var billingManager: BillingManager

    override fun onCreate(savedInstanceState: Bundle?) {
        progressRepo = ProgressRepository(applicationContext)
        ThemePalette.applySavedLocaleIfNeeded(progressRepo.getLanguageTag())
        super.onCreate(savedInstanceState)

        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adsManager = ConsentAndAdsManager(applicationContext, progressRepo)
        billingManager = BillingManager(
            context = applicationContext,
            progressRepo = progressRepo,
            onAdsRemovedChanged = {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        renderThemeChrome()
                    }
                }
            }
        )
        billingManager.startConnection()
        adsManager.initializeWithConsent(this) {
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    renderThemeChrome()
                }
            }
        }

        setupInteractions()
        renderThemeChrome()
    }

    override fun onDestroy() {
        billingManager.endConnection()
        super.onDestroy()
    }

    private fun setupInteractions() {
        binding.btnSettingsBack.setOnClickListener { finish() }

        binding.switchAutoChapterTheme.isChecked = progressRepo.isAutoChapterThemeEnabled()
        binding.switchSound.isChecked = progressRepo.isSoundEnabled()
        binding.switchHaptics.isChecked = progressRepo.isHapticsEnabled()

        binding.switchAutoChapterTheme.setOnCheckedChangeListener { _, isChecked ->
            progressRepo.setAutoChapterThemeEnabled(isChecked)
        }
        binding.switchSound.setOnCheckedChangeListener { _, isChecked ->
            progressRepo.setSoundEnabled(isChecked)
        }
        binding.switchHaptics.setOnCheckedChangeListener { _, isChecked ->
            progressRepo.setHapticsEnabled(isChecked)
        }

        // 6-Theme visual gallery selection
        binding.themeCardPorcelain.setOnClickListener { selectTheme(PaperTheme.PORCELAIN_INDIGO) }
        binding.themeCardBamboo.setOnClickListener { selectTheme(PaperTheme.BAMBOO_MIST) }
        binding.themeCardAlpine.setOnClickListener { selectTheme(PaperTheme.ALPINE_BLUEPRINT) }
        binding.themeCardSakura.setOnClickListener { selectTheme(PaperTheme.SAKURA_DAWN) }
        binding.themeCardHarbor.setOnClickListener { selectTheme(PaperTheme.DEEP_HARBOR) }

        binding.themeCardCedar.setOnClickListener {
            if (progressRepo.isCedarThemeUnlocked() || !adsManager.areAdsGloballyEnabled()) {
                if (!progressRepo.isCedarThemeUnlocked()) {
                    progressRepo.unlockCedarTheme()
                }
                selectTheme(PaperTheme.SUNLIT_CEDAR)
            } else {
                adsManager.showRewardedAd(
                    activity = this,
                    onRewardEarned = {
                        runOnUiThread {
                            if (isFinishing || isDestroyed) return@runOnUiThread
                            progressRepo.unlockCedarTheme()
                            progressRepo.setSelectedTheme(PaperTheme.SUNLIT_CEDAR)
                            Toast.makeText(
                                this,
                                R.string.kake_theme_unlocked_toast,
                                Toast.LENGTH_SHORT
                            ).show()
                            renderThemeChrome()
                        }
                    },
                    onUnavailable = {
                        runOnUiThread {
                            if (isFinishing || isDestroyed) return@runOnUiThread
                            Toast.makeText(
                                this,
                                R.string.kake_hint_ad_unavailable,
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                )
            }
        }

        // Replay interactive tutorial
        binding.btnReplayTutorial.setOnClickListener {
            startActivity(TutorialActivity.createIntent(this, launchZenAfter = false))
        }

        // Billing actions
        binding.btnRemoveAds.setOnClickListener {
            billingManager.launchRemoveAdsPurchase(this) { statusMessage ->
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (statusMessage.isNotBlank()) {
                        Toast.makeText(this, statusMessage, Toast.LENGTH_LONG).show()
                    }
                    renderThemeChrome()
                }
            }
        }

        binding.btnRestorePurchases.setOnClickListener {
            billingManager.restorePurchases { restored ->
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    val msgRes = if (restored) {
                        R.string.kake_settings_restore_found
                    } else {
                        R.string.kake_settings_restore_none
                    }
                    Toast.makeText(this, msgRes, Toast.LENGTH_LONG).show()
                    renderThemeChrome()
                }
            }
        }

        // UMP Privacy Options
        binding.btnPrivacyOptions.setOnClickListener {
            adsManager.showPrivacyOptionsForm(this) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        renderThemeChrome()
                    }
                }
            }
        }

        // Privacy Policy (live Firebase HTTPS URL or bundled offline bilingual viewer)
        binding.btnPrivacyPolicy.setOnClickListener {
            PrivacyPolicyActivity.open(this)
        }
    }

    private fun selectTheme(theme: PaperTheme) {
        progressRepo.setSelectedTheme(theme)
        renderThemeChrome()
    }

    private fun renderThemeChrome() {
        val selected = progressRepo.getSelectedTheme()
        val palette = ThemePalette.forTheme(selected)
        val cedarUnlocked = progressRepo.isCedarThemeUnlocked() || !adsManager.areAdsGloballyEnabled()
        palette.applySystemBars(this)

        binding.settingsRoot.setBackgroundColor(palette.canvas)
        binding.btnSettingsBack.setColorFilter(palette.numeral)
        binding.tvSettingsHeaderTitle.setTextColor(palette.numeral)
        binding.settingsTopDivider.setBackgroundColor(palette.gridLine)

        // Elevated section cards
        listOf(
            binding.cardAppearance,
            binding.cardAudioHaptics,
            binding.cardLanguage,
            binding.cardLearning,
            binding.cardSupportPrivacy
        ).forEach { card ->
            card.background = palette.sculptedCard(
                context = this,
                fillColor = palette.surfaceTile,
                strokeColor = palette.gridLine,
                cornerRadiusDp = 16f,
                strokeWidthDp = 1f
            )
        }

        listOf(
            binding.tvSectionAppearance,
            binding.tvSectionAudio,
            binding.tvSectionLanguage,
            binding.tvSectionLearning,
            binding.tvSectionSupport
        ).forEach { it.setTextColor(palette.mutedText) }

        binding.appearanceDivider.setBackgroundColor(palette.gridLine)
        binding.audioDivider.setBackgroundColor(palette.gridLine)

        binding.tvAutoChapterThemeLabel.setTextColor(palette.numeral)
        binding.tvAutoChapterThemeDesc.setTextColor(palette.mutedText)
        binding.ivSettingsSound.setColorFilter(palette.bridge)
        binding.tvSoundRowLabel.setTextColor(palette.numeral)
        binding.ivSettingsHaptics.setColorFilter(palette.brassPin)
        binding.tvHapticsRowLabel.setTextColor(palette.numeral)

        // Switches tint
        val thumbColors = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(palette.onPrimaryButton, palette.surfaceTile)
        )
        val trackColors = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(palette.primaryButton, palette.gridLine)
        )
        listOf(
            binding.switchAutoChapterTheme,
            binding.switchSound,
            binding.switchHaptics
        ).forEach { sw ->
            sw.thumbTintList = thumbColors
            sw.trackTintList = trackColors
        }

        // 6-Theme Visual Gallery
        styleThemeCard(
            container = binding.themeCardPorcelain,
            badge = binding.badgePorcelain,
            title = binding.tvThemePorcelain,
            check = binding.checkPorcelain,
            themePalette = ThemePalette.forTheme(PaperTheme.PORCELAIN_INDIGO),
            season = ChapterSeason.KYOTO_HARBOR,
            isSelected = selected == PaperTheme.PORCELAIN_INDIGO,
            activeAccent = palette.brassPin
        )
        styleThemeCard(
            container = binding.themeCardBamboo,
            badge = binding.badgeBamboo,
            title = binding.tvThemeBamboo,
            check = binding.checkBamboo,
            themePalette = ThemePalette.forTheme(PaperTheme.BAMBOO_MIST),
            season = ChapterSeason.BAMBOO_MIST,
            isSelected = selected == PaperTheme.BAMBOO_MIST,
            activeAccent = palette.brassPin
        )
        val cedarPalette = ThemePalette.forTheme(PaperTheme.SUNLIT_CEDAR)
        styleThemeCard(
            container = binding.themeCardCedar,
            badge = binding.badgeCedar,
            title = binding.tvThemeCedar,
            check = binding.checkCedar,
            themePalette = cedarPalette,
            season = ChapterSeason.AMBER_LANTERN,
            isSelected = cedarUnlocked && selected == PaperTheme.SUNLIT_CEDAR,
            activeAccent = palette.brassPin
        )
        binding.lockCedar.setColorFilter(cedarPalette.brassPin)
        binding.tvCedarUnlockNote.setTextColor(cedarPalette.mutedText)
        if (cedarUnlocked) {
            binding.lockCedar.visibility = View.GONE
            binding.tvCedarUnlockNote.visibility = View.GONE
            binding.checkCedar.visibility =
                if (selected == PaperTheme.SUNLIT_CEDAR) View.VISIBLE else View.INVISIBLE
        } else {
            binding.lockCedar.visibility = View.VISIBLE
            binding.tvCedarUnlockNote.visibility = View.VISIBLE
            binding.checkCedar.visibility = View.GONE
        }

        styleThemeCard(
            container = binding.themeCardAlpine,
            badge = binding.badgeAlpine,
            title = binding.tvThemeAlpine,
            check = binding.checkAlpine,
            themePalette = ThemePalette.forTheme(PaperTheme.ALPINE_BLUEPRINT),
            season = ChapterSeason.ALPINE_BLUEPRINT,
            isSelected = selected == PaperTheme.ALPINE_BLUEPRINT,
            activeAccent = palette.brassPin
        )
        styleThemeCard(
            container = binding.themeCardSakura,
            badge = binding.badgeSakura,
            title = binding.tvThemeSakura,
            check = binding.checkSakura,
            themePalette = ThemePalette.forTheme(PaperTheme.SAKURA_DAWN),
            season = ChapterSeason.SAKURA_DAWN,
            isSelected = selected == PaperTheme.SAKURA_DAWN,
            activeAccent = palette.brassPin
        )
        styleThemeCard(
            container = binding.themeCardHarbor,
            badge = binding.badgeHarbor,
            title = binding.tvThemeHarbor,
            check = binding.checkHarbor,
            themePalette = ThemePalette.forTheme(PaperTheme.DEEP_HARBOR),
            season = ChapterSeason.MIDNIGHT_OBSERVATORY,
            isSelected = selected == PaperTheme.DEEP_HARBOR,
            activeAccent = palette.brassPin
        )

        // Language chips
        populateLanguageChips(palette)

        // Learning row
        binding.btnReplayTutorial.background = palette.interactiveSurface(
            context = this,
            fillColor = palette.canvas,
            strokeColor = palette.gridLine,
            cornerRadiusDp = 12f,
            strokeWidthDp = 1f
        )
        binding.ivReplayTutorialIcon.setColorFilter(palette.brassPin)
        binding.tvReplayTutorialLabel.setTextColor(palette.numeral)
        binding.ivReplayTutorialChevron.setColorFilter(palette.mutedText)

        // Remove Ads & Support buttons
        val adsRemoved = progressRepo.isAdsRemoved()
        if (adsRemoved) {
            binding.btnRemoveAds.background = palette.hairlineSurface(
                context = this,
                fillColor = palette.satisfiedFill,
                strokeColor = palette.satisfiedRim,
                cornerRadiusDp = 12f,
                strokeWidthDp = 1f
            )
            binding.tvRemoveAdsTitle.setText(R.string.kake_settings_ads_removed)
            binding.tvRemoveAdsTitle.setTextColor(palette.satisfiedNumeral)
            binding.tvRemoveAdsDesc.setText(R.string.kake_settings_ads_removed_desc)
            binding.tvRemoveAdsDesc.setTextColor(ThemePalette.withAlpha(palette.satisfiedNumeral, 220))
            binding.btnRemoveAds.isEnabled = false
        } else {
            binding.btnRemoveAds.background = palette.interactiveGradientSurface(
                context = this,
                startColor = palette.primaryButton,
                endColor = palette.primaryButtonEnd,
                strokeColor = palette.primaryButton,
                cornerRadiusDp = 12f,
                strokeWidthDp = 0f
            )
            binding.tvRemoveAdsTitle.setText(R.string.kake_settings_remove_ads)
            binding.tvRemoveAdsTitle.setTextColor(palette.onPrimaryButton)
            binding.tvRemoveAdsDesc.text = getString(
                R.string.kake_settings_remove_ads_desc,
                billingManager.getRemoveAdsPrice()
            )
            binding.tvRemoveAdsDesc.setTextColor(ThemePalette.withAlpha(palette.onPrimaryButton, 215))
            binding.btnRemoveAds.isEnabled = true
        }

        val rowSurface = {
            palette.interactiveSurface(
                context = this,
                fillColor = palette.canvas,
                strokeColor = palette.gridLine,
                cornerRadiusDp = 12f,
                strokeWidthDp = 1f
            )
        }
        binding.btnRestorePurchases.background = rowSurface()
        binding.btnRestorePurchases.setTextColor(palette.numeral)

        binding.btnPrivacyOptions.visibility =
            if (adsManager.isPrivacyOptionsRequired) View.VISIBLE else View.GONE
        binding.btnPrivacyOptions.background = rowSurface()
        binding.btnPrivacyOptions.setTextColor(palette.numeral)

        binding.btnPrivacyPolicy.background = rowSurface()
        binding.tvPrivacyPolicyLabel.setTextColor(palette.numeral)
        binding.ivPrivacyExternal.setColorFilter(palette.mutedText)
    }

    private fun styleThemeCard(
        container: View,
        badge: ChapterBadgeView,
        title: TextView,
        check: ImageView,
        themePalette: ThemePalette,
        season: ChapterSeason,
        isSelected: Boolean,
        activeAccent: Int
    ) {
        container.background = themePalette.interactiveSurface(
            context = this,
            fillColor = themePalette.canvas,
            strokeColor = if (isSelected) activeAccent else themePalette.gridLine,
            cornerRadiusDp = 12f,
            strokeWidthDp = if (isSelected) 2.2f else 1f
        )
        badge.configure(themePalette, season)
        title.setTextColor(themePalette.numeral)
        check.setColorFilter(themePalette.satisfiedRim)
        check.visibility = if (isSelected) View.VISIBLE else View.INVISIBLE
    }

    private fun populateLanguageChips(palette: ThemePalette) {
        val currentTag = progressRepo.getLanguageTag()
        val density = resources.displayMetrics.density
        binding.languageChipGroup.removeAllViews()

        for (option in LANGUAGES) {
            val isSelected = option.tag == currentTag
            val chip = Chip(this).apply {
                text = getString(option.labelRes)
                isCheckable = true
                isChecked = isSelected
                isCheckedIconVisible = false
                minHeight = (48f * density).toInt()
                setEnsureMinTouchTargetSize(true)
                shapeAppearanceModel = shapeAppearanceModel.toBuilder()
                    .setAllCornerSizes(10f * density)
                    .build()
                chipStrokeWidth = 1f * density
                chipBackgroundColor = ColorStateList.valueOf(
                    if (isSelected) palette.primaryButton else palette.canvas
                )
                chipStrokeColor = ColorStateList.valueOf(
                    if (isSelected) palette.primaryButton else palette.gridLine
                )
                setTextColor(if (isSelected) palette.onPrimaryButton else palette.numeral)
                setOnClickListener {
                    if (option.tag != progressRepo.getLanguageTag()) {
                        progressRepo.setLanguageTag(option.tag)
                        ThemePalette.applySavedLocaleIfNeeded(option.tag)
                    }
                }
            }
            binding.languageChipGroup.addView(chip)
        }
    }

    companion object {
        private val LANGUAGES = listOf(
            LanguageOption("", R.string.kake_lang_system),
            LanguageOption("en", R.string.kake_lang_en),
            LanguageOption("ar", R.string.kake_lang_ar),
            LanguageOption("fr", R.string.kake_lang_fr),
            LanguageOption("de", R.string.kake_lang_de),
            LanguageOption("es", R.string.kake_lang_es),
            LanguageOption("ja", R.string.kake_lang_ja)
        )

        fun createIntent(context: Context): Intent {
            return Intent(context, SettingsActivity::class.java)
        }
    }
}
