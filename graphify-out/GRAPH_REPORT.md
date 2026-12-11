# Graph Report - alpha player  (2026-12-11)

## Corpus Check
- 53 files · ~129,921 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 77 file(s) not represented in the graph (top: .xml 68, .m3u 3, .properties 2)

## Summary
- 1363 nodes · 3238 edges · 66 communities (42 shown, 24 thin omitted)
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
- PlayerEngine.kt
- Test
- PlayerEngine
- BrowseFragment.kt
- .buildRequest
- LoginActivity.kt
- InterventionType
- HomeAndLists.kt
- XtreamAccount
- M3uParser
- NetworkSimulation
- Repository
- Test
- XtreamParser
- DiagCode
- DiagnosticsFragment.kt
- Test
- launch
- ReconnectController
- Showcase.kt
- DeviceDiagnostics
- Detail.kt
- Alpha Player — Audit du projet existant
- ErrorKind
- Db.kt
- AutoPilotFragment.kt
- Finding
- MetricsSnapshot
- MainActivity
- fake_xtream.py
- PlayerActivity.kt
- PlaybackProfile
- AlphaApp.kt
- Redact
- Search.kt
- EngineState
- DataLayerTest.kt
- ThrottlingDataSource
- .effectiveLevel
- Reason
- SpeedTest.kt
- EngineLogicTest.kt
- NetworkProbe.kt
- V11Test
- EpgAndSeries.kt
- Common.kt
- AutoTuner
- Settings
- Test
- PlaybackStatsHub
- SpeedTier
- ChannelHealthEntity
- StallVerdict
- Phase
- XtreamApiTest
- CategoryEntity

## God Nodes (most connected - your core abstractions)
1. `PlayerActivity` - 64 edges
2. `PlayerEngine` - 57 edges
3. `CatalogDao` - 53 edges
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

## Communities (66 total, 24 thin omitted)

### Community 0 - "CatalogDao"
Cohesion: 0.10
Nodes (3): CatalogDao, HistoryEntity, StreamEntity

### Community 1 - "CredentialStore"
Cohesion: 0.13
Nodes (9): Account, CredentialStore, Encryption, KEYSTORE, NONE_STORED, PRIVATE_STORAGE_ONLY, M3u, Stored (+1 more)

### Community 2 - "PlayerActivity"
Cohesion: 0.07
Nodes (10): PlayRequest, SeekSteps, formatDuration(), toast(), PanelMode, CATEGORY, FAVORITES, RECENT (+2 more)

### Community 4 - "Test"
Cohesion: 0.10
Nodes (10): NetInputs, SmartDoctor, LoopGuard, CleartextHostTest, DecoderStallTest, LoopGuardTest, PlaylistUrlTest, RedirectGuardTest (+2 more)

### Community 6 - "BrowseFragment.kt"
Cohesion: 0.07
Nodes (10): CatalogFilter, CatalogQuery, CatalogTags, BrowseFragment, BrowseUi, BrowseViewModel, Facets, CatalogQueryTest (+2 more)

### Community 7 - ".buildRequest"
Cohesion: 0.29
Nodes (3): SourceResolver, SourceCandidate, SourceResolverTest

### Community 8 - "LoginActivity.kt"
Cohesion: 0.19
Nodes (7): Done, Failed, Idle, LoginActivity, LoginState, LoginViewModel, Working

### Community 9 - "InterventionType"
Cohesion: 0.12
Nodes (16): InterventionType, AUDIO_SOFTWARE, BUFFER_LOWERED, BUFFER_RAISED, LIVE_RESYNC, MEMORY_PRESSURE, NETWORK_BACK, QUALITY_CHANGED (+8 more)

### Community 10 - "HomeAndLists.kt"
Cohesion: 0.15
Nodes (5): HomeRow, HomeUi, HomeViewModel, ListFragment, ListViewModel

### Community 11 - "XtreamAccount"
Cohesion: 0.11
Nodes (5): XtreamAccount, XtreamApi, XtreamUrls, XtreamAuth, XtreamUrlsTest

### Community 12 - "M3uParser"
Cohesion: 0.29
Nodes (3): M3uEntry, M3uParser, M3uParserTest

