# Alpha Player — installer la version 1.2.0

Fichier à installer : `AlphaPlayer-1.2.0.apk` (compatible ARM 32 et 64 bits, Android 8 et plus).
Lien direct : https://github.com/ascisse1/mali-player/releases/download/v1.2.0/AlphaPlayer-1.2.0.apk

> Si une version bêta est déjà installée, la **désinstaller d'abord** (Paramètres → Applications → Alpha Player → Désinstaller) :
> la version 1.0.0 est signée avec une nouvelle clé et Android refuse de l'installer par-dessus une bêta.

## Installation sur la box H96 MAX

**Avec l'application Downloader (AFTVnews)**
1. Installer « Downloader by AFTVnews » depuis le Play Store de la box (ou son APK depuis aftvnews.com).
2. Dans Downloader, saisir le lien direct ci-dessus (ou le code numérique créé sur https://go.aftvnews.com/), puis « Go ».
3. À la fin du téléchargement, choisir « Installer ». Si Android le demande, autoriser Downloader à installer des applications inconnues.

**Par clé USB**
1. Copier `AlphaPlayer-1.2.0.apk` sur une clé USB et la brancher sur la box.
2. Sur la box : Paramètres → Sécurité → autoriser les « sources inconnues » pour le gestionnaire de fichiers.
3. Ouvrir le gestionnaire de fichiers, aller sur la clé, sélectionner le fichier, puis « Installer ».

**Par le réseau (si le débogage est activé sur la box)**
1. Sur la box : Paramètres → À propos → appuyer 7 fois sur « Numéro de build », puis Options pour les développeurs → activer « Débogage USB » / « Débogage réseau ».
2. Sur le PC : `adb connect <adresse IP de la box>` puis `adb install AlphaPlayer-1.2.0.apk`.

Cette seconde méthode est la plus utile pour la suite : elle permet de relever les mesures réelles de la box (processeur, décodeurs, mémoire).

## Première connexion

- **Xtream Codes** : saisir l'adresse du serveur, l'identifiant et le mot de passe.
- **Liste M3U** : coller le lien. Un lien du type `…/get.php?username=…&password=…` est reconnu et passe automatiquement par l'API Xtream (chargement bien plus rapide).
- La touche OK / Entrée du clavier sur le dernier champ lance la connexion.
- Les films et les séries se chargent à la première ouverture de leur onglet (environ une minute pour un très gros catalogue).

## À savoir pendant le test

- Le compte n'autorise qu'**une connexion à la fois** : fermer les autres lecteurs utilisant le même compte.
- Si le message « Le fournisseur refuse la connexion (code 458) » apparaît : patienter quelques minutes. L'application n'insiste pas, volontairement.
- Zapper très vite entre de nombreuses chaînes peut déclencher ce refus côté fournisseur.
- Touches : Haut/Bas = chaîne suivante/précédente, OK = liste des chaînes, 0 = chaîne précédente, Retour = quitter.

## Ce qu'il serait utile de me rapporter

1. Onglet **Diagnostic** : le modèle, le processeur, la mémoire et la liste des décodeurs affichés (une photo de l'écran suffit).
2. Onglet **Auto Pilot** après 10 minutes de lecture : coupures, reconnexions, « blocages de décodage », score de stabilité.
3. Les chaînes qui ne démarrent pas, avec le message affiché.
4. Le temps ressenti pour changer de chaîne.

## Limites connues

- Essayée sur un émulateur Android 14 uniquement, **jamais sur une H96 MAX réelle** : la stabilité sur la box reste à confirmer par l'usage.
- Vérifié sur émulateur : installation, lancement, connexion, catalogue, lecture, décodage audio AC-3 / E-AC-3 / MP2 / AAC (décodeur actif relevé, son non écouté : l'émulateur est muet), avance dans un film, reprise ou redémarrage.
- Non vérifié : son réellement entendu sur la box, guide des programmes, zapping prolongé.
- Le trafic passe en HTTP non chiffré quand le fournisseur ne propose pas HTTPS : ne pas réutiliser le mot de passe IPTV ailleurs.
- Dans un film : Gauche/Droite = reculer/avancer (maintenir pour accélérer), OK = pause. À la réouverture, l'application propose de reprendre ou de recommencer.
