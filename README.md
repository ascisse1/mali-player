# Alpha Player

Lecteur IPTV pour box Android TV (conçu pour la H96 MAX, Android 11, 2 Go de RAM). Kotlin, Media3/ExoPlayer, Room.

L'application ne contient aucune chaîne ni aucun abonnement : l'utilisateur saisit lui-même son accès Xtream Codes ou son lien M3U.

- Téléchargement : [AlphaPlayer-1.3.0.apk](https://github.com/ascisse1/mali-player/releases/download/v1.3.0/AlphaPlayer-1.3.0.apk)
- Installation : [docs/GUIDE_INSTALLATION.md](docs/GUIDE_INSTALLATION.md)
- Nouveautés : [docs/ALPHA_PLAYER_CHANGELOG.md](docs/ALPHA_PLAYER_CHANGELOG.md)
- Audit technique : [docs/ALPHA_PLAYER_AUDIT.md](docs/ALPHA_PLAYER_AUDIT.md)

## Compiler

JDK 17 et Android SDK 35 requis.

```
./gradlew testDebugUnitTest assembleRelease
```

Sans fichier `keystore.properties` (non versionné), la variante release est signée avec la clé de debug.