### Community 14 - "Repository"
Cohesion: 0.12
Nodes (3): Repository, SyncState, ApiException

### Community 15 - "Test"
Cohesion: 0.19
Nodes (3): NetworkVerdictTest, reader(), XtreamParserTest

### Community 16 - "XtreamParser"
Cohesion: 0.23
Nodes (6): EpgListing, RawCategory, RawStream, SeriesInfo, VodInfo, XtreamParser

### Community 17 - "DiagCode"
Cohesion: 0.10
Nodes (20): DiagCode, ACCESS_DENIED, CLEARTEXT_BLOCKED, CODEC_INCOMPATIBLE, CONNECTION_INTERRUPTED, CONNECTION_UNSTABLE, DECODING_OVERLOAD, FREQUENT_BUFFERING (+12 more)

### Community 21 - "ReconnectController"
Cohesion: 0.16
Nodes (8): ReconnectController, ReconnectPolicy, State, IDLE, SCHEDULED, WAITING_NETWORK, OneShot, ReconnectFloorTest

### Community 22 - "Showcase.kt"
Cohesion: 0.12
Nodes (6): Holder, ShowcaseFragment, ShowcaseUi, ShowcaseViewModel, ShowRow, ShowRowAdapter

### Community 24 - "Detail.kt"
Cohesion: 0.10
Nodes (7): Episode, EpisodeOrder, DetailActivity, metaLine(), SeriesActivity, TrailerUi, openTile()

### Community 25 - "Alpha Player — Audit du projet existant"
Cohesion: 0.04
Nodes (45): 10. Risques techniques, 11. Plan d'évolution priorisé, 12. Essai réel contre le fournisseur (4 décembre 2026, émulateur), 13. Décision ouverte : trafic HTTP en clair, 14. Second fournisseur et corrections associées (4 décembre 2026, émulateur), 15. Version bêta 1.0.0-beta1 (4 décembre 2026), 16. Version 1.0.0 (5 décembre 2026), 17. Version 1.1.0 (5 décembre 2026) — essais sur émulateur uniquement (+37 more)

### Community 26 - "ErrorKind"
Cohesion: 0.13
Nodes (12): ErrorKind, AUTH, BEHIND_LIVE, CLEARTEXT, DECODER, NETWORK, NOT_FOUND, OTHER (+4 more)

### Community 27 - "Db.kt"
Cohesion: 0.11
Nodes (5): AlphaDb, FavoriteEntity, HiddenCategoryEntity, LockedCategoryEntity, StreamPrefEntity

### Community 28 - "AutoPilotFragment.kt"
Cohesion: 0.15
Nodes (10): Diagnosis, Severity, CRITICAL, INFO, OK, WARNING, AutoPilotFragment, AutoPilotViewModel (+2 more)

### Community 29 - "Finding"
Cohesion: 0.15
Nodes (12): Finding, ALL_GOOD, DECODING_PROBLEM, HIGH_LATENCY, INSUFFICIENT_DATA, LOW_INTERNET_RATE, NO_CONNECTIVITY, PACKET_LOSS (+4 more)

### Community 30 - "MetricsSnapshot"
Cohesion: 0.16
Nodes (4): ErrorRecord, MetricsSnapshot, SessionMetrics, MetricsTest

### Community 32 - "fake_xtream.py"
Cohesion: 0.14
Nodes (5): b64(), Handler, movies(), poster(), series()

### Community 35 - "PlaybackProfile"
Cohesion: 0.13
Nodes (10): BufferLevel, LARGE, NORMAL, SMALL, XLARGE, NetTimeouts, PlaybackProfile, AUTO (+2 more)

### Community 36 - "AlphaApp.kt"
Cohesion: 0.06
Nodes (6): AlphaApp, AppGraph, RedirectGuard, RedirectGuardInterceptor, UpdateInfo, Updater

### Community 38 - "Search.kt"
Cohesion: 0.18
Nodes (3): SearchFragment, SearchUi, SearchViewModel

### Community 39 - "EngineState"
Cohesion: 0.22
Nodes (9): Buffering, Ended, EngineState, Failed, Idle, Loading, Paused, Playing (+1 more)

