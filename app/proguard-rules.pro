# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# ProGuard / R8 Rules for NeoPad

# 1. Preserve line numbers & debug stacktraces
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# 2. Google Play Billing v7
-keep class com.android.billingclient.** { *; }
-keep interface com.android.billingclient.** { *; }

# 3. Google Mobile Ads (AdMob)
-keep class com.google.android.gms.ads.** { *; }
-keep interface com.google.android.gms.ads.** { *; }

# 4. ViewBinding & DataBinding
-keepclassmembers class * extends androidx.databinding.ViewDataBinding {
    public static *** inflate(...);
    public static *** bind(...);
}

# 5. NeoPad Model classes
-keep class com.majorware.neopad.PadSkin { *; }
-keep class com.majorware.neopad.PadSkin$Builder { *; }
