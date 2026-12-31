# loaded by name by the remote clients, security providers and native ocr engine
-keep class !com.jcraft.jsch.*Connector,!com.jcraft.jsch.JUnixSocketFactory,!com.jcraft.jsch.Log4j2Logger,com.jcraft.jsch.** { *; }
-keep class org.bouncycastle.jce.provider.** { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class com.googlecode.tesseract.android.** { *; }
-keepnames class * implements androidx.navigation3.runtime.NavKey

# optional jpeg 2000, expression language and kerberos integrations
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn com.gemalto.jp2.JP2Encoder
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**

# jna desktop window handles
-dontwarn java.awt.Component
-dontwarn java.awt.GraphicsEnvironment
-dontwarn java.awt.HeadlessException
-dontwarn java.awt.Window

-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keep class com.kyant.taglib.** { *; }
