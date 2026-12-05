# ALPHA PLAYER — règles R8.
# Room, Media3, Coil, OkHttp et Gson (API streaming uniquement, sans réflexion)
# embarquent leurs propres règles consommateur. Rien de spécifique n'est requis.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Décodeur audio FFmpeg : chargé par réflexion par DefaultRenderersFactory.
-keep class androidx.media3.decoder.ffmpeg.** { *; }
