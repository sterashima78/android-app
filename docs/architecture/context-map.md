# Domain Context Map

この文書は現在の Domain Context と Context 間関係を表す。Gradle module の物理構成は [module-map.md](module-map.md)、table access ownership は [persistence.md](persistence.md) を参照する。

Gradle の `feature/<name>` は ownership / build boundary であり、Bounded Context や Aggregate と 1 対 1 で対応するとは限らない。

## Content around contexts

```text
              +----------------------+
              | RSS context          |
              | Feed / FeedFolder    |
              +----------+-----------+
                         |
                         | content identity / metadata
                         v
                  +------------------+
                  | Content context  |
                  | ContentItem      |
                  | (current Article)|
                  +--------+---------+
                           |
             ContentItemId |
          +----------------+-------------------+
          |                |                   |
          v                v                   v
+----------------+ +----------------+ +------------------+
| Curation       | | Summary        | | Knowledge        |
| Bookmark       | | summaries      | | wiki / sources   |
| Tag / Folder   | | task pipeline  | | generated state  |
| Read Later     | +-------+--------+ +------------------+
+-------+--------+         |
        |                  |
        +--------+---------+
                 |
                 v
          +--------------+
          | Audio        |
          | queue / TTS  |
          | media session|
          +--------------+

Podcast-owned RSS / Atom source URLs
              |
              v
      RSS / Atom content reader
              |
              v
      Podcast context -----------> Audio
      sources / programs
      episodes / snapshots
      consumed entry state
      generated scripts

+----------------------+        +----------------------+
| Library context      |        | Video context        |
| books / SMB settings |------->| catalog / playback   |
+----------------------+  SMB   | Web / subscriptions  |
                         access +----------+-----------+
                                            |
                                   provider adapter
                                            |
                                            v
                                  external video feeds

Presentation / delivery:
  Web / Widget / Integrated UI / Calendar
  -> Domain API または named read-only Query API の consumer
  -> durable Domain table は所有しない
```

## Context responsibilities

### Content

現在の主要な実装 module は `:feature:article`。Domain 上は RSS の Article に限定されない `ContentItem` に近い。

所有する概念:

- content identity
- URL / title / source metadata
- published / fetched state
- reading state
- content classification override

Bookmark の保存状態は所有しない。`Article` -> `ContentItem` の rename は ubiquitous language がさらに安定した後に判断する。

### Curation

現在の主要な実装 module は `:feature:bookmark`。

所有する概念:

- `bookmarks(article_id, saved_at)`
- Tag / Folder
- Read Later membership

Bookmark は ContentItemId を参照する。`savedAt` の正規 persistence は Curation-owned `bookmarks` table である。legacy `articles.saved_at` は現行 schema に存在せず、runtime state としても利用しない。

Bookmark から Web Library への移動は Curation-owned `MoveBookmarkToLibraryUseCase` が所有する。Bookmark domain は Library domain の narrow `WebLibraryAdder` capability だけに一方向依存し、移動先の作成成功後に Bookmark を解除する。Library から Bookmark への逆方向移動は提供しない。

### Source contexts: RSS

Content の上流 Source Context として扱う。各 Source 固有の subscription、synchronization / fetch state、authentication、external API / site semantics、source-specific metadata は各 Context が所有する。

RSS から Content への ingestion は Content-owned `ContentSourceGateway` を利用し、RSS data は Content table を直接更新しない。

RSSの記事推薦ポリシーもRSS Contextが所有する。手動の除外条件、優先・除外参考から同時更新する両方向の学習条件、明示選択した実行provider、条件revision、記事IDごとの推薦評価、未処理の正負feedbackと学習済み参考記事をRSS-owned durable stateとして保持する。推薦評価はContentのreading stateやCurationの保存状態ではなく、現在のRSS推薦・除外条件と実行providerから導出されるprojectionである。

