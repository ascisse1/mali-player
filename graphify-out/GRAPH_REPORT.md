# Graph Report - alpha player  (2026-12-05)

## Corpus Check
- 41 files · ~112,088 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 63 file(s) not represented in the graph (top: .xml 54, .m3u 3, .properties 2)

## Summary
- 1022 nodes · 2365 edges · 55 communities (30 shown, 25 thin omitted)
- Extraction: 98% EXTRACTED · 2% INFERRED · 0% AMBIGUOUS · INFERRED: 48 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `927f1b6f`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- CatalogDao
- CredentialStore.kt
- PlayerActivity
- Test
- PlayerEngine
- BrowseViewModel
- XtreamAccount
- LoginActivity.kt
- InterventionType
- MainActivity
- PlayRequest
- M3uParser
- NetworkSimulation
- Repository
- Test
- XtreamParser
- DiagCode
- Test
- PlayerActivity.kt
- EngineLogicTest.kt
- Common.kt
- DeviceDiagnostics
- RecoveryAction
- Alpha Player — Audit du projet existant
- ErrorKind
- AutoPilotFragment.kt
- Repository.kt
- Finding
- MetricsSnapshot
- XtreamParserTest
- AutoTuner
- AlphaApp.kt
- Severity
- RedirectGuard.kt
- .intervention
- State
- ReconnectControllerTest
- ThrottlingDataSource
- XtreamApiTest
- Reason
- ApiException
- PcmOnlyAudioSink
- XtreamUrlsTest
- SeriesUi
- .buildAudioSink
- EpgAndSeries.kt

## God Nodes (most connected - your core abstractions)
1. `PlayerEngine` - 54 edges
2. `PlayerActivity` - 44 edges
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

## Communities (55 total, 25 thin omitted)

### Community 0 - "CatalogDao"
Cohesion: 0.09
Nodes (10): AlphaDb, CatalogDao, CategoryEntity, EpgEntity, FavoriteEntity, HistoryEntity, LockedCategoryEntity, StreamEntity (+2 more)

### Community 1 - "CredentialStore.kt"
Cohesion: 0.12
Nodes (8): Account, CredentialStore, Encryption, KEYSTORE, NONE_STORED, PRIVATE_STORAGE_ONLY, M3u, Xtream

### Community 2 - "PlayerActivity"
Cohesion: 0.07
Nodes (9): SeekSteps, formatDuration(), toast(), PanelMode, CATEGORY, FAVORITES, RECENT, PlayerActivity (+1 more)

### Community 4 - "Test"
Cohesion: 0.10
Nodes (10): NetInputs, SmartDoctor, LoopGuard, CleartextHostTest, DecoderStallTest, LoopGuardTest, PlaylistUrlTest, RedirectGuardTest (+2 more)

### Community 5 - "PlayerEngine"
Cohesion: 0.06
Nodes (24): Buffering, Ended, EngineState, Failed, Idle, Loading, Paused, PlayerEngine (+16 more)

### Community 6 - "BrowseViewModel"
Cohesion: 0.14
Nodes (3): BrowseFragment, BrowseUi, BrowseViewModel

### Community 7 - "XtreamAccount"
Cohesion: 0.25
Nodes (3): Redact, XtreamAccount, XtreamApi

### Community 8 - "LoginActivity.kt"
Cohesion: 0.15
Nodes (8): apiMessage(), Done, Failed, Idle, LoginActivity, LoginState, LoginViewModel, Working

### Community 9 - "InterventionType"
Cohesion: 0.13
Nodes (14): Intervention, InterventionType, BUFFER_LOWERED, BUFFER_RAISED, LIVE_RESYNC, MEMORY_PRESSURE, NETWORK_BACK, QUALITY_CHANGED (+6 more)

### Community 10 - "MainActivity"
Cohesion: 0.09
Nodes (7): HomeFragment, HomeViewModel, ListFragment, ListViewModel, openTile(), MainActivity, Tab

### Community 11 - "PlayRequest"
Cohesion: 0.17
Nodes (5): SourceResolver, XtreamUrls, PlayRequest, SourceCandidate, SourceResolverTest

### Community 12 - "M3uParser"
Cohesion: 0.24
Nodes (3): M3uEntry, M3uParser, M3uParserTest

### Community 16 - "XtreamParser"
Cohesion: 0.24
Nodes (5): EpgListing, Episode, RawCategory, SeriesInfo, XtreamParser

### Community 17 - "DiagCode"
Cohesion: 0.10
Nodes (20): DiagCode, ACCESS_DENIED, CLEARTEXT_BLOCKED, CODEC_INCOMPATIBLE, CONNECTION_INTERRUPTED, CONNECTION_UNSTABLE, DECODING_OVERLOAD, FREQUENT_BUFFERING (+12 more)

### Community 21 - "EngineLogicTest.kt"
Cohesion: 0.17
Nodes (8): Cancellable, ErrorClassifier, ReconnectController, ReconnectPolicy, RecoveryPlanner, Scheduler, OneShot, ReconnectFloorTest

