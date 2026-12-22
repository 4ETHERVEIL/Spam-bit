# Aturan ProGuard/R8 tambahan.
# Saat ini isMinifyEnabled = false, jadi file ini hanya placeholder.
# OkHttp & org.json sudah membawa aturan yang diperlukan bila nanti minify diaktifkan.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