推薦判定と優先・除外参考からの同時条件学習はprovider-neutral `BackgroundAiStructuredTextInference` を利用し、RSS policyでLOCAL / CLOUDを明示選択する。既定はLOCALで自動fallbackしない。scoringにはContentから得られる記事タイトルだけを入力し、CLOUD選択時もURL、feed本文、リンク先本文、保存済み要約は送信しない。数値化できない情報不足と推論/tool検証失敗を10へ混在させず、数値スコアとは別のunscored reasonとして保持する。「除外参考」操作による既読化はRSS tableを直接更新せず、Content-owned `ArticleRepository` capabilityを通す。RSSの「あとで読む」追加がCuration-owned `BookmarkRepository` 経由で成功した場合は、RSS UIまたはRSS未読ウィジェットがRSS-owned優先参考feedbackを登録する。ウィジェットの通知はapplication compositionから注入し、Curation自身はRSSの学習状態へ依存しない。

RSS更新完了時は、現在revisionで評価が必要な未読記事をRSS-owned transient queueへ記事単位で追加する。RSS-owned Workerがこのqueueを順次claimする。LOCALではrecommendation engineが各structured inferenceごとに共通ローカルAI実行ゲートのpermitを取得・返却し、Workerは同じpermitを二重取得しない。CLOUDではnetwork constraintとcloud background pauseを利用する。共通AIタスク一覧はRSS Domainのreader / scheduler contractを通じてtaskと現在providerを投影するだけで、RSS tableやtask lifecycleを所有しない。

RSS は通常の RSS / Atom discovery に加え、RSS を公開していない Web ページから synthetic feed を生成する取得方法も所有する。user-defined Web scraping rule は `rss_web_scraping_rules` に URL glob pattern、Promise ベースの JavaScript function、timeout を保存し、RSS-owned `FeedRepository` 経由で管理・実行する。Library の custom metadata extractor と execution pattern は似ているが、RSS から Library Context の repository/client へ依存せず、それぞれの source semantics と durable state を各 Context 内に閉じる。

組み込みの site-specific synthetic feed client は ADR-0184 で廃止済みであり、feed 取得は一致する user-defined rule を優先し、該当 rule がなければ通常の RSS / Atom discovery / fetch へ進む。特定 host を根拠に新規 feed を暗黙に `COMIC` へ分類する処理も持たず、必要な分類は feed / folder の設定で明示する。

動画チャンネル購読は Content の上流 Source Context として独立所有せず、ADR-0242 により Video Context の provider adapter として扱う。subscription / unread / refresh の durable lifecycle は Video が所有する。

### Summary

Content を入力として generated summary と task lifecycle / priority の Summary 側規則を所有する。

- Article metadata は `ArticleRepository` から取得する。
- Read Later priority / Bookmark retry は `BookmarkContentQuery` を利用する。
- Curation tag/folder 更新は `BookmarkEnrichmentRepository` を利用する。
- Summary data は Content / Curation table を直接参照しない。

### Audio

現在の主要な実装 module は `:feature:audio:{domain,data,ui}`。保存済み要約を端末内TTSで音声化し、Media3のmedia sessionとして連続再生する。

- 再生キュー、再生操作、TTS音声cache、media session接続を所有する。
- 保存済み要約は `SummaryReader`、未生成要約の要求は `SummaryRequester` を利用し、Summary tableを直接参照しない。
- RSS Read Later presentationが開始時点の表示順とtitle/source metadataを `AudioQueueItem` として渡す。AudioはCuration tableやContent tableを直接readしない。
- Podcast は生成済み原稿を `AudioQueueItem` として渡し、Audio は Podcast table を直接readしない。
- 再生開始、完了、skip、停止によってContentのreading stateやCurationのRead Later membershipを変更しない。
- queue、position、playback speed、生成音声をdurable user stateとして所有しない。音声ファイルは再生成可能なapp cacheとする。
- cloud TTSやAudio固有の外部通信を追加しない。