### Community 22 - "Common.kt"
Cohesion: 0.07
Nodes (7): Dialogs, Holder, TextRow, TextRowAdapter, Tile, TileAdapter, SettingsFragment

### Community 23 - "DeviceDiagnostics"
Cohesion: 0.08
Nodes (4): DeviceDiagnostics, ReportSection, DiagnosticsFragment, DiagViewModel

### Community 24 - "RecoveryAction"
Cohesion: 0.40
Nodes (5): RecoveryAction, FAIL, RESUME_LIVE, RETRY, SWITCH_SOURCE

### Community 25 - "Alpha Player — Audit du projet existant"
Cohesion: 0.05
Nodes (35): 10. Risques techniques, 11. Plan d'évolution priorisé, 12. Essai réel contre le fournisseur (4 décembre 2026, émulateur), 13. Décision ouverte : trafic HTTP en clair, 14. Second fournisseur et corrections associées (4 décembre 2026, émulateur), 15. Version bêta 1.0.0-beta1 (4 décembre 2026), 16. Version 1.0.0 (5 décembre 2026), 1. Langage, frameworks, dépendances (+27 more)

### Community 26 - "ErrorKind"
Cohesion: 0.18
Nodes (11): ErrorKind, AUTH, BEHIND_LIVE, CLEARTEXT, DECODER, NETWORK, NOT_FOUND, OTHER (+3 more)

### Community 29 - "Finding"
Cohesion: 0.15
Nodes (12): Finding, ALL_GOOD, DECODING_PROBLEM, HIGH_LATENCY, INSUFFICIENT_DATA, LOW_INTERNET_RATE, NO_CONNECTIVITY, PACKET_LOSS (+4 more)

### Community 30 - "MetricsSnapshot"
Cohesion: 0.12
Nodes (6): ErrorRecord, MetricsSnapshot, PlaybackStatsHub, SessionMetrics, StabilityScore, MetricsTest

### Community 31 - "XtreamParserTest"
Cohesion: 0.24
Nodes (4): RawStream, b64(), reader(), XtreamParserTest

### Community 34 - "AlphaApp.kt"
Cohesion: 0.06
Nodes (7): AlphaApp, AppGraph, Settings, NetworkProbe, PingResult, ProbeResult, toInputs()

### Community 35 - "Severity"
Cohesion: 0.32
Nodes (7): Diagnosis, Severity, CRITICAL, INFO, OK, WARNING, PilotUi

### Community 39 - "State"
Cohesion: 0.50
Nodes (4): State, IDLE, SCHEDULED, WAITING_NETWORK

### Community 40 - "ReconnectControllerTest"
Cohesion: 0.27
Nodes (3): FakeScheduler, ReconnectControllerTest, Task

### Community 43 - "Reason"
Cohesion: 0.33
Nodes (6): Reason, AUTH, CLEARTEXT, FORMAT, HTTP, NETWORK

### Community 47 - "SeriesUi"
Cohesion: 0.50
Nodes (4): Failed, Loading, Ready, SeriesUi

### Community 53 - "EpgAndSeries.kt"
Cohesion: 0.17
Nodes (4): EpgFragment, EpgViewModel, SeriesActivity, SeriesViewModel

## Knowledge Gaps
- **86 isolated node(s):** `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED`, `NETWORK`, `HTTP` (+81 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 251 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **25 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `PlayerEngine` connect `PlayerEngine` to `AlphaApp.kt`, `PlayerEngine.kt`, `Test`, `PlayerActivity`, `PlayRequest`, `NetworkSimulation`, `.buildAudioSink`, `EngineLogicTest.kt`, `PlayerActivity.kt`, `Alpha Player — Audit du projet existant`, `ErrorKind`, `MetricsSnapshot`?**
  _High betweenness centrality (0.200) - this node is a cross-community bridge._
- **Are the 5 inferred relationships involving `PlayerEngine` (e.g. with `LoopGuard` and `ReconnectController`) actually correct?**
  _`PlayerEngine` has 5 INFERRED edges - model-reasoned connections that need verification._
- **What connects `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED` to the rest of the system?**
  _86 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `CatalogDao` be split into smaller, more focused modules?**
  _Cohesion score 0.09142857142857143 - nodes in this community are weakly interconnected._
- **Why does `PlayerActivity` connect `PlayerActivity` to `CatalogDao`, `PlayerEngine`, `MainActivity`, `PlayRequest`, `PlayerActivity.kt`, `Common.kt`, `DeviceDiagnostics`, `Alpha Player — Audit du projet existant`?**
  _High betweenness centrality (0.107) - this node is a cross-community bridge._
- **Are the 2 inferred relationships involving `PlayerActivity` (e.g. with `TileAdapter` and `10. Risques techniques`) actually correct?**
  _`PlayerActivity` has 2 INFERRED edges - model-reasoned connections that need verification._
- **Should `CredentialStore.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.1225296442687747 - nodes in this community are weakly interconnected._