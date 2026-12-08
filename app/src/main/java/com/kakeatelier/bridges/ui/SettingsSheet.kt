package com.kakeatelier.bridges.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.core.net.toUri
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.kakeatelier.bridges.R
import com.kakeatelier.bridges.data.ProgressRepository
import com.kakeatelier.bridges.databinding.SheetSettingsBinding
import com.kakeatelier.bridges.engine.PaperTheme
import com.kakeatelier.bridges.monetization.AdConfig
import com.kakeatelier.bridges.monetization.BillingManager
import com.kakeatelier.bridges.monetization.ConsentAndAdsManager

/**
 * Clean preferences sheet handling:
 * - 3 bespoke drafting paper themes (including Rewarded-Ad unlock for Sunlit Cedar)
 * - Sound & Haptics toggles
 * - 6-language + System default selector via AppCompatDelegate.setApplicationLocales
 * - Remove Ads IAP, Restore Purchases, UMP Privacy Options, and Privacy Policy browser link
 */
object SettingsSheet {

    private data class LanguageOption(val tag: String, val labelRes: Int)

    private val LANGUAGES = listOf(
        LanguageOption("", R.string.kake_lang_system),
        LanguageOption("en", R.string.kake_lang_en),
        LanguageOption("de", R.string.kake_lang_de),
        LanguageOption("fr", R.string.kake_lang_fr),
        LanguageOption("ja", R.string.kake_lang_ja),
        LanguageOption("es", R.string.kake_lang_es),
        LanguageOption("ar", R.string.kake_lang_ar)
    )

    fun show(
        activity: Activity,
        progressRepo: ProgressRepository,
        adsManager: ConsentAndAdsManager,
        billingManager: BillingManager,
        onThemeChanged: (PaperTheme) -> Unit,
        onAdsRemovedChanged: (Boolean) -> Unit
    ): BottomSheetDialog {
        val dialog = BottomSheetDialog(activity, R.style.ThemeOverlay_KakeBridges_BottomSheetDialog)
        val binding = SheetSettingsBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(binding.root)

        val density = activity.resources.displayMetrics.density

        fun renderThemeChrome() {
            val selected = progressRepo.getSelectedTheme()
            val palette = ThemePalette.forTheme(selected)
            val cedarUnlocked = progressRepo.isCedarThemeUnlocked()

            binding.settingsSheetScroll.setBackgroundColor(palette.surfaceTile)
            binding.settingsSheetRoot.setBackgroundColor(palette.surfaceTile)
            binding.settingsHandle.background = GradientDrawable().apply {
                setColor(palette.gridLine)
                cornerRadius = 2f * density
            }
            binding.tvSettingsTitle.setTextColor(palette.numeral)
            binding.btnSettingsClose.setColorFilter(palette.numeral)

            listOf(
                binding.tvSectionPaper,
                binding.tvSectionFeel,
                binding.tvSectionLanguage,
                binding.tvSectionSupport
            ).forEach { it.setTextColor(palette.mutedText) }

            listOf(
                binding.settingsDivider1,
                binding.settingsDivider2,
                binding.settingsDivider3
            ).forEach { it.setBackgroundColor(palette.gridLine) }

            binding.tvSoundLabel.setTextColor(palette.numeral)
            binding.tvHapticsLabel.setTextColor(palette.numeral)

            // Style each swatch in its true paper colors so users feel the material immediately
            styleSwatch(
                container = binding.swatchPorcelain,
                dot = binding.dotPorcelain,
                title = binding.tvSwatchPorcelain,
                check = binding.checkPorcelain,
                swatchPalette = ThemePalette.PORCELAIN_INDIGO,
                isSelected = selected == PaperTheme.PORCELAIN_INDIGO,
                activeAccent = palette.brassPin
            )
            styleSwatch(
                container = binding.swatchHarbor,
                dot = binding.dotHarbor,
                title = binding.tvSwatchHarbor,
                check = binding.checkHarbor,
                swatchPalette = ThemePalette.DEEP_HARBOR,
                isSelected = selected == PaperTheme.DEEP_HARBOR,
                activeAccent = palette.brassPin
            )
            styleSwatch(
                container = binding.swatchCedar,
                dot = binding.dotCedar,
                title = binding.tvSwatchCedar,
                check = binding.checkCedar,
                swatchPalette = ThemePalette.SUNLIT_CEDAR,
                isSelected = selected == PaperTheme.SUNLIT_CEDAR,
                activeAccent = palette.brassPin
            )

            binding.lockCedar.setColorFilter(ThemePalette.SUNLIT_CEDAR.brassPin)
            binding.tvCedarLockNote.setTextColor(ThemePalette.SUNLIT_CEDAR.mutedText)
            if (cedarUnlocked) {
                binding.lockCedar.visibility = View.GONE
                binding.tvCedarLockNote.visibility = View.GONE
                binding.checkCedar.visibility =
                    if (selected == PaperTheme.SUNLIT_CEDAR) View.VISIBLE else View.INVISIBLE
            } else {
                binding.lockCedar.visibility = View.VISIBLE
                binding.tvCedarLockNote.visibility = View.VISIBLE
                binding.checkCedar.visibility = View.GONE
            }

            // Style switches
            val thumbColors = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(palette.onPrimaryButton, palette.surfaceTile)
            )
            val trackColors = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(palette.primaryButton, palette.gridLine)
            )
            binding.switchSound.thumbTintList = thumbColors
            binding.switchSound.trackTintList = trackColors
            binding.switchHaptics.thumbTintList = thumbColors
            binding.switchHaptics.trackTintList = trackColors

