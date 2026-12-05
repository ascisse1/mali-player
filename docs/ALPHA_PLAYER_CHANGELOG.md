# Alpha Player — journal des versions

## 1.1.0 (2026-12-05) — essais sur émulateur ; essai sur la box à faire

- Films et Séries : vitrine avec le titre ciblé mis en avant en haut, puis des rangées horizontales d'affiches (Reprendre, Ma liste, Ajouts récents, une rangée par catégorie) ; boutons Recherche et Catégories.
- Fiche film (année, durée, note, genre, résumé, distribution ; Lecture/Reprendre, Recommencer, Ma liste) et fiche série (saisons, épisodes avec vignette et avancement, bouton « épisode à suivre »).
- Épisode suivant : compte à rebours en fin d'épisode, bouton « Épisode suivant » dans les options (désactivable dans Réglages).
- Recherche globale (chaînes, films, séries) avec recherche vocale quand la box la propose.
- Direct : numéro de chaîne, zapping en tapant le numéro, barre d'avancement du programme en cours, marqueur « dernière lecture en échec », chaîne introuvable (404) signalée sans nouvelles tentatives.
- Lecteur : format d'image mémorisé par flux, vitesse de lecture (films/séries), minuterie de veille.
- Catégories : les catégories vides ne sont plus affichées ; appui long sur une catégorie pour la verrouiller ou la masquer (réaffichage depuis Réglages).
- Plusieurs comptes : ajout, changement et déconnexion, chaque compte ayant sa propre base (catalogue, favoris, historique).
- Mise à jour : vérification de la dernière version publiée sur GitHub (une fois par jour et à la demande), téléchargement et installation après confirmation.
- Accueil : rangées Reprendre, Chaînes récentes, Chaînes favorites, Ma liste, Nouveaux films, Nouvelles séries.
- Mise à niveau depuis la 1.0.0 sans perte : compte, catalogue, favoris et positions de reprise sont conservés.
- Sécurité : une source HTTPS ne suit plus de redirection vers HTTP.

Non réalisé dans cette version : profils familiaux, score de qualité réseau.

## 1.0.0 (2026-12-05)

- Son : décodeur logiciel FFmpeg intégré pour AC-3, E-AC-3, DTS, MP2 quand la box n'a pas de décodeur matériel ; sortie PCM par défaut (passthrough désactivable dans Réglages).
- Films et séries : barre de progression, avance/recul à la télécommande (10 s à 3 min selon la durée d'appui), reprise à la dernière position ou redémarrage depuis le début.
- Interface : nouvelle charte (rail latéral, accueil avec recherche et catégories, carte d'état réseau).
- Fournisseur : code HTTP 458/429 reconnu comme limite de connexions (pas de nouvelle tentative en boucle) ; lien `get.php` converti en connexion par API Xtream ; délai de lecture porté à 120 s pour les très grosses listes.
- Sécurité : les appels portant les identifiants ne suivent une redirection que vers le même hôte et jamais de HTTPS vers HTTP ; validation TLS jamais désactivée ; aucun serveur prérempli.
- Signature : clé de publication définitive (désinstaller toute bêta avant d'installer).

## 1.0.0-beta2 / beta1 (2026-12-04)

Versions d'essai internes, signées avec une clé de test.
