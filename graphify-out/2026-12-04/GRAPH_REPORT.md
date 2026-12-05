# Graph Report - alpha player  (2026-12-04)

## Corpus Check
- 38 files · ~33,207 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 45 file(s) not represented in the graph (top: .xml 38, .properties 2, (none) 1)

## Summary
- 976 nodes · 2282 edges · 53 communities (31 shown, 22 thin omitted)
- Extraction: 98% EXTRACTED · 2% INFERRED · 0% AMBIGUOUS · INFERRED: 47 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Community Hubs (Navigation)
- CatalogDao
- CredentialStore.kt
- PlayerActivity
- PlayerEngine.kt
- Test
- BufferLevel
- BrowseViewModel
- XtreamAccount
- LoginActivity.kt
- PlayerEngine
- HomeFragment
- TileAdapter
- DataLayerTest.kt
- DiagnosticsFragment.kt
- EpgAndSeries.kt
- Test
- XtreamParser
- DiagCode
- PlayerActivity.kt
- Test
- MainActivity
- ReconnectController
- SettingsFragment
- DeviceDiagnostics
- EngineLogicTest.kt
- Alpha Player — Audit du projet existant
- ErrorKind
- AutoPilotFragment.kt
- Redact
- Finding
- MetricsSnapshot
- .onViewCreated
- PlaybackProfile
- AlphaApp.kt
- Repository.kt
- TextRowAdapter
- PlayRequest
- EngineState
- XtreamUrls
- ReconnectControllerTest
- Settings
- XtreamApiTest
- Reason
- Common.kt
- .handleError
- .classify
- RecoveryAction
- ApiException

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

## Communities (53 total, 22 thin omitted)

### Community 0 - "CatalogDao"
Cohesion: 0.08
Nodes (11): AlphaDb, CatalogDao, CategoryEntity, EpgEntity, FavoriteEntity, HistoryEntity, LockedCategoryEntity, StreamEntity (+3 more)

### Community 1 - "CredentialStore.kt"
Cohesion: 0.12
Nodes (8): Account, CredentialStore, Encryption, KEYSTORE, NONE_STORED, PRIVATE_STORAGE_ONLY, M3u, Xtream

### Community 2 - "PlayerActivity"
Cohesion: 0.12
Nodes (7): formatDuration(), toast(), PanelMode, CATEGORY, FAVORITES, RECENT, PlayerActivity

### Community 3 - "PlayerEngine.kt"
Cohesion: 0.05
Nodes (3): RedirectGuard, RedirectGuardInterceptor, ThrottlingDataSource

### Community 4 - "Test"
Cohesion: 0.11
Nodes (8): NetInputs, SmartDoctor, LoopGuard, DecoderStallTest, LoopGuardTest, PlaylistUrlTest, RedirectGuardTest, SmartDoctorTest

### Community 5 - "BufferLevel"
Cohesion: 0.15
Nodes (8): BufferLevel, LARGE, NORMAL, SMALL, XLARGE, BufferParams, BufferPolicy, BufferPolicyTest

### Community 8 - "LoginActivity.kt"
Cohesion: 0.21
Nodes (3): apiMessage(), LoginActivity, LoginViewModel

### Community 10 - "HomeFragment"
Cohesion: 0.24
Nodes (4): HomeFragment, HomeViewModel, ListFragment, ListViewModel

### Community 11 - "TileAdapter"
Cohesion: 0.17
Nodes (3): Holder, Tile, TileAdapter

### Community 12 - "DataLayerTest.kt"
Cohesion: 0.14
Nodes (4): M3uEntry, M3uParser, b64(), M3uParserTest

### Community 14 - "EpgAndSeries.kt"
Cohesion: 0.20
Nodes (4): EpgFragment, EpgViewModel, SeriesActivity, SeriesViewModel

### Community 16 - "XtreamParser"
Cohesion: 0.14
Nodes (9): EpgListing, Episode, RawCategory, RawStream, SeriesInfo, XtreamAuth, XtreamParser, reader() (+1 more)

### Community 17 - "DiagCode"
Cohesion: 0.05
Nodes (41): DiagCode, ACCESS_DENIED, CLEARTEXT_BLOCKED, CODEC_INCOMPATIBLE, CONNECTION_INTERRUPTED, CONNECTION_UNSTABLE, DECODING_OVERLOAD, FREQUENT_BUFFERING (+33 more)

### Community 19 - "Test"
Cohesion: 0.21
Nodes (3): AutoTuner, AutoTunerTest, RecoveryTest

### Community 21 - "ReconnectController"
Cohesion: 0.21
Nodes (5): ReconnectController, State, IDLE, SCHEDULED, WAITING_NETWORK

### Community 23 - "DeviceDiagnostics"
Cohesion: 0.08
Nodes (4): DeviceDiagnostics, ReportSection, DiagnosticsFragment, DiagViewModel

