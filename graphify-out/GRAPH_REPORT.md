# Graph Report - alpha player  (2026-12-05)

## Corpus Check
- 47 files · ~122,529 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 72 file(s) not represented in the graph (top: .xml 63, .m3u 3, .properties 2)

## Summary
- 1236 nodes · 2965 edges · 52 communities (35 shown, 17 thin omitted)
- Extraction: 98% EXTRACTED · 2% INFERRED · 0% AMBIGUOUS · INFERRED: 56 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `656c530b`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- CatalogDao
- CredentialStore
- PlayerActivity
- PlayerEngine.kt
- Test
- PlayerEngine
- BrowseViewModel
- XtreamAccount
- LoginActivity.kt
- InterventionType
- HomeAndLists.kt
- .buildRequest
- DataLayerTest.kt
- NetworkSimulation
- Repository
- Test
- XtreamParser
- DiagCode
- DiagnosticsFragment.kt
- Test
- Common.kt
- ReconnectController
- TileAdapter
- DeviceDiagnostics
- SeriesActivity
- Alpha Player — Audit du projet existant
- EngineLogicTest.kt
- StreamEntity
- PlaybackProfile
- Finding
- MetricsSnapshot
- MainActivity
- fake_xtream.py
- Search.kt
- NetworkProbe.kt
- AlphaApp.kt
- Redact
- Settings
- EngineState
- ReconnectControllerTest
- ThrottlingDataSource
- XtreamApiTest
- Reason
- CategoryEntity
- ChannelHealthEntity
- SeriesUi
- AutoPilotFragment.kt

## God Nodes (most connected - your core abstractions)
1. `PlayerActivity` - 62 edges
2. `PlayerEngine` - 55 edges
3. `CatalogDao` - 47 edges
4. `Repository` - 39 edges
5. `StreamEntity` - 33 edges
6. `XtreamAccount` - 28 edges
7. `MainActivity` - 27 edges
8. `CredentialStore` - 24 edges
9. `ApiException` - 24 edges
10. `DiagCode` - 24 edges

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

## Communities (52 total, 17 thin omitted)

### Community 1 - "CredentialStore"
Cohesion: 0.13
Nodes (9): Account, CredentialStore, Encryption, KEYSTORE, NONE_STORED, PRIVATE_STORAGE_ONLY, M3u, Stored (+1 more)

### Community 2 - "PlayerActivity"
Cohesion: 0.06
Nodes (10): PlayRequest, SeekSteps, formatDuration(), toast(), PanelMode, CATEGORY, FAVORITES, RECENT (+2 more)

### Community 4 - "Test"
Cohesion: 0.10
Nodes (9): NetInputs, SmartDoctor, LoopGuard, DecoderStallTest, LoopGuardTest, PlaylistUrlTest, RedirectGuardTest, SeekStepsTest (+1 more)

### Community 5 - "PlayerEngine"
Cohesion: 0.12
Nodes (3): Failed, PlayerEngine, Reconnecting

### Community 6 - "BrowseViewModel"
Cohesion: 0.07
Nodes (6): BrowseFragment, BrowseViewModel, Dialogs, liveTile(), UpdateUi, SettingsFragment

### Community 7 - "XtreamAccount"
Cohesion: 0.14
Nodes (4): XtreamAccount, XtreamApi, XtreamUrls, XtreamUrlsTest

### Community 8 - "LoginActivity.kt"
Cohesion: 0.16
Nodes (8): apiMessage(), Done, Failed, Idle, LoginActivity, LoginState, LoginViewModel, Working

### Community 9 - "InterventionType"
Cohesion: 0.11
Nodes (15): Intervention, InterventionType, BUFFER_LOWERED, BUFFER_RAISED, LIVE_RESYNC, MEMORY_PRESSURE, NETWORK_BACK, QUALITY_CHANGED (+7 more)

### Community 10 - "HomeAndLists.kt"
Cohesion: 0.12
Nodes (8): VersionCompare, HomeFragment, HomeRow, HomeUi, HomeViewModel, ListFragment, ListViewModel, openTile()

### Community 11 - ".buildRequest"
Cohesion: 0.29
Nodes (3): SourceResolver, SourceCandidate, SourceResolverTest

### Community 12 - "DataLayerTest.kt"
Cohesion: 0.14
Nodes (4): M3uEntry, M3uParser, b64(), M3uParserTest

### Community 15 - "Test"
Cohesion: 0.19
Nodes (3): NetworkVerdictTest, reader(), XtreamParserTest

### Community 16 - "XtreamParser"
Cohesion: 0.22
Nodes (7): EpgListing, RawCategory, RawStream, SeriesInfo, VodInfo, XtreamAuth, XtreamParser

### Community 17 - "DiagCode"
Cohesion: 0.06
Nodes (30): DiagCode, ACCESS_DENIED, CLEARTEXT_BLOCKED, CODEC_INCOMPATIBLE, CONNECTION_INTERRUPTED, CONNECTION_UNSTABLE, DECODING_OVERLOAD, FREQUENT_BUFFERING (+22 more)

### Community 19 - "Test"
Cohesion: 0.21
Nodes (3): AutoTuner, AutoTunerTest, RecoveryTest

### Community 20 - "Common.kt"
Cohesion: 0.12
Nodes (3): StreamType, ApiException, BrowseUi

### Community 21 - "ReconnectController"
Cohesion: 0.14
Nodes (9): Cancellable, ReconnectController, ReconnectPolicy, State, IDLE, SCHEDULED, WAITING_NETWORK, OneShot (+1 more)

