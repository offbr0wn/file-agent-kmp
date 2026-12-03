# R8 rules for the release build. Most libraries bring their own rules; these cover the ones that don't.

# On-phone AI (LiteRT-LM). Its native code calls back into these classes by name, and the
# library ships no rules of its own.
-keep class com.google.ai.edge.litertlm.** { *; }

# NAS (SMB) client. smbj, its event bus (mbassador, finds handlers by reflection), the DCE/RPC
# add-on and the BouncyCastle crypto it loads are kept whole so NAS sign-in works as before.
-keep class com.hierynomus.** { *; }
-keep class net.engio.mbassy.** { *; }
-keep class com.rapid7.client.dcerpc.** { *; }
-keep class org.bouncycastle.** { *; }

# Saved settings store enum names (provider, theme, reply style), so they must not change.
-keepclassmembers enum dev.fileagent.** { *; }

# Sign in with Google loads the Play Services provider by name.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }

# Classes that only exist on desktop Java, referenced by smbj, mbassador and dcerpc code
# paths the app never uses (Kerberos, EL filters, RMI).
-dontwarn java.rmi.**
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**

# Keeps file and line numbers in crash reports. The mapping file turns names back.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
