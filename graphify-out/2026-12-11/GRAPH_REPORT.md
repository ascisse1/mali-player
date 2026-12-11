# Graph Report - alpha player  (2026-12-11)

## Corpus Check
- 52 files · ~128,588 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 76 file(s) not represented in the graph (top: .xml 67, .m3u 3, .properties 2)

## Summary
- 1349 nodes · 3206 edges · 70 communities (39 shown, 31 thin omitted)
- Extraction: 98% EXTRACTED · 2% INFERRED · 0% AMBIGUOUS · INFERRED: 58 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `6fd69c24`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- CatalogDao
- CredentialStore
- PlayerActivity
- Test
- PlayerEngine
- BrowseFragment.kt
- .buildRequest
- Search.kt
- InterventionType
- HomeAndLists.kt
- XtreamAccount
- DataLayerTest.kt
- NetworkSimulation
- Repository
- Test
- XtreamParser
- DiagCode
- DiagnosticsFragment.kt
- Test
- Dashboard.kt
- ReconnectController
- Showcase.kt
- DeviceDiagnostics
- Detail.kt
- Alpha Player — Audit du projet existant
- ErrorKind
- StreamEntity
- AutoPilotFragment.kt
- Finding
- MetricsSnapshot
- SettingsFragment
- toast
- PlayerActivity.kt
- PlayRequest
- AlphaApp.kt
- Redact
- formatDuration
- EngineState
- ThrottlingDataSource
- ReconnectControllerTest
- Reason
- SpeedTest.kt
- EngineLogicTest.kt
- NetworkProbe.kt
- PanelMode
- EpgAndSeries.kt
- Common.kt
- AutoTuner
- RedirectGuard.kt
- Test
- PcmOnlyAudioSink
- SpeedTier
- .intervention
- StallVerdict
- Phase
- State
- .buildAudioSink
- XtreamApiTest
- EpgEntity

## God Nodes (most connected - your core abstractions)
1. `PlayerActivity` - 64 edges
2. `PlayerEngine` - 57 edges
3. `CatalogDao` - 52 edges
4. `Repository` - 39 edges
5. `StreamEntity` - 34 edges
6. `XtreamAccount` - 28 edges
7. `MainActivity` - 27 edges
8. `CredentialStore` - 24 edges
9. `ApiException` - 24 edges
10. `DiagCode` - 24 edges

## Surprising Connections (you probably didn't know these)
- `11. Plan d'évolution priorisé` --references--> `PlayerEngine`  [INFERRED]
  docs/ALPHA_PLAYER_AUDIT.md → app/src/main/java/com/alpha/player/player/PlayerEngine.kt
- `18. Version 1.2.0 (10 décembre 2026) — stabilité et test de débit` --references--> `SpeedTest`  [INFERRED]
  docs/ALPHA_PLAYER_AUDIT.md → app/src/main/java/com/alpha/player/diag/SpeedTest.kt
- `10. Risques techniques` --references--> `PlayerEngine`  [INFERRED]
  docs/ALPHA_PLAYER_AUDIT.md → app/src/main/java/com/alpha/player/player/PlayerEngine.kt
- `10. Risques techniques` --references--> `PlayerActivity`  [INFERRED]
  docs/ALPHA_PLAYER_AUDIT.md → app/src/main/java/com/alpha/player/ui/PlayerActivity.kt
- `18. Version 1.2.0 (10 décembre 2026) — stabilité et test de débit` --references--> `StallPolicy`  [INFERRED]
  docs/ALPHA_PLAYER_AUDIT.md → app/src/main/java/com/alpha/player/player/AutoPilot.kt

## Import Cycles
- None detected.

## Communities (70 total, 31 thin omitted)

### Community 1 - "CredentialStore"
Cohesion: 0.07
Nodes (14): Account, CredentialStore, Encryption, KEYSTORE, NONE_STORED, PRIVATE_STORAGE_ONLY, M3u, Stored (+6 more)

### Community 4 - "Test"
Cohesion: 0.10
Nodes (8): NetInputs, LoopGuard, DecoderStallTest, LoopGuardTest, PlaylistUrlTest, RedirectGuardTest, SeekStepsTest, SmartDoctorTest

### Community 5 - "PlayerEngine"
Cohesion: 0.05
Nodes (16): Settings, PlayerEngine, Reconnecting, BufferLevel, LARGE, NORMAL, SMALL, XLARGE (+8 more)

### Community 6 - "BrowseFragment.kt"
Cohesion: 0.08
Nodes (10): CatalogFilter, CatalogQuery, CatalogTags, BrowseFragment, BrowseUi, BrowseViewModel, Facets, CatalogParsingTest (+2 more)

