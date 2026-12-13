# ==============================================================================
# R8 / ProGuard Rules — KAKÉ — Pure Logic Bridges (com.kakeatelier.bridges)
# ==============================================================================

# Preserve generic signatures, inner classes, and runtime annotations required by SDKs & Kotlin
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,AnnotationDefault
-keepattributes SourceFile,LineNumberTable

# ------------------------------------------------------------------------------
# Google Mobile Ads (play-services-ads:23.6.0) & Mediation Adapters
# ------------------------------------------------------------------------------
-keep class com.google.android.gms.ads.** { *; }
-keep class com.google.ads.** { *; }
-keep public class * extends com.google.android.gms.ads.mediation.Adapter {
    public <init>();
}
-keep public class * extends com.google.android.gms.ads.mediation.MediationAdapter {
    public <init>();
}

# ------------------------------------------------------------------------------
# Google User Messaging Platform / GDPR & CCPA Consent (user-messaging-platform:3.1.0)
# ------------------------------------------------------------------------------
-keep class com.google.android.ump.** { *; }

# ------------------------------------------------------------------------------
# Google Play Billing Library v7 (billing-ktx:7.1.1)
# ------------------------------------------------------------------------------
-keep class com.android.billingclient.** { *; }
-keep class com.android.vending.billing.** { *; }

# ------------------------------------------------------------------------------
# KAKÉ Core Data Models, Engine Contracts & Monetization Config
# ------------------------------------------------------------------------------
-keep class com.kakeatelier.bridges.engine.Difficulty { *; }
-keep class com.kakeatelier.bridges.engine.PaperTheme { *; }
-keep class com.kakeatelier.bridges.engine.DeductionRule { *; }
-keep class com.kakeatelier.bridges.engine.Island { *; }
-keep class com.kakeatelier.bridges.engine.EdgeKey { *; }
-keep class com.kakeatelier.bridges.engine.Puzzle { *; }
-keep class com.kakeatelier.bridges.engine.HintStep { *; }
-keep class com.kakeatelier.bridges.engine.BoardState { *; }
-keep class com.kakeatelier.bridges.engine.SolveResult { *; }
-keep class com.kakeatelier.bridges.data.DifficultyStats { *; }
-keep class com.kakeatelier.bridges.data.SavedBoardSnapshot { *; }
-keep class com.kakeatelier.bridges.monetization.AdConfig { *; }
-keep class com.kakeatelier.bridges.monetization.RemoteAdConfigSnapshot { *; }
-keep class com.kakeatelier.bridges.monetization.RemoteAdConfigManager { *; }

# ------------------------------------------------------------------------------
# Custom Android Views inflated from XML layouts
# ------------------------------------------------------------------------------
-keep public class com.kakeatelier.bridges.ui.** extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# ------------------------------------------------------------------------------
# Security Hardening: Strip verbose/debug logging calls in release builds
# ------------------------------------------------------------------------------
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
