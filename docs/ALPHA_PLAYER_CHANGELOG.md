# Alpha Player — journal des versions

## 1.5.0 (2026-12-11) — Sport, bandes-annonces, auto-réparation audio

- **Tuile Sport** sur l'accueil : ouvre la TV en direct limitée aux catégories et chaînes de sport, reconnues à leur nom (« SPORT », « FOOT », « beIN », « DAZN »…). Pas de scores ni de calendrier : l'application n'a aucune source de données sportives.
- **Bande-annonce** : bouton sur la fiche d'un film ou d'une série quand le fournisseur en référence une ; elle s'ouvre dans l'application YouTube du boîtier.
- **Auto-réparation du son** : si le décodeur audio du boîtier échoue, la lecture reprend une fois avec le décodeur logiciel, sans intervention.
- **Rattrapage (replay)** : Paramètres indique si le fournisseur annonce des archives et sur combien de chaînes. La lecture en rattrapage elle-même n'est pas encore intégrée.
- La tuile « Actualiser le catalogue » laisse sa place à Sport ; l'actualisation reste dans Paramètres.
- Inclut les filtres de la 1.4.0 (jamais publiée séparément).

## 1.4.0 (2026-12-11) — filtres Films et Séries

- Bouton **Filtres** dans Films et dans Séries : langue (français / VF uniquement), année de sortie, genre, acteur, et tri (ordre du fournisseur, ajouts récents, année, note, titre).
- « Français uniquement » est conservé d'une session à l'autre.
- La langue est déduite du titre et du nom de la catégorie (« FR | … », « VF », « TRUEFRENCH », « MULTI »…) ; l'année vient du fournisseur ou du titre. Genre et acteur ne sont proposés que si le fournisseur les envoie dans son catalogue ; sinon le filtre indique « non fourni par le fournisseur ».
- À la première ouverture de Films et de Séries après la mise à jour, le catalogue est rechargé une fois pour remplir ces informations.

## 1.3.0 (2026-12-11) — accueil en tuiles

- **Accueil en tableau de bord** : une grande tuile TV EN DIRECT, deux tuiles FILMS et SÉRIES, puis une tuile par outil (Guide TV, Favoris, Recherche, Historique, Test de connexion, Actualiser le catalogue, Diagnostic, Paramètres). En haut : heure, date, bouton Comptes. En bas : date d'expiration de l'abonnement et compte utilisé. Le menu latéral disparaît ; la touche Retour ramène à l'accueil.
- **Films et Séries** : catégories à gauche, grille d'affiches à droite, recherche dans la rubrique. L'ancienne vitrine en rangées reste disponible (Paramètres → Présentation des films et séries).
- Chaque tuile ouvre une fonction réellement présente. Le rattrapage (« catch-up ») et le multi-écran n'existent pas dans Alpha Player et n'ont donc pas de tuile.

## 1.2.1 (2026-12-11)

- Lecteur : le cadre de statistiques (profil, tampon, débit…) ne réapparaît plus tout seul à chaque lecture. Il reste disponible dans les options du lecteur (« Afficher les statistiques ») et se referme au même endroit ou en quittant la lecture.

## 1.2.0 (2026-12-10) — stabilité et test de débit

- **Blocages** : un flux n'est plus relancé tant que des données arrivent. Auparavant, toute attente de 15 à 20 s provoquait une nouvelle connexion (« Flux figé… relance »), même sur une connexion simplement lente : la relance jetait ce qui était déjà reçu et empêchait la lecture de repartir. Désormais la relance n'a lieu que si le serveur n'envoie plus rien pendant 20 s, ou si l'image reste bloquée 80 s malgré des données reçues.
- **Messages du lecteur** réécrits : pendant une attente, l'écran indique le débit réellement reçu et, quand il est connu, celui que la chaîne demande (« Connexion trop lente pour cette chaîne : 1,2 Mb/s reçus, il en faut environ 4,0 »). Les interventions de l'Auto Pilot disent ce qui se passe et ce que l'application fait.
- **Mode AUTO : stabilité en priorité.** Grande réserve de vidéo dès le départ (relevée encore après des coupures), délais réseau tolérants, choix de qualité prudent sur les flux multi-qualités. Contrepartie : le changement de chaîne demande environ une seconde de plus.
- **Test de débit** (onglet Auto Pilot, bouton « Tester ma connexion ») : réception, envoi, temps de réponse et variation, mesurés vers un point neutre (Cloudflare), jamais vers le fournisseur IPTV. Environ 20 s, 32 Mo de données au plus. Le résultat dit ce que la connexion permet (SD, HD, Full HD, 4K) et le compare au débit de la dernière chaîne regardée.
- **Auto Pilot** : un seul bouton lance le test complet (Wi-Fi, serveur IPTV, débit) et une conclusion en clair apparaît en haut de l'écran, avec le premier point à corriger.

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