### Community 7 - ".buildRequest"
Cohesion: 0.29
Nodes (3): SourceResolver, SourceCandidate, SourceResolverTest

### Community 8 - "Search.kt"
Cohesion: 0.08
Nodes (11): apiMessage(), Done, Failed, Idle, LoginActivity, LoginState, LoginViewModel, Working (+3 more)

### Community 9 - "InterventionType"
Cohesion: 0.13
Nodes (15): InterventionType, BUFFER_LOWERED, BUFFER_RAISED, LIVE_RESYNC, MEMORY_PRESSURE, NETWORK_BACK, QUALITY_CHANGED, RECONNECT (+7 more)

### Community 10 - "HomeAndLists.kt"
Cohesion: 0.15
Nodes (5): HomeRow, HomeUi, HomeViewModel, ListFragment, ListViewModel

### Community 11 - "XtreamAccount"
Cohesion: 0.15
Nodes (4): XtreamAccount, XtreamApi, XtreamUrls, XtreamUrlsTest

### Community 12 - "DataLayerTest.kt"
Cohesion: 0.16
Nodes (4): StreamType, M3uEntry, M3uParser, M3uParserTest

### Community 14 - "Repository"
Cohesion: 0.09
Nodes (4): Repository, SyncState, ApiException, SeriesInfo

### Community 15 - "Test"
Cohesion: 0.18
Nodes (4): b64(), NetworkVerdictTest, reader(), XtreamParserTest

### Community 16 - "XtreamParser"
Cohesion: 0.20
Nodes (6): EpgListing, RawCategory, RawStream, VodInfo, XtreamAuth, XtreamParser

### Community 17 - "DiagCode"
Cohesion: 0.10
Nodes (20): DiagCode, ACCESS_DENIED, CLEARTEXT_BLOCKED, CODEC_INCOMPATIBLE, CONNECTION_INTERRUPTED, CONNECTION_UNSTABLE, DECODING_OVERLOAD, FREQUENT_BUFFERING (+12 more)

### Community 21 - "ReconnectController"
Cohesion: 0.19
Nodes (5): Cancellable, ReconnectController, ReconnectPolicy, OneShot, ReconnectFloorTest

### Community 22 - "Showcase.kt"
Cohesion: 0.06
Nodes (8): MainActivity, Tab, Holder, ShowcaseFragment, ShowcaseUi, ShowcaseViewModel, ShowRow, ShowRowAdapter

### Community 24 - "Detail.kt"
Cohesion: 0.11
Nodes (6): Episode, EpisodeOrder, DetailActivity, metaLine(), SeriesActivity, openTile()

### Community 25 - "Alpha Player — Audit du projet existant"
Cohesion: 0.04
Nodes (43): 10. Risques techniques, 11. Plan d'évolution priorisé, 12. Essai réel contre le fournisseur (4 décembre 2026, émulateur), 13. Décision ouverte : trafic HTTP en clair, 14. Second fournisseur et corrections associées (4 décembre 2026, émulateur), 15. Version bêta 1.0.0-beta1 (4 décembre 2026), 16. Version 1.0.0 (5 décembre 2026), 17. Version 1.1.0 (5 décembre 2026) — essais sur émulateur uniquement (+35 more)

### Community 26 - "ErrorKind"
Cohesion: 0.18
Nodes (11): ErrorKind, AUTH, BEHIND_LIVE, CLEARTEXT, DECODER, NETWORK, NOT_FOUND, OTHER (+3 more)

### Community 27 - "StreamEntity"
Cohesion: 0.12
Nodes (8): AlphaDb, ChannelHealthEntity, FavoriteEntity, HiddenCategoryEntity, HistoryEntity, LockedCategoryEntity, StreamEntity, StreamPrefEntity

### Community 28 - "AutoPilotFragment.kt"
Cohesion: 0.18
Nodes (10): Diagnosis, Severity, CRITICAL, INFO, OK, WARNING, SmartDoctor, AutoPilotFragment (+2 more)

### Community 29 - "Finding"
Cohesion: 0.15
Nodes (12): Finding, ALL_GOOD, DECODING_PROBLEM, HIGH_LATENCY, INSUFFICIENT_DATA, LOW_INTERNET_RATE, NO_CONNECTIVITY, PACKET_LOSS (+4 more)

### Community 30 - "MetricsSnapshot"
Cohesion: 0.10
Nodes (7): Intervention, ErrorRecord, MetricsSnapshot, PlaybackStatsHub, SessionMetrics, StabilityScore, MetricsTest

