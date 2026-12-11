# Alpha Player — Audit du projet existant

Date : 4 décembre 2026 · Version auditée : `1.0.0-h96max` (debug) · Périmètre : tout le dépôt (`app/`, Gradle, manifest, ressources, tests).

Cet audit décrit ce qui existe **réellement dans le code**, pas ce que l'interface laisse supposer. Chaque fonctionnalité est classée : **vérifiée** (exécutée sur émulateur ou couverte par test unitaire), **codée non vérifiée** (compile, jamais exécutée en conditions réelles), ou **absente**.

---

## 1. Langage, frameworks, dépendances

| Élément | Version | État |
|---|---|---|
| Kotlin | 2.1.20 | à jour |
| Android Gradle Plugin / Gradle | 8.10.1 / 8.11.1 | à jour |
| compileSdk / targetSdk / minSdk | 35 / 34 / 26 | correct pour Android 11 (API 30) |
| AndroidX Media3 (exoplayer, exoplayer-hls, ui) | 1.9.0 | version à revérifier avant chaque release (voir §7) |
| Room | 2.7.1 | à jour |
| OkHttp | 4.12.0 | stable (branche 4.x maintenue ; 5.x existe, migration non nécessaire) |
| Gson (lecture en flux uniquement) | 2.11.0 | stable |
| Coil | 2.7.0 | stable (Coil 3 existe, migration non nécessaire) |
| Coroutines / Lifecycle / AppCompat | 1.10.2 / 2.9.2 / 1.7.1 | à jour |

Aucune bibliothèque native : l'APK est indépendant de l'architecture (ARM32/ARM64). Aucune dépendance inutile détectée.

**Modules Media3 absents** : `media3-exoplayer-dash`, `media3-exoplayer-rtsp`, `media3-session`, `media3-datasource-okhttp`. Conséquence directe : DASH et RTSP ne sont pas lisibles aujourd'hui, et il n'y a ni MediaSession ni MediaController.

## 2. Architecture actuelle

Module unique `app`, package `com.alpha.player`, ~5 400 lignes de code + ~1 060 lignes de tests.

```
ui/        Activités et fragments (Views + ViewBinding, navigation télécommande)
player/    PlayerEngine (ExoPlayer unique) + logique pure : profils, buffer,
           récupération d'erreurs, reconnexion, LoopGuard, métriques
diag/      Diagnostic appareil, sonde réseau, verdict réseau, Smart Doctor
data/      Room (catalogue, favoris, historique, EPG), Xtream, M3U,
           réglages, stockage chiffré des identifiants, Repository
core/      Redact (masquage des identifiants)
AlphaApp   Graphe de dépendances manuel (AppGraph)
```