            // Style language chips
            populateLanguageChips(activity, binding, palette, progressRepo, dialog)

            // Remove Ads & Support buttons
            val adsRemoved = progressRepo.isAdsRemoved()
            if (adsRemoved) {
                binding.btnRemoveAds.background = palette.hairlineSurface(
                    activity,
                    fillColor = palette.satisfiedFill,
                    strokeColor = palette.satisfiedRim,
                    cornerRadiusDp = 6f,
                    strokeWidthDp = 1f
                )
                binding.tvRemoveAdsTitle.setText(R.string.kake_settings_ads_removed)
                binding.tvRemoveAdsTitle.setTextColor(palette.satisfiedRim)
                binding.tvRemoveAdsDesc.setText(R.string.kake_settings_ads_removed_desc)
                binding.tvRemoveAdsDesc.setTextColor(palette.mutedText)
                binding.btnRemoveAds.isEnabled = false
            } else {
                binding.btnRemoveAds.background = palette.interactiveSurface(
                    activity,
                    fillColor = palette.primaryButton,
                    strokeColor = palette.primaryButton,
                    cornerRadiusDp = 12f,
                    strokeWidthDp = 0f
                )
                binding.tvRemoveAdsTitle.setText(R.string.kake_settings_remove_ads)
                binding.tvRemoveAdsTitle.setTextColor(palette.onPrimaryButton)
                binding.tvRemoveAdsDesc.text = activity.getString(
                    R.string.kake_settings_remove_ads_desc,
                    billingManager.getRemoveAdsPrice()
                )
                binding.tvRemoveAdsDesc.setTextColor(
                    ThemePalette.withAlpha(palette.onPrimaryButton, 215)
                )
                binding.btnRemoveAds.isEnabled = true
            }

            val rowBg = palette.interactiveSurface(
                activity,
                fillColor = palette.canvas,
                strokeColor = palette.gridLine,
                cornerRadiusDp = 12f,
                strokeWidthDp = 1f
            )
            binding.btnRestorePurchases.background = rowBg
            binding.btnRestorePurchases.setTextColor(palette.numeral)

            binding.btnPrivacyOptions.visibility =
                if (adsManager.isPrivacyOptionsRequired) View.VISIBLE else View.GONE
            binding.btnPrivacyOptions.background = palette.interactiveSurface(
                activity,
                fillColor = palette.canvas,
                strokeColor = palette.gridLine,
                cornerRadiusDp = 12f,
                strokeWidthDp = 1f
            )
            binding.btnPrivacyOptions.setTextColor(palette.numeral)