### Community 32 - "toast"
Cohesion: 0.27
Nodes (3): Dialogs, toast(), UpdateUi

### Community 36 - "AlphaApp.kt"
Cohesion: 0.06
Nodes (6): AlphaApp, AppGraph, UpdateInfo, Updater, VersionCompare, V11Test

### Community 39 - "EngineState"
Cohesion: 0.20
Nodes (9): Buffering, Ended, EngineState, Failed, Idle, Loading, Paused, Playing (+1 more)

### Community 42 - "ReconnectControllerTest"
Cohesion: 0.27
Nodes (3): FakeScheduler, ReconnectControllerTest, Task

### Community 43 - "Reason"
Cohesion: 0.33
Nodes (6): Reason, AUTH, CLEARTEXT, FORMAT, HTTP, NETWORK

### Community 44 - "SpeedTest.kt"
Cohesion: 0.12
Nodes (3): SpeedResult, SpeedTest, RequestBody

### Community 46 - "EngineLogicTest.kt"
Cohesion: 0.17
Nodes (9): ErrorClassifier, RecoveryAction, FAIL, RESUME_LIVE, RETRY, SWITCH_SOURCE, RecoveryPlanner, Scheduler (+1 more)

### Community 47 - "NetworkProbe.kt"
Cohesion: 0.16
Nodes (4): NetworkProbe, PingResult, ProbeResult, toInputs()

### Community 52 - "PanelMode"
Cohesion: 0.25
Nodes (4): PanelMode, CATEGORY, FAVORITES, RECENT

### Community 53 - "EpgAndSeries.kt"
Cohesion: 0.13
Nodes (9): CategoryEntity, EpgFragment, EpgUi, EpgViewModel, Failed, Loading, Ready, SeriesUi (+1 more)

### Community 54 - "Common.kt"
Cohesion: 0.10
Nodes (7): AccountsUi, Holder, liveTile(), TextRow, TextRowAdapter, Tile, TileAdapter

### Community 57 - "Test"
Cohesion: 0.20
Nodes (3): SpeedVerdict, SpeedVerdictTest, StallPolicyTest

### Community 59 - "SpeedTier"
Cohesion: 0.33
Nodes (6): SpeedTier, FULL_HD, HD, INSUFFICIENT, SD, UHD

### Community 61 - "StallVerdict"
Cohesion: 0.25
Nodes (7): StallPolicy, StallVerdict, FROZEN, SLOW, STUCK, WAIT, 18. Version 1.2.0 (10 décembre 2026) — stabilité et test de débit

### Community 62 - "Phase"
Cohesion: 0.50
Nodes (4): Phase, DOWNLOAD, PING, UPLOAD

### Community 64 - "State"
Cohesion: 0.50
Nodes (4): State, IDLE, SCHEDULED, WAITING_NETWORK

## Knowledge Gaps
- **100 isolated node(s):** `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED`, `NETWORK`, `HTTP` (+95 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 303 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **31 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `PlayerEngine` connect `PlayerEngine` to `.buildAudioSink`, `PlayerActivity.kt`, `PlayerEngine.kt`, `Test`, `PlayRequest`, `PlayerActivity`, `EngineState`, `NetworkSimulation`, `ReconnectController`, `Alpha Player — Audit du projet existant`, `ErrorKind`, `MetricsSnapshot`?**
  _High betweenness centrality (0.132) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `PlayerActivity` (e.g. with `TileAdapter` and `toast()`) actually correct?**
  _`PlayerActivity` has 3 INFERRED edges - model-reasoned connections that need verification._
- **What connects `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED` to the rest of the system?**
  _100 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `CatalogDao` be split into smaller, more focused modules?**
  _Cohesion score 0.10241820768136557 - nodes in this community are weakly interconnected._
- **Why does `PlayerActivity` connect `PlayerActivity` to `toast`, `PlayerActivity.kt`, `PlayRequest`, `PlayerEngine`, `formatDuration`, `EngineState`, `.onKeyDown`, `.build`, `PanelMode`, `Common.kt`, `Detail.kt`, `Alpha Player — Audit du projet existant`, `StreamEntity`, `.saveProgress`?**
  _High betweenness centrality (0.116) - this node is a cross-community bridge._
- **Are the 5 inferred relationships involving `PlayerEngine` (e.g. with `LoopGuard` and `ReconnectController`) actually correct?**
  _`PlayerEngine` has 5 INFERRED edges - model-reasoned connections that need verification._
- **Should `CredentialStore` be split into smaller, more focused modules?**
  _Cohesion score 0.07142857142857142 - nodes in this community are weakly interconnected._