### Community 42 - ".effectiveLevel"
Cohesion: 0.19
Nodes (3): BufferParams, BufferPolicy, BufferPolicyTest

### Community 43 - "Reason"
Cohesion: 0.33
Nodes (6): Reason, AUTH, CLEARTEXT, FORMAT, HTTP, NETWORK

### Community 44 - "SpeedTest.kt"
Cohesion: 0.12
Nodes (3): SpeedResult, SpeedTest, RequestBody

### Community 46 - "EngineLogicTest.kt"
Cohesion: 0.18
Nodes (11): Cancellable, ErrorClassifier, RecoveryAction, FAIL, RESUME_LIVE, RETRY, SWITCH_SOURCE, RecoveryPlanner (+3 more)

### Community 47 - "NetworkProbe.kt"
Cohesion: 0.16
Nodes (4): NetworkProbe, PingResult, ProbeResult, toInputs()

### Community 53 - "EpgAndSeries.kt"
Cohesion: 0.13
Nodes (7): EpgFragment, EpgViewModel, Failed, Loading, Ready, SeriesUi, SeriesViewModel

### Community 54 - "Common.kt"
Cohesion: 0.06
Nodes (11): AccountsUi, apiMessage(), Dialogs, Holder, liveTile(), TextRow, TextRowAdapter, Tile (+3 more)

### Community 57 - "Test"
Cohesion: 0.20
Nodes (3): SpeedVerdict, SpeedVerdictTest, StallPolicyTest

### Community 58 - "PlaybackStatsHub"
Cohesion: 0.22
Nodes (3): Intervention, PlaybackStatsHub, StabilityScore

### Community 59 - "SpeedTier"
Cohesion: 0.33
Nodes (6): SpeedTier, FULL_HD, HD, INSUFFICIENT, SD, UHD

### Community 61 - "StallVerdict"
Cohesion: 0.25
Nodes (7): StallPolicy, StallVerdict, FROZEN, SLOW, STUCK, WAIT, 18. Version 1.2.0 (10 décembre 2026) — stabilité et test de débit

### Community 62 - "Phase"
Cohesion: 0.50
Nodes (4): Phase, DOWNLOAD, PING, UPLOAD

### Community 70 - "CategoryEntity"
Cohesion: 0.25
Nodes (3): CategoryEntity, EpgEntity, EpgUi

## Knowledge Gaps
- **101 isolated node(s):** `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED`, `NETWORK`, `HTTP` (+96 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 307 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **24 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `PlayerEngine` connect `PlayerEngine` to `PlayerActivity`, `PlayerEngine.kt`, `Test`, `PlaybackProfile`, `ErrorKind`, `EngineState`, `PlayerActivity.kt`, `NetworkSimulation`, `ReconnectController`, `Settings`, `Alpha Player — Audit du projet existant`, `PlaybackStatsHub`, `MetricsSnapshot`?**
  _High betweenness centrality (0.122) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `PlayerActivity` (e.g. with `TileAdapter` and `toast()`) actually correct?**
  _`PlayerActivity` has 3 INFERRED edges - model-reasoned connections that need verification._
- **What connects `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED` to the rest of the system?**
  _101 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `CatalogDao` be split into smaller, more focused modules?**
  _Cohesion score 0.09856035437430787 - nodes in this community are weakly interconnected._
- **Why does `StreamEntity` connect `CatalogDao` to `PlayerActivity.kt`, `.pageFiltered`, `PlayerActivity`, `BrowseFragment.kt`, `CategoryEntity`, `Search.kt`, `HomeAndLists.kt`, `Repository`, `EpgAndSeries.kt`, `Common.kt`, `Showcase.kt`, `Detail.kt`, `Db.kt`?**
  _High betweenness centrality (0.117) - this node is a cross-community bridge._
- **Are the 5 inferred relationships involving `PlayerEngine` (e.g. with `LoopGuard` and `ReconnectController`) actually correct?**
  _`PlayerEngine` has 5 INFERRED edges - model-reasoned connections that need verification._
- **Should `CredentialStore` be split into smaller, more focused modules?**
  _Cohesion score 0.13333333333333333 - nodes in this community are weakly interconnected._