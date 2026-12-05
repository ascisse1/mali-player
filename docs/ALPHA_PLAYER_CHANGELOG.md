# Alpha Player — journal des versions

## 1.0.0 (2026-12-05)

- Son : décodeur logiciel FFmpeg intégré pour AC-3, E-AC-3, DTS, MP2 quand la box n'a pas de décodeur matériel ; sortie PCM par défaut (passthrough désactivable dans Réglages).
- Films et séries : barre de progression, avance/recul à la télécommande (10 s à 3 min selon la durée d'appui), reprise à la dernière position ou redémarrage depuis le début.
- Interface : nouvelle charte (rail latéral, accueil avec recherche et catégories, carte d'état réseau).
- Fournisseur : code HTTP 458/429 reconnu comme limite de connexions (pas de nouvelle tentative en boucle) ; lien `get.php` converti en connexion par API Xtream ; délai de lecture porté à 120 s pour les très grosses listes.
- Sécurité : les appels portant les identifiants ne suivent une redirection que vers le même hôte et jamais de HTTPS vers HTTP ; validation TLS jamais désactivée ; aucun serveur prérempli.
- Signature : clé de publication définitive (désinstaller toute bêta avant d'installer).

## 1.0.0-beta2 / beta1 (2026-12-04)

Versions d'essai internes, signées avec une clé de test.