### Podcast

現在の主要な実装 module は `:feature:podcast:{domain,data,ui}`。Podcast はRSS / Atom URLを持つPodcast専用source、複数sourceを束ねる番組、生成単位のエピソード、生成に利用したentryスナップショット、生成原稿、番組別のentry消費履歴と除外済みentry identity、番組の自然文除外条件、定刻生成設定を所有する。

- Podcast sourceはRSS readerの購読とは別のdurable stateであり、RSS購読の追加・削除・既読化と同期しない。同じPodcast sourceは複数番組から再利用できる。
- RSS ContextからはURLを入力にfeed-carried title / bodyを返す `RssFeedContentReader` capabilityだけを利用する。`FeedRepository`、RSS-owned table、Content Contextの `ArticleRepository` にはruntimeで依存しない。
- Podcast生成候補はRSS readerのread / unread stateではなく、選択したPodcast sourceから現在取得でき、かつ対象番組で生成済みでも除外済みでもないentryで決まる。番組の除外条件がある場合は同じ生成providerの構造化推論で候補を判定し、失敗時は全候補を残す。
- Podcastへ保存するentry identityはPodcast source IDとfeed entry identityから作り、Content-owned article IDを利用しない。生成や再生によってContentのreading stateを変更しない。
- 番組ごとの消費・除外履歴で処理済みentryを除いた後、除外条件を適用する。直近48時間に作成された同番組のアーカイブ済みepisodeと同一の既報ニュースを除き、残った候補を同一ニュースへクラスタリングする（比較失敗時は候補を維持）。そのnews clusterを `maxArticlesPerEpisode` ごとに分割し、記事・clusterスナップショットとしてまとめて予約する。最初のエピソードを `GENERATING`、上限を超えた後続エピソードを `QUEUED` として保持する。
- 除外判定とクラスタリング後、原稿生成AI推論前にエピソード、記事スナップショット、consumed stateをatomicに予約する。次回生成は既存の `GENERATING`、次に最古の `QUEUED` を新しいfeed取得より優先する。中断時は `GENERATING` のまま保持し、次回生成で同じスナップショットから再開する。利用者が既存episodeを明示的に作り直す場合はfeedを再取得せず、現在保存されている記事へ現在の除外条件を再適用して再クラスタリングし、同じepisode IDのsnapshotを置き換える。
- 原稿生成先は番組設定に従ってlocal / cloud inference capabilityを選ぶ。自動fallbackを行わず、外部ページや一般知識を入力へ追加しない。選択modelのprompt/input上限へ収まるよう入力を制限する。local推論は共通AI実行ゲートを利用し、定刻生成はprovider別のbackground pauseを尊重する。
- 定刻実行はPodcast-owned scheduler adapterが次回ローカル日時を再計算するone-shot workを担当する。`:app:composition` はapplication起動時とdurable persistence置換後のschedule reconciliation、WorkerFactory wiringだけを行う。
- 生成済み原稿の再生はAudioの `AudioPlaybackController` を利用する。PodcastはTTS、media session、音声cacheを共同所有しない。

### Knowledge

Content / Curation を資料として参照し、Knowledge page、source relationship、generated / edited state、Knowledge 固有 background build lifecycle を所有する。

### Health

現在の主要な実装 module は `:feature:health:{domain,data,ui}`。Health Connect を外部データソースとして、歩数・運動・心拍・睡眠・体重の read-only overview と、体脂肪率・栄養情報の read-only 履歴を提供する。