Points forts :
- MVVM avec `StateFlow`, injection manuelle simple, pas de service permanent.
- La logique décisionnelle (buffer, classification d'erreurs, reconnexion, anti-boucle, score de stabilité, diagnostics) est **pure et testée** sans Android.
- Un seul `ExoPlayer`, réutilisé entre deux zaps.

Points faibles :
- `PlayerEngine.kt` (711 lignes) cumule construction du lecteur, écoute des événements, récupération, watchdog et journal Auto Pilot.
- `PlayerActivity.kt` (651 lignes) porte encore une partie de l'orchestration (zapping, débounce, panneau de chaînes).
- **Aucune machine à états explicite** : l'état de lecture est déduit des états ExoPlayer et de drapeaux internes.
- Le moteur vit dans l'activité du lecteur : pas de MediaSession, pas de Picture-in-Picture.

## 3. Moteur vidéo

AndroidX Media3 ExoPlayer — le bon choix, à conserver. Configuré avec `DefaultLoadControl` paramétré par profil, `AdaptiveTrackSelection`, repli de décodeur activé, extracteur MPEG-TS tolérant, politique d'erreur de chargement à 2 essais.

| Protocole | État réel |
|---|---|
| HLS | **vérifié** (lecture réelle sur émulateur, flux multi-variantes) |
| MPEG-TS sur HTTP | codé non vérifié (aucun flux de test TS disponible hors fournisseur) |
| MP4 / HTTP progressif | codé non vérifié (un MP4 est dans la liste de test, non lancé) |
| MPEG-DASH | **absent** (module non inclus) |
| RTSP | **absent** (module non inclus) |

ABR : celui de Media3, actif uniquement sur les flux HLS à plusieurs variantes. Sur un flux unique (cas habituel Xtream/MPEG-TS), **aucune adaptation de résolution n'est possible ni prétendue**.

## 4. Fonctionnalités existantes

### Vérifiées sur émulateur (Android 14, téléphone 1080p — pas un H96 MAX)
- Connexion par liste M3U (URL), import et classement en catégories (3 chaînes, 1 film).
- Navigation Accueil / Live TV / Auto Pilot, liste de catégories et de chaînes.
- Lecture HLS réelle, zapping haut/bas dans la catégorie (réutilisation du lecteur).
- Flux inexistant (404) : identifié « flux introuvable », reconnexions annoncées à l'écran, pas de crash.
- Tableau Auto Pilot : compteurs d'incidents réels, valeurs « non mesuré » tant qu'il n'y a pas de mesure.
- Mémoire mesurée (`dumpsys meminfo`) : 75 Mo PSS à l'accueil, 86 Mo en lecture HLS, 101 Mo après trois lectures.

### Vérifiées par tests unitaires (JVM)
Analyse Xtream (authentification, catégories, flux, séries, EPG, réponses invalides), analyse M3U, résolution des URL de lecture, masquage des identifiants, politique de buffer, AutoTuner, classification d'erreurs, plan de récupération, reconnexion à vol unique, LoopGuard, score de stabilité, verdict réseau, Smart Doctor.

### Codées, jamais exécutées en conditions réelles
- Séries, guide EPG, favoris, lecture d'un film, reprise de position.
- Réglages, PIN parental, verrouillage de catégories, pistes audio / sous-titres.
- Diagnostic appareil (SoC, GPU, codecs), sonde réseau, banc de test de débit simulé (40/20/10/5/2 Mb/s, latence, coupure).
- Stockage chiffré des identifiants (Android Keystore AES-256-GCM).
- Build de release (R8) : jamais lancé.

### Absentes
DASH, RTSP, MediaSession, Picture-in-Picture, machine à états, score de qualité 0–100 avec explications, empreinte réseau apprise, prédiction de coupure, suivi de santé par chaîne, boîte noire exportable, import XMLTV, cache HTTP conditionnel des listes, enregistrements, profils famille, mode « économie de données ».

## 5. Bugs et défauts détectés

| # | Constat | Gravité |
|---|---|---|
| B1 | Un flux en **404 est retenté comme une panne réseau** (2 reconnexions observées, « tentative 2 » affichée). Une erreur définitive (404/403/401) devrait être plafonnée puis expliquée. | Moyenne |
| B2 | Le tableau Auto Pilot affiche « buffer relevé : +2 » juste après la séquence de test incluant le 404. À vérifier : une erreur HTTP ne doit pas faire grossir le buffer. | Moyenne |
| B3 | Écran de connexion : avec le clavier ouvert, le bouton « Se connecter » est presque entièrement masqué (23 px visibles). | Faible (télécommande) / Moyenne (tactile) |
| B4 | La touche Retour sur l'écran de connexion ferme l'application même si le clavier vient d'être fermé. | Faible |
| B5 | Base Room en `fallbackToDestructiveMigration` : une future montée de version **effacerait favoris et historique**. | Élevée dès la 1ʳᵉ évolution du schéma |
| B6 | `exportSchema = false` : aucun historique de schéma pour écrire et tester des migrations. | Moyenne |
| B7 | Premier lancement à froid mesuré à 11,2 s sur émulateur (rendu logiciel, non représentatif) : à mesurer sur l'appareil réel. | À mesurer |

## 6. Performance

- Mémoire : mesures ci-dessus compatibles avec 2 Go, mais prises sur émulateur x86 avec de très petites listes. **Non mesuré** : catalogue Xtream réel (plusieurs dizaines de milliers d'entrées), session longue, H96 MAX.
- Le tas Java monte de 15 à 33 Mo sur trois lectures : à surveiller sur session longue (fuite possible non démontrée).
- Synchronisation du catalogue en flux (pas de chargement JSON complet en mémoire), pagination des listes, cache d'images plafonné : conformes à la contrainte 2 Go.
- Zapping : temps mesuré par l'application mais **aucune valeur de référence** relevée sur matériel réel.

## 7. Dépendances à surveiller

Aucune dépendance obsolète bloquante. Avant la release : revérifier la dernière version stable de Media3 (les quatre modules à ajouter doivent être à la même version que `media3-exoplayer`).

## 8. Sécurité

Acquis :
- Trafic en clair interdit globalement, autorisé pour le seul domaine du fournisseur (qui ne propose pas HTTPS : port 443 fermé, vérifié).
- HTTPS toujours tenté en premier ; identifiants chiffrés via Android Keystore ; `allowBackup=false` ; masquage des identifiants dans les messages ; permissions limitées à Internet et état réseau/Wi-Fi.

Risques :
| # | Risque | Traitement proposé |
|---|---|---|
| S1 | **HTTP imposé par le fournisseur** : identifiant et mot de passe circulent en clair dans chaque URL de flux. Non corrigeable côté application. | Documenté ; avertissement à l'écran ; ne jamais réutiliser ce mot de passe ailleurs. |
| S2 | `setAllowCrossProtocolRedirects(true)` : une redirection HTTPS → HTTP est acceptée par le lecteur. Les hôtes hors liste restent bloqués par la politique réseau, mais la rétrogradation vers le domaine autorisé est possible. | Autoriser uniquement HTTP → HTTPS ; journaliser la cible de redirection (masquée). |
| S3 | Les serveurs Xtream redirigent souvent les flux vers d'autres hôtes : ils seront **bloqués** par la politique de trafic en clair. C'est le comportement sûr, mais il faut un diagnostic clair et une procédure d'ajout d'hôte. | Message Smart Doctor dédié + guide. |
| S4 | Si le Keystore est indisponible, repli sur un stockage moins protégé (signalé à l'utilisateur). | Conserver, documenter. |
| S5 | Aucune validation stricte des URL importées par M3U (schémas `file:`, `content:`, etc.). | Liste blanche de schémas `http`/`https` (+ `rtsp` si ajouté). |
| S6 | APK de release signé avec la clé de debug si aucun `keystore.properties` n'est fourni. | Générer une clé de release avant distribution. |

Aucun contournement de DRM, d'abonnement ou de contrôle d'accès n'existe ni ne sera développé.

## 9. Conflits entre les trois cahiers des charges

Le nouveau cahier (« lecteur de nouvelle génération ») contredit par endroits les deux précédents (H96 MAX 2 Go, Mali). Arbitrages proposés, à confirmer :

| Demande récente | Contrainte antérieure | Arbitrage proposé |
|---|---|---|
| Zero-Wait : « préparation anticipée du prochain flux » | « Ne jamais précharger plusieurs flux vidéo », un seul lecteur, ne pas charger le fournisseur (souvent 1 connexion par compte) | Précharger **métadonnées et résolution DNS/connexion uniquement**, jamais un second flux vidéo. Trois modes (économie / équilibré / rapide) ne changent que ces préparations et le débounce. |
| Picture-in-Picture | Pas de vidéo en arrière-plan sur la box | PiP activé seulement sur téléphone/tablette ; masqué sur TV/box. |
| Accent violet et cyan, effet verre | Interface légère pour 2 Go, thème actuel sombre à accent doré | Nouveau thème violet/cyan en dégradés statiques ; **pas de flou temps réel** (coûteux sur ce GPU). |
| Actualisation en arrière-plan | Pas de synchronisation en arrière-plan | Actualisation à l'ouverture de l'app si le cache a expiré, jamais pendant la lecture. |
| Enregistrements | Non proposés par le fournisseur | Non développé ; rubrique absente plutôt que factice. |
| Maquette « Aether Player Pro » | Application nommée Alpha Player | Nom conservé : Alpha Player. La maquette sert de direction visuelle ; ses données (logos de chaînes, 24,8 Mb/s, « Qualité 100 % ») ne seront jamais affichées sans mesure réelle. |

## 10. Risques techniques

1. **Aucun test sur le H96 MAX réel** : SoC, décodeurs matériels, bande Wi-Fi inconnus. L'application ne peut pas être déclarée stable.
2. Connexion Xtream jamais validée contre le fournisseur réel.
3. Extraire l'orchestration de `PlayerEngine`/`PlayerActivity` touche le cœur de la lecture : à faire par étapes, tests de caractérisation d'abord.
4. Toute évolution du schéma Room sans migrations détruit les données utilisateur (B5).
5. Prédiction de coupure : heuristique, à présenter comme telle et à évaluer sur le banc de débit simulé avant affichage.

## 11. Plan d'évolution priorisé

| Étape | Contenu | Critère de sortie |
|---|---|---|
| 1. Audit | Ce document | Fait |
| 2. Stabilisation | B1, B2, B5, B6, S2, S5 ; build release R8 ; tests de caractérisation du moteur | Tests verts, APK release installé |
| 3. Orchestrateur | Machine à états explicite (`IDLE … FAILED/OFFLINE`), extraite de `PlayerEngine` ; l'UI n'observe plus qu'un état | Transitions testées en JVM ; non-régression émulateur |
| 4. Protocoles | Ajout DASH et RTSP (modules officiels), détection du type de flux, schémas autorisés | Lecture réelle d'un flux de test par protocole |
| 5. ABR et mode IPTV classique | Démarrage prudent, plafonds par écran/décodeur, anti-oscillation ; pour flux unique : message clair « qualité fixe » | Vérifié sur HLS multi-variantes avec débit simulé |
| 6. Smart Buffer + prédiction | Risque de coupure calculé à partir du buffer et du débit de remplissage | Taux de bonnes/fausses alertes mesuré sur le banc |
| 7. Alpha Network Intelligence | Score 0–100 expliqué, empreinte réseau locale, perte de paquets « non disponible » si non mesurée | Tests unitaires + lecture réelle |
| 8. Self-Healing | Séquence bornée de réparation, pilotée par l'orchestrateur | Aucun cycle infini sur flux 404 / coupure simulée |
| 9. Zapping | Trois modes, préparation sans second flux | Temps de zap mesuré avant/après |
| 10. Stream Health / Passport, Boîte noire | Table Room par chaîne (avec migration), export anonymisé | Export relu : aucun identifiant |
| 11. Interface premium | Thème violet/cyan, HUD de connexion, mini-guide, MediaSession, PiP mobile | Parcours télécommande complet |
| 12. Listes et EPG | XMLTV, cache conditionnel (ETag), validation des imports | Import d'un XMLTV de test |
| 13. Tests, compilation, validation | Plan de tests, rapport, APK | Rapport de validation honnête |

Smart Family (profils, PIN étendu) et Connection Simulator grand public (le banc existe déjà côté diagnostic) viennent après l'étape 10.

Les quatre autres documents demandés (`ARCHITECTURE`, `NETWORK_ENGINE`, `TEST_PLAN`, `CHANGELOG`) seront créés au fil des étapes qu'ils décrivent, pour ne pas documenter du code qui n'existe pas encore.

---

## 12. Essai réel contre le fournisseur (4 décembre 2026, émulateur)

Identifiants saisis dans l'application par l'écran de connexion ; ils ne figurent dans aucun fichier du projet.

### Vérifié
| Point | Résultat |
|---|---|
| Authentification Xtream | Réussie. Compte valable jusqu'au 30 novembre 2027, **1 connexion simultanée**. |
| Catalogue direct | 32 792 chaînes importées à la connexion. |
| Catalogue films | 153 238 films, synchronisés à l'ouverture de l'onglet (environ une minute) ; catégories et affiches affichées. |
| Mémoire avec ce catalogue | 62 à 94 Mo PSS selon l'écran ; 81 Mo pendant la lecture en direct. |
| Lecture d'une chaîne en direct | **Image réellement décodée** (une chaîne, 41 s) — tant que le relais vidéo figurait dans la liste autorisée. |
| Reprise de la dernière chaîne | Fonctionne depuis l'accueil. |

Non vérifié sur ce compte : séries, EPG, lecture d'un film, zapping entre chaînes du fournisseur (volontairement, pour ne pas multiplier les connexions).

### Ce que l'essai a révélé

**F1 — Les relais vidéo changent de domaine en permanence (bloquant).**
Le flux n'est pas servi par `serveur-principal.example` : il est redirigé deux fois, vers des hôtes à sous-domaines aléatoires. En vingt minutes, trois domaines différents ont été observés : `1120261.click`, `near579.space`, puis `unni11.space`. Le premier relais accepte HTTPS, le dernier (celui qui sert la vidéo) non.
Conséquence : la règle « HTTP en clair autorisé uniquement pour une liste fixe de domaines » **ne peut pas fonctionner avec ce fournisseur**. La lecture a marché une fois (domaine ajouté à la liste), puis a été bloquée quelques minutes plus tard par un nouveau domaine.
Point rassurant : l'identifiant et le mot de passe ne sont envoyés qu'à `serveur-principal.example` ; les relais reçoivent un jeton temporaire, pas les identifiants.
→ Décision à prendre par le propriétaire du projet (voir §13).

**F2 — Le fournisseur renvoie HTTP 458 après des connexions rapprochées.**
Observé après plusieurs ouvertures de flux en moins d'une minute ; levé après environ trois minutes d'attente. L'application traitait ce code comme une panne serveur et **réessayait sans fin**, ce qui prolonge le refus.
→ Corrigé : les codes 429 et 458 arrêtent la lecture avec une explication, sans nouvelle tentative. Couvert par test unitaire.

**F3 — Le fournisseur refuse certains User-Agent.**
Une requête sans User-Agent d'application reçoit 458 ; celui d'Alpha Player est accepté. À ne pas modifier sans nouvel essai.

**F4 — Blocages de décodage comptés comme coupures réseau.**
90 interruptions en 41 s sur la chaîne testée, tampon plein : le décodeur logiciel de l'émulateur ne suivait pas. L'Auto Pilot en déduisait à tort un problème réseau et relevait le tampon jusqu'au maximum.
→ Corrigé : une interruption survenant avec au moins 3 s déjà téléchargées est comptée à part (« blocage de décodage »), ne relève plus le tampon et alimente le diagnostic « décodage surchargé ». Couvert par tests unitaires. **Non revérifié en lecture réelle** (le second essai a été bloqué par F1). Sur le H96 MAX, le décodage matériel devrait éviter ces blocages : à mesurer.

**F5 — Message d'erreur désignant le mauvais hôte.**
Le message « HTTP en clair bloqué » nommait `serveur-principal.example` au lieu du relais réellement refusé.
→ Corrigé et vérifié à l'écran (le message nomme maintenant le relais exact).

État après ces corrections : 106 tests unitaires, 0 échec ; APK debug recompilé.

## 13. Décision ouverte : trafic HTTP en clair

| Option | Effet | Risque |
|---|---|---|
| A. Conserver la liste fixe | Conforme à la consigne initiale. La lecture échoue dès que le fournisseur utilise un domaine relais absent de la liste, c'est-à-dire presque toujours. | Application inutilisable avec ce fournisseur. |
| B. Autoriser HTTP pour la vidéo, avec garde-fous dans l'application | La lecture fonctionne quel que soit le relais. Garde-fous : identifiants envoyés uniquement à l'hôte du fournisseur saisi par l'utilisateur ; HTTPS toujours essayé d'abord ; un relais en clair n'est accepté que s'il est atteint par redirection depuis cet hôte ; les liens M3U sont limités à http/https. | La protection Android globale est levée ; la restriction repose sur le code de l'application. Le flux vidéo reste lisible sur le réseau local et par l'opérateur, ce qui est déjà le cas aujourd'hui. |

Recommandation : option B. C'est la seule qui rende l'application utilisable avec ce fournisseur, et elle n'expose pas davantage les identifiants que l'option A.

### Décision prise (4 décembre 2026)

Le propriétaire du projet a retenu l'**option B** : l'application est à usage personnel et passe par HTTP en clair. Mise en œuvre :
- `network_security_config.xml` autorise le trafic en clair ; la validation des certificats reste celle du système, jamais désactivée.
- Nouveau garde-fou `core/RedirectGuard` sur tous les appels qui portent les identifiants : redirection suivie uniquement vers le même hôte, jamais de HTTPS vers HTTP. Couvert par tests unitaires.
- La copie « debug » de la politique réseau a été supprimée : debug et release appliquent la même règle.

Limite connue : pour la vidéo, le lecteur accepte encore une redirection HTTPS → HTTP (réglage Media3 global, nécessaire aux relais du fournisseur). Les identifiants ne sont pas concernés.

## 14. Second fournisseur et corrections associées (4 décembre 2026, émulateur)

Lien testé : une liste M3U de type `…/get.php?username=…&password=…&type=m3u_plus&output=ts` sur un second serveur (HTTP seul, port 443 fermé).

| Constat | Mesure | Traitement |
|---|---|---|
| La liste complète est énorme | 261 Mo, 895 917 entrées (32 791 chaînes, le reste en films et séries) | Inadaptée à un import en un bloc sur 2 Go de RAM. |
| Le serveur met longtemps à répondre | 31 à 34 s avant le premier octet | L'application abandonnait à 30 s. **Corrigé** : délai de lecture porté à 120 s pour les listes et catalogues complets. |
| Ce lien est un accès Xtream | L'API `player_api.php` du même serveur répond | **Ajouté** : un lien `get.php` avec identifiants est reconnu et la connexion passe par l'API Xtream ; repli sur la liste M3U si l'API échoue. Couvert par tests unitaires. |
| Touche Entrée sans effet en mode M3U | Constaté pendant l'essai | **Corrigé** : Entrée / « Terminé » sur le dernier champ lance la connexion. Vérifié à l'écran. |

Résultat après corrections, vérifié sur l'émulateur :
- Connexion en moins de 30 s ; compte valable jusqu'au 8 mai 2027, 1 connexion simultanée ; 32 791 chaînes ; 70 Mo de RAM.
- Lecture d'une chaîne 4K pendant 52 s : image décodée, **0 coupure réseau, 0 reconnexion, 0 erreur**, démarrage en 7,0 s, 111 Mo de RAM.
- 61 blocages de décodage comptés à part (décodeur logiciel de l'émulateur sur un flux 4K) et **tampon non relevé** : la correction F4 est donc vérifiée en lecture réelle.

Premier fournisseur, après passage à l'option B : un essai, refusé en 458 ; l'application s'est arrêtée après une seule tentative (correction F2 vérifiée). **La lecture en direct sur ce premier compte reste à revérifier** après un temps de repos ; elle n'a fonctionné qu'une fois, avant le changement de relais.

État du code : 112 tests unitaires, 0 échec ; APK debug recompilé (`app/build/outputs/apk/debug/app-debug.apk`).

Toujours non vérifié : H96 MAX réel, APK de release, séries, EPG, lecture d'un film, zapping entre chaînes d'un fournisseur.

## 15. Version bêta 1.0.0-beta1 (4 décembre 2026)

- Logo fourni par le propriétaire intégré : bannière Android TV (`drawable-xhdpi/banner.png`) et icône adaptative (`mipmap-xxxhdpi/ic_launcher_foreground.png`) ; original conservé dans `docs/assets/logo_source.png`.
- Première compilation **release** (R8, réduction des ressources) : APK de 2,3 Mo contre 8,5 Mo en debug, livré dans `dist/AlphaPlayer-1.0.0-beta1.apk`, signé avec la clé de test.
- Vérifié sur émulateur avec cet APK : lancement (10,6 s à froid, rendu logiciel), compte conservé après mise à jour, lecture en direct 47 s sans erreur (démarrage 6,6 s, 60 Mo), synchronisation de 153 347 films et 27 586 séries sans crash (101 Mo).
- 112 tests unitaires, 0 échec.
- Guide d'installation : `docs/GUIDE_INSTALLATION.md`.

## 16. Version 1.0.0 (5 décembre 2026)

- Depuis la bêta 1 : décodeur audio logiciel FFmpeg (AC-3, E-AC-3, DTS, MP2), avance et reprise dans les films, nouvelle interface, limite fournisseur 458/429 reconnue. Détail : `docs/ALPHA_PLAYER_CHANGELOG.md`.
- APK release (R8) signée avec une clé de publication conservée hors dépôt ; ABI ARM 32 et 64 bits ; 5,1 Mo.
- 114 tests unitaires, 0 échec.
- Vérifié sur émulateur Android 14 avec l'APK finale : installation propre, lancement, connexion à une liste locale, lecture d'un flux AC-3 avec piste PCM 48 kHz active (décodeur FFmpeg chargé sous R8). Le son n'a pas été écouté (émulateur muet).
- Non vérifié : tout essai sur la H96 MAX réelle (Android 11, 2 Go). La version ne peut pas être déclarée stable sur la box avant cet essai.
- Risques connus inchangés : migration Room destructive, erreur 404 retentée deux fois, redirection HTTPS vers HTTP encore suivie pour la vidéo.

## 17. Version 1.1.0 (5 décembre 2026) — essais sur émulateur uniquement

Construction : `:app:testDebugUnitTest :app:assembleRelease`, 122 tests unitaires, 0 échec. APK signé avec la clé de publication.

Essais réellement effectués (émulateur Android 14, écran 1920×1080, télécommande simulée par touches directionnelles, faux serveur Xtream local `testdata/fake_xtream.py`) :

| Essai | Résultat |
| --- | --- |
| Mise à jour 1.0.0 → 1.1.0 par-dessus | compte, catalogue, favori et position de reprise conservés |
| Vitrine Films : rangées, titre mis en avant, retour depuis une fiche | correct après correction (voir défauts) |
| Fiche film : métadonnées, Ma liste | correct |
| Fiche série : saisons, épisodes, lecture, compte à rebours, épisode suivant | correct |
| Recherche globale, bouton vocal | résultats corrects ; le bouton ouvre la reconnaissance vocale du système |
| Direct : numéros, zapping au chiffre, barre de programme, chaîne 404 | correct ; message « introuvable » sans boucle |
| Lecteur : format d'image, vitesse 1,5×, minuterie de veille (réglage) | correct ; l'arrêt à l'échéance de la minuterie n'a pas été attendu |
| Masquer une catégorie, la réafficher depuis Réglages | correct après correction |
| Comptes : ajout (liste M3U), changement, déconnexion | correct après correction |
| Vérification de mise à jour | « à jour » (la dernière version publiée est la 1.0.0) |

Défauts trouvés pendant ces essais et corrigés :

- Vitrine : les affiches recyclées entre rangées gardaient les écouteurs d'une autre rangée (mauvais titre mis en avant) ; la réserve de vues partagée a été retirée.
- Comptes : le nouveau compte était écrit en différé et perdu au redémarrage de l'application ; l'écriture est maintenant immédiate.
- Menu latéral : après le rechargement d'une liste ou la fermeture d'une boîte de dialogue, le focus retombait sur « Accueil » et changeait d'onglet ; un onglet ne change plus que sur une touche de la télécommande.
- Recherche et connexion : le focus s'arrêtait sur la zone défilante vide.
- Fiche série : le focus initial allait sur « Ma liste » au lieu de « Lecture ».
- Direct : le marqueur d'échec n'apparaissait qu'au redémarrage ; il est relu au retour du lecteur (cette relecture immédiate n'a pas été observée en essai).

Non vérifié : tout essai sur la box H96 MAX (performances, mémoire, fluidité de la vitrine avec un vrai catalogue de plusieurs dizaines de milliers de titres, recherche vocale) ; téléchargement et installation d'une mise à jour réelle (aucune version plus récente n'est publiée) ; arrêt effectif par la minuterie de veille. La version 1.1.0 ne peut pas être déclarée stable avant ces essais.

## 18. Version 1.2.0 (10 décembre 2026) — stabilité et test de débit

Retour de l'utilisateur après essai de la 1.1.0 sur la box : tests Auto Pilot peu concluants, impossible de mesurer le débit, message « Flux figé depuis 20 s : relance » incompréhensible.

Cause trouvée dans le code : la surveillance des blocages relançait le flux après 15 à 20 s d'attente sans regarder si des données arrivaient encore. Sur une connexion lente (ou un serveur qui débite peu), chaque relance jetait ce qui était déjà reçu ; la lecture ne pouvait pas repartir, et chez un fournisseur limité à une connexion les relances répétées risquent un refus (HTTP 458). Ce lien avec le problème vu sur la box est une déduction : il n'a pas été observé sur la box.

Corrections : voir `docs/ALPHA_PLAYER_CHANGELOG.md`, version 1.2.0 (règle `StallPolicy`, compteur d'octets reçus, mode AUTO orienté stabilité, test de débit `SpeedTest`, messages réécrits).

Construction : 132 tests unitaires, 0 échec ; APK signé avec la clé de publication.

Essais réellement effectués (émulateur Android 14, 1920×1080, touches directionnelles, faux serveur local) :

| Essai | Résultat |
| --- | --- |
| Test de connexion (bouton unique) | 17,5 Mb/s en réception, 5,5 en envoi, 43 ms ; conclusion « suffisant pour la Full HD » ; résultat conservé après redémarrage |
| Film servi à 8 ko/s après 3 Mo (flux lent) | aucune relance ; message « Connexion trop lente pour cette chaîne : 0,1 Mb/s reçus, il en faut environ 0,3 » ; la lecture reprend par à-coups dès qu'elle a de l'avance |
| Film figé après 3 Mo (serveur muet) | « Le serveur n'envoie rien pour l'instant… », puis nouvelle connexion annoncée avec délais croissants (4, 8, 16, 30 s) |
| Chaîne en direct normale, film normal | lecture sans message |
| Mise à jour 1.1.0 → 1.2.0 par-dessus | installation acceptée, compte et catalogue conservés |

Non vérifié : tout essai sur la box H96 MAX et sur le vrai fournisseur (c'est là que se jugera la stabilité) ; flux en direct lent ou figé (les essais lent/figé ont été faits sur des films) ; test de débit sur la connexion de l'utilisateur ; effet réel du mode AUTO « stabilité d'abord » sur le temps de changement de chaîne. La 1.2.0 ne peut pas être déclarée stable avant ces essais.

## 19. Versions 1.2.1 et 1.3.0 (11 décembre 2026)

Retour de la box (photos de l'utilisateur, 1.2.0) : connexion filaire, test de débit 89,9 Mb/s en réception, 15,4 en envoi, 113 ms ; chaîne SD 720×576 lue à 5,4 Mb/s, 0 coupure, 0 reconnexion, décodeur matériel `OMX.allwinner.video.decoder.avc`, 70 Mo de mémoire pour l'application. Le compteur « images perdues » affichait 3285 sur une durée inconnue : à surveiller, non expliqué.

1.2.1 : le cadre de statistiques ne réapparaît plus à chaque lecture (vérifié sur émulateur).

1.3.0 : accueil en tuiles sans menu latéral, Films et Séries en catégories + grille. Essais sur émulateur (1920×1080, touches directionnelles) : focus initial sur TV EN DIRECT ; chaque tuile ouvre sa rubrique avec le focus dans l'écran ; Retour ramène à l'accueil sur la tuile d'origine ; grille Films → fiche film → retour ; lecture d'une chaîne depuis TV en direct ; 132 tests unitaires, 0 échec.

Non vérifié : la 1.3.0 sur la box (lisibilité des tuiles à distance, fluidité de la grille avec le vrai catalogue).

## 20. Version 1.4.0 (11 décembre 2026) — filtres Films et Séries

Essais sur émulateur (faux serveur : 72 films, catégories « FR | … » et « EN | … », année dans le titre ou dans un champ, genres et acteurs fournis) : mise à jour 1.3.0 → 1.4.0 sans perte, catalogue rechargé une fois automatiquement ; « français uniquement » : 40 titres (36 des catégories FR + 4 marqués VF) ; + année 2023 : 1 titre, le bon ; genre Action + acteur « Omar » : résultats conformes ; effacement des filtres. Tests unitaires : voir le total de la construction.

Non vérifié : sur le vrai fournisseur, la façon dont il nomme ses catégories et ses titres (dont dépend le filtre langue), et s'il envoie genre et acteurs dans son catalogue ; durée du rechargement du catalogue complet sur la box.

## 21. Version 1.5.0 (11 décembre 2026)

Demande de l'utilisateur : guide TV, multi-écrans, VOD avec bandes-annonces, replay, mode sport, recherche vocale, profils, anti-freeze, lecteur auto-réparateur. Réalisé dans cette version : tuile Sport, bandes-annonces, bascule automatique du décodeur audio, détection des archives. Non réalisé : multi-écrans (une seule connexion autorisée par l'abonnement), scores et calendrier sportifs (aucune source de données), lecture en rattrapage, profils.

Essais sur émulateur : mise à jour 1.4.0 → 1.5.0 (base de données version 4) sans perte ; rechargement automatique du catalogue des chaînes ; tuile Sport → seules les deux chaînes de la catégorie « FR | SPORTS » ; retour sur la tuile Sport ; Paramètres → « Rattrapage : annoncé sur 1 chaîne » ; fiche d'un film avec bande-annonce → ouverture de l'application YouTube. Tests unitaires : 143, 0 échec.

Non vérifié : la bascule du décodeur audio (aucun flux d'essai ne fait échouer le décodeur du boîtier ; seule la logique a été relue) ; la reconnaissance des chaînes de sport et la présence de bandes-annonces chez le vrai fournisseur ; la présence de YouTube sur la box ; fiche d'un film sans bande-annonce (bouton masqué, vérifié par la logique et non à l'écran).