### Community 24 - "EngineLogicTest.kt"
Cohesion: 0.20
Nodes (6): Cancellable, ReconnectPolicy, RecoveryPlanner, Scheduler, OneShot, ReconnectFloorTest

### Community 25 - "Alpha Player — Audit du projet existant"
Cohesion: 0.09
Nodes (22): 10. Risques techniques, 11. Plan d'évolution priorisé, 12. Essai réel contre le fournisseur (4 décembre 2026, émulateur), 13. Décision ouverte : trafic HTTP en clair, 14. Second fournisseur et corrections associées (4 décembre 2026, émulateur), 1. Langage, frameworks, dépendances, 2. Architecture actuelle, 3. Moteur vidéo (+14 more)

### Community 26 - "ErrorKind"
Cohesion: 0.18
Nodes (11): ErrorKind, AUTH, BEHIND_LIVE, CLEARTEXT, DECODER, NETWORK, NOT_FOUND, OTHER (+3 more)

### Community 27 - "AutoPilotFragment.kt"
Cohesion: 0.25
Nodes (3): AutoPilotFragment, AutoPilotViewModel, PilotUi

### Community 29 - "Finding"
Cohesion: 0.15
Nodes (12): Finding, ALL_GOOD, DECODING_PROBLEM, HIGH_LATENCY, INSUFFICIENT_DATA, LOW_INTERNET_RATE, NO_CONNECTIVITY, PACKET_LOSS (+4 more)

### Community 30 - "MetricsSnapshot"
Cohesion: 0.12
Nodes (6): ErrorRecord, MetricsSnapshot, PlaybackStatsHub, SessionMetrics, StabilityScore, MetricsTest

### Community 33 - "PlaybackProfile"
Cohesion: 0.24
Nodes (5): NetTimeouts, PlaybackProfile, AUTO, QUALITY, STABILITY

### Community 34 - "AlphaApp.kt"
Cohesion: 0.06
Nodes (7): AlphaApp, AppGraph, NetworkProbe, PingResult, ProbeResult, NetworkSimulation, NetworkSimulationTest

### Community 37 - "PlayRequest"
Cohesion: 0.22
Nodes (4): SourceResolver, PlayRequest, SourceCandidate, SourceResolverTest

### Community 38 - "EngineState"
Cohesion: 0.22
Nodes (9): Buffering, Ended, EngineState, Failed, Idle, Loading, Paused, Playing (+1 more)

### Community 40 - "ReconnectControllerTest"
Cohesion: 0.27
Nodes (3): FakeScheduler, ReconnectControllerTest, Task

### Community 43 - "Reason"
Cohesion: 0.33
Nodes (6): Reason, AUTH, CLEARTEXT, FORMAT, HTTP, NETWORK

### Community 46 - ".classify"
Cohesion: 0.29
Nodes (3): ErrorClassifier, CleartextHostTest, ProviderLimitTest

### Community 47 - "RecoveryAction"
Cohesion: 0.40
Nodes (5): RecoveryAction, FAIL, RESUME_LIVE, RETRY, SWITCH_SOURCE

### Community 53 - "ApiException"
Cohesion: 0.20
Nodes (10): ApiException, Failed, Loading, Ready, SeriesUi, Done, Failed, Idle (+2 more)

## Knowledge Gaps
- **86 isolated node(s):** `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED`, `NETWORK`, `HTTP` (+81 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 242 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **22 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `PlayerEngine` connect `PlayerEngine` to `PlaybackProfile`, `AlphaApp.kt`, `PlayerEngine.kt`, `Test`, `PlayRequest`, `EngineState`, `BufferLevel`, `PlayerActivity`, `Settings`, `.handleError`, `PlayerActivity.kt`, `ReconnectController`, `EngineLogicTest.kt`, `Alpha Player — Audit du projet existant`, `ErrorKind`, `MetricsSnapshot`?**
  _High betweenness centrality (0.168) - this node is a cross-community bridge._
- **Are the 5 inferred relationships involving `PlayerEngine` (e.g. with `LoopGuard` and `ReconnectController`) actually correct?**
  _`PlayerEngine` has 5 INFERRED edges - model-reasoned connections that need verification._
- **What connects `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED` to the rest of the system?**
  _86 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `CatalogDao` be split into smaller, more focused modules?**
  _Cohesion score 0.07662337662337662 - nodes in this community are weakly interconnected._
- **Why does `PlayerActivity` connect `PlayerActivity` to `CatalogDao`, `PlayRequest`, `PlayerEngine`, `TileAdapter`, `PlayerActivity.kt`, `DeviceDiagnostics`, `Alpha Player — Audit du projet existant`, `.onViewCreated`?**
  _High betweenness centrality (0.085) - this node is a cross-community bridge._
- **Are the 2 inferred relationships involving `PlayerActivity` (e.g. with `TileAdapter` and `10. Risques techniques`) actually correct?**
  _`PlayerActivity` has 2 INFERRED edges - model-reasoned connections that need verification._
- **Should `CredentialStore.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.1225296442687747 - nodes in this community are weakly interconnected._