Health Connect の Record 型と permission API は Health Data/UI の platform boundary に閉じ、Health Domain は `HealthOverview`、`BodyFatMeasurement`、availability など read model のみを扱う。運動履歴の raw `ExerciseSessionRecord` は、Data 層で完全一致を除去したうえで、提供元が異なり時間帯と長さが強く重なる record を同一の実運動候補として近似重複除去する。詳細付き session に `ExerciseSegment` がある場合は、別提供元の segment なし standalone session が各 segment と強く一致するケースも同一候補として統合する。合計運動時間は raw 一覧の単純加算ではなく `ExerciseSessionRecord.EXERCISE_DURATION_TOTAL` の Aggregate API を利用し、Health Connect の activity data 優先度・重複除去を尊重する。exercise type と data origin は判定のため Data 層内だけで利用し、Domain/UI へ公開しない。durable table は所有せず、Health Connect 由来データを Backup、AI task、外部 API へ流さない。例外として明示的に有効化された定期CSV出力をHealth-owned outbound adapterで行う。Health-owned端末ローカル設定に開始日・保存先URI・実行状態を保持し、Health-owned WorkerFactory / WorkManagerで固定名ファイルを更新する。設定はbackup対象外とし、Workout / Backup / AIへの依存を追加しない。

Health と Workout は別 Context とする。Workout はアプリ内でユーザーが記録する状態の source of truth であり、Health Connect への一方向 export は Workout-owned outbound adapter `HealthConnectWorkoutHistoryExporter` が担当する。Health Connect は Context ではなく複数 Context が目的別に利用できる external platform と捉える。Health Connect -> Workout の import / 同期や、Health Connect から読み取った運動の書き戻しは行わない。書き込み失敗や権限未付与でも Workout のローカル記録は維持する。

### Calendar

現在の主要な実装 module は `:feature:calendar:{domain,data,ui}`。Calendar は独自の durable event state を所有せず、日付軸の read-only projection として扱う。

- Android Calendar Provider の `CalendarContract.Instances` を端末カレンダー source として読む。
- Task は `TaskReader` 経由で期限を `DEADLINE` event へ投影する。
- Workout は `WorkoutReader` 経由で実績を `ACTIVITY` event へ投影する。
- Domain からは全 source を共通 `CalendarEvent` として扱い、`source` / `kind` / external source metadata で表示上の意味を保持する。
- Task / Workout の table や private storage は直接参照しない。

Calendar は Task / Workout の command owner ではなく、初期実装は読み取り専用とする。

### Library

現在の主要な実装 module は `:feature:library:{domain,data,ui}`。Library は複数の書籍source、SMB、Web を `LibraryBook` catalog の source として扱い、`library_items` と Library 固有の整理 metadata を所有する。

Web source は URL を identity とし、Library data layer がまず HTTP(S) ページの OGP / HTML metadata を取得する。通常は HTTPS ページで metadata が不足する場合だけ短命な WebView で JavaScript 実行後の DOM metadata を補完するが、Library-owned `WebLibraryMetadataExtractor` が requested URL に一致する場合は静的 metadata が揃っていても WebView を実行し、登録された Promise ベースの非同期関数の `title` / `thumbnailUrl` をサイト固有の override として利用する。custom extractor は専用 WebView profile の既存 security boundary 内でのみ動作し、native JavaScript bridge は公開しない。URL pattern と function code は `web_library_metadata_extractors` に保存する Library-owned durable user data である。

既存 Web 蔵書は `WebLibraryMutator.refreshWebBook` で明示的に再取得でき、手動再取得では rendered metadata を優先する。複数項目の再取得は WebView を同時起動せず直列に行う。Web 固有の追加だけを必要とする consumer には `WebLibraryAdder` を公開し、追加・再取得・削除が必要な Library 自身の consumer には `WebLibraryMutator` capability を公開する。extractor rule の管理は `WebLibraryMetadataExtractorRepository` capability として公開する。いずれも Bookmark / Curation の永続化には触れない。

Library は Bookmark への逆方向移動を所有せず、Bookmark の保存 capability に依存しない。Bookmark から Library への移動時も Library は `WebLibraryAdder` として移動先の作成だけを担当する。

