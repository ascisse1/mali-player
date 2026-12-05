# Graph Report - alpha player  (2026-12-04)

## Corpus Check
- 39 files · ~110,283 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 44 file(s) not represented in the graph (top: .xml 37, .properties 2, (none) 1)

## Summary
- 984 nodes · 2289 edges · 49 communities (30 shown, 19 thin omitted)
- Extraction: 98% EXTRACTED · 2% INFERRED · 0% AMBIGUOUS · INFERRED: 47 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Community Hubs (Navigation)
- CatalogDao
- CredentialStore.kt
- PlayerActivity
- PlayerEngine.kt
- Test
- PlayerEngine
- BrowseViewModel
- XtreamAccount
- LoginActivity
- InterventionType
- HomeAndLists.kt
- TileAdapter
- DataLayerTest.kt
- NetworkSimulation
- EpgViewModel
- Test
- XtreamParser
- DiagCode
- DiagnosticsFragment.kt
- Test
- MainActivity
- ReconnectController
- SettingsFragment
- DeviceDiagnostics
- EngineLogicTest.kt
- Alpha Player — Audit du projet existant
- ErrorKind
- .onViewCreated
- Redact
- Finding
- MetricsSnapshot
- XtreamParserTest
- BrowseFragment.kt
- AutoTuner
- AlphaApp.kt
- Severity
- TextRowAdapter
- Alpha Player — installer la version bêta 1.0.0-beta1
- .intervention
- State
- ReconnectControllerTest
- XtreamApiTest
- Reason
- Common.kt
- .intent

## God Nodes (most connected - your core abstractions)
1. `PlayerEngine` - 53 edges
2. `PlayerActivity` - 39 edges
3. `CatalogDao` - 32 edges
4. `Repository` - 30 edges
5. `StreamEntity` - 26 edges
6. `XtreamAccount` - 25 edges
7. `DiagCode` - 24 edges
8. `ApiException` - 22 edges
9. `MetricsSnapshot` - 22 edges
10. `ErrorKind` - 22 edges

## Surprising Connections (you probably didn't know these)
- `11. Plan d'évolution priorisé` --references--> `PlayerEngine`  [INFERRED]
  docs/ALPHA_PLAYER_AUDIT.md → app/src/main/java/com/alpha/player/player/PlayerEngine.kt
- `10. Risques techniques` --references--> `PlayerEngine`  [INFERRED]
  docs/ALPHA_PLAYER_AUDIT.md → app/src/main/java/com/alpha/player/player/PlayerEngine.kt
- `10. Risques techniques` --references--> `PlayerActivity`  [INFERRED]
  docs/ALPHA_PLAYER_AUDIT.md → app/src/main/java/com/alpha/player/ui/PlayerActivity.kt
- `PlayerEngine` --calls--> `LoopGuard`  [INFERRED]
  app/src/main/java/com/alpha/player/player/PlayerEngine.kt → app/src/main/java/com/alpha/player/player/AutoPilot.kt
- `PlaybackStatsHub` --calls--> `AutoTuner`  [INFERRED]
  app/src/main/java/com/alpha/player/player/Metrics.kt → app/src/main/java/com/alpha/player/player/Profiles.kt

## Import Cycles
- None detected.

## Communities (49 total, 19 thin omitted)

### Community 0 - "CatalogDao"
Cohesion: 0.05
Nodes (16): AlphaDb, CatalogDao, CategoryEntity, EpgEntity, FavoriteEntity, HistoryEntity, LockedCategoryEntity, StreamEntity (+8 more)

### Community 1 - "CredentialStore.kt"
Cohesion: 0.10
Nodes (8): Account, CredentialStore, Encryption, KEYSTORE, NONE_STORED, PRIVATE_STORAGE_ONLY, M3u, Xtream

### Community 2 - "PlayerActivity"
Cohesion: 0.09
Nodes (7): formatDuration(), toast(), PanelMode, CATEGORY, FAVORITES, RECENT, PlayerActivity

### Community 3 - "PlayerEngine.kt"
Cohesion: 0.05
Nodes (3): RedirectGuard, RedirectGuardInterceptor, ThrottlingDataSource

### Community 4 - "Test"
Cohesion: 0.11
Nodes (8): NetInputs, SmartDoctor, LoopGuard, DecoderStallTest, LoopGuardTest, PlaylistUrlTest, RedirectGuardTest, SmartDoctorTest

### Community 5 - "PlayerEngine"
Cohesion: 0.06
Nodes (24): Buffering, Ended, EngineState, Failed, Idle, Loading, Paused, PlayerEngine (+16 more)

### Community 7 - "XtreamAccount"
Cohesion: 0.14
Nodes (4): XtreamAccount, XtreamApi, XtreamUrls, XtreamUrlsTest

### Community 8 - "LoginActivity"
Cohesion: 0.15
Nodes (8): apiMessage(), Done, Failed, Idle, LoginActivity, LoginState, LoginViewModel, Working

### Community 9 - "InterventionType"
Cohesion: 0.13
Nodes (14): Intervention, InterventionType, BUFFER_LOWERED, BUFFER_RAISED, LIVE_RESYNC, MEMORY_PRESSURE, NETWORK_BACK, QUALITY_CHANGED (+6 more)

### Community 10 - "HomeAndLists.kt"
Cohesion: 0.14
Nodes (5): HomeFragment, HomeViewModel, ListFragment, ListViewModel, openTile()

### Community 11 - "TileAdapter"
Cohesion: 0.20
Nodes (3): Holder, Tile, TileAdapter

### Community 12 - "DataLayerTest.kt"
Cohesion: 0.14
Nodes (4): M3uEntry, M3uParser, b64(), M3uParserTest

