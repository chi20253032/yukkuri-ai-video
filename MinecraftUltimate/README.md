# Minecraft Ultimate 実況 — Android（スマホ・Android TV）

Kotlin + Jetpack Compose のアプリです。

- ライブラリ画面と再生画面の操作部分（再生・シーク・チャプター・音/声/字幕の切替・戻る）は、Compose で書いたネイティブ UI です。
- 3D の映像は Kotlin で書いた独自エンジン（`engine/`、OpenGL ES 3.0）で描画します。WebView は使いません。
- ワールドや音声は `tools/bake/` のスクリプトで元の HTML 版（`tools/web/`）から書き出し、`app/src/main/assets/native/` に同梱しています。
- BGM集もネイティブ画面（`BgmScreen.kt`）で再生します。ナレーションは Android の TextToSpeech（日本語）です。

## 開き方
1. Android Studio（Ladybug 以降）で、このフォルダを「Open」で開きます。
2. Gradle の同期が終わったら、スマホまたは Android TV（エミュレータ可）を選んで ▶ Run を押します。
   - Gradle wrapper の jar は入っていません。Android Studio が自動で用意します。コマンドラインでビルドする場合は、先に `gradle wrapper` を実行してください。
3. Android TV では、ホームの「アプリ」にバナー付きで表示されます。

## 操作
| 場所 | スマホ | テレビのリモコン |
|---|---|---|
| ライブラリ | タップ | 十字キーで選ぶ → 決定 |
| 再生中 | 画面タップで操作バーの表示/非表示 | 決定＝再生/一時停止、左右＝10秒戻す/送る、上下＝操作バーを出す |
| 共通 | 戻る＝ライブラリへ | 戻る／メディアキー（再生・早送り・巻き戻し・次/前） |

操作バーは、再生中に4秒触らないと自動で隠れます。テレビでは同じレイアウトを約1.35倍で描画します（10フィートUI）。画質は落としません。

## 構成
- `MainActivity.kt` … TV 判定、画面の切り替え
- `LibraryScreen.kt` … エピソード一覧、BGM、PART 6 予告
- `PlayerScreen.kt` … WebView、ネイティブ操作バー、チャプター一覧、リモコン操作
- `PlayerBridge.kt` … ページの再生状態の読み取りと操作
- `NativeTts.kt` … ナレーション用の音声合成ブリッジ
