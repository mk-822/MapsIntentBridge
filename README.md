# Maps Intent Bridge

Google マップの「経路」の共有メニューから起動し、共有リンクの経路候補を GPX に変換して対応アプリで開く Android アプリです。

Android 6.0（API 23）以降が対象です。経路の取得と背景地図の表示にはインターネット接続が必要です。

## 使い方

1. Google マップで出発地と目的地を指定します。自転車で走る場合は自転車モードを選びます。
2. 経路画面の「共有」から **Maps Intent Bridge** を選びます。
3. ①②③の候補を選び、下の地図で線形を確認します。「GPX にして開く」を押します。
4. Android の選択画面から GPX を開くアプリを選びます。

ファイルとして保存する場合は、経路を選んで「① を GPX ファイルに保存」のような番号付きのボタンを押し、Android の保存画面で保存先を指定します。

## 受信できるインテント

- `ACTION_SEND` は `text/plain`、`text/html`、`text/uri-list` に対応します。`EXTRA_TEXT`、データ URI、`ClipData` の各項目（ウェブ URI、テキスト、HTML）、`EXTRA_HTML_TEXT` の順にリンクを探します。
- `ACTION_VIEW` は `https://maps.app.goo.gl/` の短縮リンクと Google の `/maps/dir` 経路リンクに対応します。Android の設定によってはブラウザや Google マップで直接開きます。

複数のリンクがある場合は、許可されたホストの最初のリンクを使用します。短縮リンクの展開先が場所や店舗のページの場合、GPX は作成できません。

## 経路と地図

共有 Intent の短縮リンクを解決し、Google マップのウェブプレビューが返す候補の座標列を使用します。共有時に選択していた候補を確実に特定できないため、複数候補から選択します。ウェブ側の再計算によって候補や距離が変わる場合があります。ウェブプレビューは公開 API ではないため、応答形式が変わると取得できなくなる可能性があります。

### Google マップから取得できない場合

プレビューが未対応のバイナリ形式だった場合など、共有リンクの展開後に経路取得に失敗すると、全地点の座標を読み取れた場合に限り「OSRM で再計算」が表示されます。自転車か自動車を選ぶと、出発地・経由地・目的地の座標を順番に [OSRM の公開サーバー](https://routing.openstreetmap.de/) に送ります。共有リンク自体は OSRM に送りません。公開サーバーの稼働状況によっては取得できないことがあります。

OpenStreetMap の道路網を使って新しく計算するため、Google マップで選んだ道や高速道路などの回避設定は引き継がれません。地図で経路を確認してから GPX を開くか保存してください。

座標を含む経路 URL（2〜25 地点）に対応します。地名だけで座標がない地点、現在地が未確定のリンクなどは再計算できません。

背景地図は [OpenStreetMap](https://www.openstreetmap.org/copyright) です。表示範囲の地図画像を OpenStreetMap から取得します。背景画像が取得できないときも経路の線は表示します。

GPX 1.1 のトラックをアプリの一時領域に作成します。MIME タイプは `application/gpx+xml` です。選択したアプリには、読み取り権限付きの `content://` URI を `ACTION_VIEW` で渡します。対応アプリが見つからない場合も、GPX はファイルに保存できます。

## ビルド

JDK 17 と Android SDK Platform 35 を用意してください。Android Studio でプロジェクトを開くか、`ANDROID_HOME` または `local.properties` の `sdk.dir` で SDK を指定して、リポジトリ直下で Gradle Wrapper を実行します。

```powershell
.\gradlew.bat assembleDebug lintDebug
```

macOS・Linux では `./gradlew testDebugUnitTest assembleDebug lintDebug` を実行します。

USB デバッグが有効な端末へインストールするには、Android SDK Platform-Tools の `adb` を使います。

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

- [Google マップの経路共有](https://support.google.com/maps/answer/7101463?co=GENIE.Platform%3DAndroid&hl=ja)