### Community 16 - "XtreamParser"
Cohesion: 0.23
Nodes (7): EpgListing, Episode, RawCategory, RawStream, SeriesInfo, XtreamAuth, XtreamParser

### Community 17 - "DiagCode"
Cohesion: 0.10
Nodes (20): DiagCode, ACCESS_DENIED, CLEARTEXT_BLOCKED, CODEC_INCOMPATIBLE, CONNECTION_INTERRUPTED, CONNECTION_UNSTABLE, DECODING_OVERLOAD, FREQUENT_BUFFERING (+12 more)

### Community 21 - "ReconnectController"
Cohesion: 0.19
Nodes (5): Cancellable, ReconnectController, ReconnectPolicy, OneShot, ReconnectFloorTest

### Community 23 - "DeviceDiagnostics"
Cohesion: 0.08
Nodes (4): DeviceDiagnostics, ReportSection, DiagnosticsFragment, DiagViewModel

### Community 24 - "EngineLogicTest.kt"
Cohesion: 0.16
Nodes (9): ErrorClassifier, RecoveryAction, FAIL, RESUME_LIVE, RETRY, SWITCH_SOURCE, RecoveryPlanner, Scheduler (+1 more)

### Community 25 - "Alpha Player — Audit du projet existant"
Cohesion: 0.08
Nodes (23): 10. Risques techniques, 11. Plan d'évolution priorisé, 12. Essai réel contre le fournisseur (4 décembre 2026, émulateur), 13. Décision ouverte : trafic HTTP en clair, 14. Second fournisseur et corrections associées (4 décembre 2026, émulateur), 15. Version bêta 1.0.0-beta1 (4 décembre 2026), 1. Langage, frameworks, dépendances, 2. Architecture actuelle (+15 more)

### Community 26 - "ErrorKind"
Cohesion: 0.18
Nodes (11): ErrorKind, AUTH, BEHIND_LIVE, CLEARTEXT, DECODER, NETWORK, NOT_FOUND, OTHER (+3 more)

### Community 27 - ".onViewCreated"
Cohesion: 0.29
Nodes (3): AutoPilotFragment, AutoPilotViewModel, PilotUi

### Community 29 - "Finding"
Cohesion: 0.15
Nodes (12): Finding, ALL_GOOD, DECODING_PROBLEM, HIGH_LATENCY, INSUFFICIENT_DATA, LOW_INTERNET_RATE, NO_CONNECTIVITY, PACKET_LOSS (+4 more)

### Community 30 - "MetricsSnapshot"
Cohesion: 0.12
Nodes (6): ErrorRecord, MetricsSnapshot, PlaybackStatsHub, SessionMetrics, StabilityScore, MetricsTest

### Community 32 - "BrowseFragment.kt"
Cohesion: 0.20
Nodes (3): ApiException, BrowseFragment, BrowseUi

### Community 34 - "AlphaApp.kt"
Cohesion: 0.06
Nodes (6): AlphaApp, AppGraph, Settings, NetworkProbe, PingResult, ProbeResult

### Community 35 - "Severity"
Cohesion: 0.33
Nodes (6): Diagnosis, Severity, CRITICAL, INFO, OK, WARNING

### Community 37 - "Alpha Player — installer la version bêta 1.0.0-beta1"
Cohesion: 0.29
Nodes (6): Alpha Player — installer la version bêta 1.0.0-beta1, Ce qu'il serait utile de me rapporter, Installation sur la box H96 MAX, Limites de cette bêta, Première connexion, À savoir pendant le test

### Community 39 - "State"
Cohesion: 0.50
Nodes (4): State, IDLE, SCHEDULED, WAITING_NETWORK

### Community 40 - "ReconnectControllerTest"
Cohesion: 0.27
Nodes (3): FakeScheduler, ReconnectControllerTest, Task

### Community 43 - "Reason"
Cohesion: 0.33
Nodes (6): Reason, AUTH, CLEARTEXT, FORMAT, HTTP, NETWORK

### Community 53 - ".intent"
Cohesion: 0.17
Nodes (6): Failed, Loading, Ready, SeriesActivity, SeriesUi, SeriesViewModel

## Knowledge Gaps
- **86 isolated node(s):** `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED`, `NETWORK`, `HTTP` (+81 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 249 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **19 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `PlayerEngine` connect `PlayerEngine` to `CatalogDao`, `AlphaApp.kt`, `PlayerEngine.kt`, `Test`, `PlayerActivity`, `NetworkSimulation`, `DiagnosticsFragment.kt`, `ReconnectController`, `Alpha Player — Audit du projet existant`, `ErrorKind`, `MetricsSnapshot`?**
  _High betweenness centrality (0.166) - this node is a cross-community bridge._
- **Are the 5 inferred relationships involving `PlayerEngine` (e.g. with `LoopGuard` and `ReconnectController`) actually correct?**
  _`PlayerEngine` has 5 INFERRED edges - model-reasoned connections that need verification._
- **What connects `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED` to the rest of the system?**
  _86 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `CatalogDao` be split into smaller, more focused modules?**
  _Cohesion score 0.05143570536828964 - nodes in this community are weakly interconnected._
- **Why does `PlayerActivity` connect `PlayerActivity` to `CatalogDao`, `PlayerEngine`, `HomeAndLists.kt`, `TileAdapter`, `Common.kt`, `DiagnosticsFragment.kt`, `DeviceDiagnostics`, `Alpha Player — Audit du projet existant`?**
  _High betweenness centrality (0.085) - this node is a cross-community bridge._
- **Are the 2 inferred relationships involving `PlayerActivity` (e.g. with `TileAdapter` and `10. Risques techniques`) actually correct?**
  _`PlayerActivity` has 2 INFERRED edges - model-reasoned connections that need verification._
- **Should `CredentialStore.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.10461538461538461 - nodes in this community are weakly interconnected._