            binding.btnPrivacyPolicy.background = palette.interactiveSurface(
                activity,
                fillColor = palette.canvas,
                strokeColor = palette.gridLine,
                cornerRadiusDp = 12f,
                strokeWidthDp = 1f
            )
            binding.tvPrivacyPolicyLabel.setTextColor(palette.numeral)
            binding.ivPrivacyExternal.setColorFilter(palette.mutedText)
        }

        // Initial toggle values
        binding.switchSound.isChecked = progressRepo.isSoundEnabled()
        binding.switchHaptics.isChecked = progressRepo.isHapticsEnabled()

        binding.switchSound.setOnCheckedChangeListener { _, isChecked ->
            progressRepo.setSoundEnabled(isChecked)
        }
        binding.switchHaptics.setOnCheckedChangeListener { _, isChecked ->
            progressRepo.setHapticsEnabled(isChecked)
        }

        // Theme selections
        binding.swatchPorcelain.setOnClickListener {
            progressRepo.setSelectedTheme(PaperTheme.PORCELAIN_INDIGO)
            renderThemeChrome()
            onThemeChanged(PaperTheme.PORCELAIN_INDIGO)
        }
        binding.swatchHarbor.setOnClickListener {
            progressRepo.setSelectedTheme(PaperTheme.DEEP_HARBOR)
            renderThemeChrome()
            onThemeChanged(PaperTheme.DEEP_HARBOR)
        }
        binding.swatchCedar.setOnClickListener {
            if (progressRepo.isCedarThemeUnlocked()) {
                progressRepo.setSelectedTheme(PaperTheme.SUNLIT_CEDAR)
                renderThemeChrome()
                onThemeChanged(PaperTheme.SUNLIT_CEDAR)
            } else {
                adsManager.showRewardedAd(
                    activity = activity,
                    onRewardEarned = {
                        progressRepo.unlockCedarTheme()
                        progressRepo.setSelectedTheme(PaperTheme.SUNLIT_CEDAR)
                        Toast.makeText(
                            activity,
                            R.string.kake_theme_unlocked_toast,
                            Toast.LENGTH_SHORT
                        ).show()
                        renderThemeChrome()
                        onThemeChanged(PaperTheme.SUNLIT_CEDAR)
                    },
                    onUnavailable = {
                        Toast.makeText(
                            activity,
                            R.string.kake_hint_ad_unavailable,
                            Toast.LENGTH_LONG
                        ).show()
                    }
                )
            }
        }

        // Billing actions
        binding.btnRemoveAds.setOnClickListener {
            billingManager.launchRemoveAdsPurchase(activity) { statusMessage ->
                activity.runOnUiThread {
                    if (statusMessage.isNotBlank()) {
                        Toast.makeText(activity, statusMessage, Toast.LENGTH_LONG).show()
                    }
                    renderThemeChrome()
                    if (progressRepo.isAdsRemoved()) {
                        onAdsRemovedChanged(true)
                    }
                }
            }
        }

        binding.btnRestorePurchases.setOnClickListener {
            billingManager.restorePurchases { restored ->
                activity.runOnUiThread {
                    val msgRes = if (restored) {
                        R.string.kake_settings_restore_found
                    } else {
                        R.string.kake_settings_restore_none
                    }
                    Toast.makeText(activity, msgRes, Toast.LENGTH_LONG).show()
                    renderThemeChrome()
                    if (restored) {
                        onAdsRemovedChanged(true)
                    }
                }
            }
        }

        // UMP GDPR/CCPA Privacy Options Form
        binding.btnPrivacyOptions.setOnClickListener {
            adsManager.showPrivacyOptionsForm(activity) {
                activity.runOnUiThread { renderThemeChrome() }
            }
        }

        // External Privacy Policy link
        binding.btnPrivacyPolicy.setOnClickListener {
            try {
                val intent = Intent(Intent.ACTION_VIEW, AdConfig.PRIVACY_POLICY_URL.toUri())
                activity.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(activity, R.string.kake_browser_unavailable, Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnSettingsClose.setOnClickListener { dialog.dismiss() }

        renderThemeChrome()
        dialog.show()
        return dialog
    }

    private fun styleSwatch(
        container: View,
        dot: View,
        title: android.widget.TextView,
        check: android.widget.ImageView,
        swatchPalette: ThemePalette,
        isSelected: Boolean,
        activeAccent: Int
    ) {
        val ctx = container.context
        val density = ctx.resources.displayMetrics.density
        container.background = swatchPalette.interactiveSurface(
            context = ctx,
            fillColor = swatchPalette.canvas,
            strokeColor = if (isSelected) activeAccent else swatchPalette.gridLine,
            cornerRadiusDp = 12f,
            strokeWidthDp = if (isSelected) 2.2f else 1f
        )
        dot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(swatchPalette.surfaceTile)
            setStroke((2f * density).toInt().coerceAtLeast(2), swatchPalette.bridge)
        }
        title.setTextColor(swatchPalette.numeral)
        check.setColorFilter(swatchPalette.satisfiedRim)
        check.visibility = if (isSelected) View.VISIBLE else View.INVISIBLE
    }

    private fun populateLanguageChips(
        activity: Activity,
        binding: SheetSettingsBinding,
        palette: ThemePalette,
        progressRepo: ProgressRepository,
        dialog: BottomSheetDialog
    ) {
        val currentTag = progressRepo.getLanguageTag()
        val density = activity.resources.displayMetrics.density
        binding.languageChipGroup.removeAllViews()

        for (option in LANGUAGES) {
            val isSelected = option.tag == currentTag
            val chip = Chip(activity).apply {
                text = activity.getString(option.labelRes)
                isCheckable = true
                isChecked = isSelected
                isCheckedIconVisible = false
                minHeight = (48f * density).toInt()
                setEnsureMinTouchTargetSize(true)
                shapeAppearanceModel = shapeAppearanceModel.toBuilder()
                    .setAllCornerSizes(6f * density)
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
                        dialog.dismiss()
                        ThemePalette.applySavedLocaleIfNeeded(option.tag)
                    }
                }
            }
            binding.languageChipGroup.addView(chip)
        }
    }
}