Library は SMB server settings と credential の owner でもある。Video 等がSMB上のmedia fileを必要とする場合は、Library Domainのread-only `SmbMediaFileAccess` capabilityを利用する。server host、username、password、Keystore key等をconsumerへ公開せず、file listingとrandom-access readだけを境界の外へ出す。

### Video

現在の主要な実装 module は `:feature:video:{domain,data,ui}`。Video は SMB / Web / 購読型provider由来の動画を共通 `VideoItem` catalogへ投影し、Web extractor rule、provider lifecycle、視聴・保存状態を所有する。

- `video_items` にVideo catalog projectionを保存する。
- `video_playback_state` に再生位置、duration、最終再生日時、completed stateを保存する。
- `video_web_extractor_rules` にURL glob patternとPromiseベースのtitle / thumbnail / playback extractorを保存する。
- `video_providers` / `video_subscriptions` / `video_provider_items` にprovider設定、subscription、provider itemのpublish timeと未読状態を保存する。
- Web itemのdurable identityはpage URLとし、stream URLは保存しない。Web単発登録にsubscription / unread semanticsを持たせない。
- provider adapterは外部source固有のURL正規化・endpoint解決・response parsingを担当し、subscription / unread / refresh persistenceはVideoの共通lifecycleを利用する。
- provider itemは `VideoSource.SERVICE` として同じcatalogへ投影し、playback / saved stateを通常のVideo itemと共有する。
- SMB itemはLibraryの `SmbMediaFileAccess` を利用し、Library tableやcredential storeを直接所有しない。
- Media3 foreground playerを利用し、Audioのbackground `MediaSessionService`を共同所有・複製しない。
- Video再生によってContentのread state、Curationのmembership、Library book stateを書き換えない。

詳細は [video.md](video.md)、ADR-0237、ADR-0241、ADR-0242 を参照する。

### Other application contexts

Asset、Task、Workout、Mail、Chat 等は現在 Content/Curation Aggregate へ統合しない。

Workout の完了済み記録を Health Connect へ公開する処理は Workout Context 自身の outbound adapter とし、`WorkoutHistoryExporter` を domain port、`:feature:workout:data` の Health Connect implementation を adapter とする。Workout write permission は Workout UI から要求し、Health Context の read permission と混在させない。

AI Task Queue、Backup、Settings は主に supporting/application capability として扱い、他 Domain table の共同 owner にはしない。

## Cross-context operation classification

### Application Service / command port

複数 Aggregate / Context の command を1つの操作として orchestration する場合、各 owner の公開 Domain API / command port を利用し、foreign table を直接 write しない。依存方向と操作 owner が一意に定まる場合は、必ずしも `:app` の対称な Application Service に持ち上げず、owning feature が他 Context の narrow capability を利用してよい。

現在の例:

- Bookmark import: `ImportBookmarksUseCase`
- Curation -> Content: `BookmarkArticleGateway`
- RSS -> Content: `ContentSourceGateway`
- Bookmark -> Web Library: Bookmark-owned `MoveBookmarkToLibraryUseCase` が `WebLibraryAdder` と `BookmarkMutator` を順に呼ぶ

Workout -> Health Connect は別 Context の command orchestration ではなく、Workout-owned data を external platform へ publish する outbound adapter として ADR-0189 で再分類した。

### Domain Service

永続状態を所有せず、複数 Aggregate / Context の情報から Domain rule を解決する。

現在の例:

- Content Classification
- Content Retention Policy

Content retention では Curation の `BookmarkContentQuery.bookmarkedContentIds` と Summary の protection query を composition root で Content-owned `ContentRetentionProtectionQuery` へ適合・合成する。Curation の公開 API 自体は Content の retention policy に依存しない。

### Read Model / named Query

他 Context が owner state を必要とする場合、低レベル SQL ではなく目的を表す query contract を利用する。

現在の例:

