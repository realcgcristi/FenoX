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

# jgit's optional jmx statistics have no android runtime
-assumenosideeffects class org.eclipse.jgit.util.Monitoring {
    public static javax.management.ObjectInstance registerMBean(java.lang.Object, java.lang.String);
}
-dontwarn java.lang.management.ManagementFactory
-dontwarn javax.management.InstanceAlreadyExistsException
-dontwarn javax.management.InstanceNotFoundException
-dontwarn javax.management.JMException
-dontwarn javax.management.MBeanRegistrationException
-dontwarn javax.management.MBeanServer
-dontwarn javax.management.MalformedObjectNameException
-dontwarn javax.management.NotCompliantMBeanException
-dontwarn javax.management.ObjectInstance
-dontwarn javax.management.ObjectName

# jgit loads localized messages by class and field name
-keep class * extends org.eclipse.jgit.nls.TranslationBundle {
    public <init>();
    public java.lang.String *;
}

# ml kit discovers these constructors from the manifest
-keep class com.google.mlkit.** implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
}

-keep class com.local.filemanager.data.FileBridge { public <init>(); }
-keep class com.local.filemanager.data.FileRoot { public <init>(); }