### Community 22 - "TileAdapter"
Cohesion: 0.06
Nodes (11): Holder, TextRow, TextRowAdapter, Tile, TileAdapter, Holder, ShowcaseFragment, ShowcaseUi (+3 more)

### Community 24 - "SeriesActivity"
Cohesion: 0.10
Nodes (6): Episode, EpisodeOrder, DetailActivity, metaLine(), SeriesActivity, V11Test

### Community 25 - "Alpha Player — Audit du projet existant"
Cohesion: 0.05
Nodes (37): 10. Risques techniques, 11. Plan d'évolution priorisé, 12. Essai réel contre le fournisseur (4 décembre 2026, émulateur), 13. Décision ouverte : trafic HTTP en clair, 14. Second fournisseur et corrections associées (4 décembre 2026, émulateur), 15. Version bêta 1.0.0-beta1 (4 décembre 2026), 16. Version 1.0.0 (5 décembre 2026), 17. Version 1.1.0 (5 décembre 2026) — essais sur émulateur uniquement (+29 more)

### Community 26 - "EngineLogicTest.kt"
Cohesion: 0.09
Nodes (21): ErrorClassifier, ErrorKind, AUTH, BEHIND_LIVE, CLEARTEXT, DECODER, NETWORK, NOT_FOUND (+13 more)

### Community 27 - "StreamEntity"
Cohesion: 0.11
Nodes (7): AlphaDb, FavoriteEntity, HiddenCategoryEntity, HistoryEntity, LockedCategoryEntity, StreamEntity, StreamPrefEntity

### Community 28 - "PlaybackProfile"
Cohesion: 0.11
Nodes (13): BufferLevel, LARGE, NORMAL, SMALL, XLARGE, BufferParams, BufferPolicy, NetTimeouts (+5 more)

### Community 29 - "Finding"
Cohesion: 0.15
Nodes (12): Finding, ALL_GOOD, DECODING_PROBLEM, HIGH_LATENCY, INSUFFICIENT_DATA, LOW_INTERNET_RATE, NO_CONNECTIVITY, PACKET_LOSS (+4 more)

### Community 30 - "MetricsSnapshot"
Cohesion: 0.14
Nodes (5): ErrorRecord, MetricsSnapshot, SessionMetrics, StabilityScore, MetricsTest

### Community 32 - "fake_xtream.py"
Cohesion: 0.14
Nodes (5): b64(), Handler, movies(), poster(), series()

### Community 33 - "Search.kt"
Cohesion: 0.21
Nodes (3): SearchFragment, SearchUi, SearchViewModel

### Community 34 - "NetworkProbe.kt"
Cohesion: 0.14
Nodes (4): NetworkProbe, PingResult, ProbeResult, toInputs()

### Community 36 - "AlphaApp.kt"
Cohesion: 0.06
Nodes (6): AlphaApp, AppGraph, RedirectGuard, RedirectGuardInterceptor, UpdateInfo, Updater

### Community 39 - "EngineState"
Cohesion: 0.25
Nodes (8): Buffering, Ended, EngineState, Idle, Loading, Paused, Playing, WaitingNetwork

### Community 40 - "ReconnectControllerTest"
Cohesion: 0.27
Nodes (3): FakeScheduler, ReconnectControllerTest, Task

### Community 43 - "Reason"
Cohesion: 0.33
Nodes (6): Reason, AUTH, CLEARTEXT, FORMAT, HTTP, NETWORK

### Community 44 - "CategoryEntity"
Cohesion: 0.22
Nodes (4): CategoryEntity, EpgEntity, SyncState, EpgUi

### Community 47 - "SeriesUi"
Cohesion: 0.50
Nodes (4): Failed, Loading, Ready, SeriesUi

### Community 53 - "AutoPilotFragment.kt"
Cohesion: 0.14
Nodes (3): EpgFragment, EpgViewModel, SeriesViewModel

## Knowledge Gaps
- **86 isolated node(s):** `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED`, `NETWORK`, `HTTP` (+81 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 273 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **17 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `PlayerEngine` connect `PlayerEngine` to `PlayerActivity`, `PlayerEngine.kt`, `Test`, `Settings`, `EngineState`, `InterventionType`, `NetworkSimulation`, `Common.kt`, `ReconnectController`, `Alpha Player — Audit du projet existant`, `EngineLogicTest.kt`, `PlaybackProfile`, `MetricsSnapshot`?**
  _High betweenness centrality (0.173) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `PlayerActivity` (e.g. with `TileAdapter` and `toast()`) actually correct?**
  _`PlayerActivity` has 3 INFERRED edges - model-reasoned connections that need verification._
- **What connects `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED` to the rest of the system?**
  _86 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `CatalogDao` be split into smaller, more focused modules?**
  _Cohesion score 0.10510510510510511 - nodes in this community are weakly interconnected._
- **Why does `PlayerActivity` connect `PlayerActivity` to `PlayerEngine`, `HomeAndLists.kt`, `Common.kt`, `TileAdapter`, `DeviceDiagnostics`, `SeriesActivity`, `Alpha Player — Audit du projet existant`, `StreamEntity`?**
  _High betweenness centrality (0.128) - this node is a cross-community bridge._
- **Are the 5 inferred relationships involving `PlayerEngine` (e.g. with `LoopGuard` and `ReconnectController`) actually correct?**
  _`PlayerEngine` has 5 INFERRED edges - model-reasoned connections that need verification._
- **Should `CredentialStore` be split into smaller, more focused modules?**
  _Cohesion score 0.13333333333333333 - nodes in this community are weakly interconnected._