- `ArticleRepository.findArticle(s)`
- `BookmarkContentQuery.bookmarkedContentIds`
- `BookmarkContentQuery.readLaterContentIds`
- `ContentClassificationSourceQuery`
- `ContentRetentionProtectionQuery`
- Calendar の `TaskReader` / `WorkoutReader` 合成 read model
- Audio の `SummaryReader` / `SummaryRequester` 利用
- Podcast の `RssFeedContentReader` によるURL-based feed content capability利用
- Video の Library-owned `SmbMediaFileAccess` 利用
- 統合未読表示の Video-owned `VideoProviderRepository` 利用

大量 read で owner API の合成が実測上問題になる場合だけ、read-only かつ purpose-specific な Named Projection を検討する。

## Current transition targets

ADR-0123 により、次の移行は完了した。

1. `articles.saved_at` の Curation-owned persistence への移行。
2. Bookmark read model の Content / RSS table 直接 read の owner API 化。
3. Summary の Read Later / Bookmark cross-context read の named query 化。
4. RSS ingestion の Content write の Content-owned command port 化。
5. これら runtime path に対する foreign-table allowlist の削除。

ADR-0242 により、既存の動画チャンネル購読はVideo-owned provider lifecycleへ移行した。ADR-0249 によりPodcast-owned durable stateを追加し、ADR-0250 によりPodcast feed sourceをRSS reader購読から分離した。現在のapplication database versionは43で、version 42を更新互換性baselineとする。version 42 -> 43 はRSS購読・Web取得ルールにnullableな個別自動取得間隔を追加する。version 41 -> 42 は旧再生成状態columnを除去し、version 40以下から到達するための過去migrationとそれらだけが必要とするforeign read例外はcurrent runtimeから退役済みである。

`Article` -> `ContentItem` rename / module restructuring は ubiquitous language が安定した後に再評価する。

## Sources

- [ADR-0106](../adr/0106-domain-context-aggregate-and-persistence-ownership.md)
- [ADR-0117](../adr/0117-cross-context-persistence-boundary-phase1.md)
- [ADR-0119](../adr/0119-content-classification-retention-and-table-ownership-enforcement.md)
- [ADR-0120](../adr/0120-bookmark-application-service-and-framework-provider-boundary.md)
- [ADR-0123](../adr/0123-content-curation-persistence-phase2.md)
- [ADR-0127](../adr/0127-health-connect-read-only.md)
- [ADR-0128](../adr/0128-calendar-read-model-and-android-calendar-provider.md)
- [ADR-0131](../adr/0131-workout-health-connect-export.md)
- [ADR-0132](../adr/0132-health-connect-exercise-session-deduplication.md)
- [ADR-0138](../adr/0138-database-v27-compatibility-baseline.md)
- [ADR-0143](../adr/0143-web-library-source-and-bookmark-transfer.md)
- [ADR-0154](../adr/0154-web-library-rendered-metadata-fallback.md)
- [ADR-0173](../adr/0173-web-library-custom-metadata-extractors.md)
- [ADR-0180](../adr/0180-rss-custom-web-scraping-rules.md)
- [ADR-0184](../adr/0184-remove-site-specific-manga-rss-clients.md)
- [ADR-0186](../adr/0186-bookmark-to-library-one-way-ownership.md)
- [ADR-0189](../adr/0189-workout-owned-health-connect-export-adapter.md)
- [ADR-0235](../adr/0235-summary-audio-playback.md)
- [ADR-0237](../adr/0237-video-library-and-web-extraction.md)
- [ADR-0239](../adr/0239-shared-smb-connection-profiles-and-feature-locations.md)
- [ADR-0240](../adr/0240-video-saved-items-and-folders.md)
- [ADR-0241](../adr/0241-video-web-stream-cookie-opt-in.md)
- [ADR-0242](../adr/0242-video-subscription-providers.md)
- [ADR-0249](../adr/0249-news-podcast-context.md)
- [ADR-0250](../adr/0250-podcast-owned-feed-sources.md)
