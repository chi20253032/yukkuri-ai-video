# 新パートの移植手順

Web 版の新しいパート（例: PART 7）が届いたら、展開したソースを指定してこれを実行します（MinecraftUltimate/ で実行）。

    tools/port/port.sh 7 /path/to/MinecraftUltimate-Web-src [/path/to/前回のWebソース]

自動でやること:
1. 素材の変換: ワールド、別次元、字幕、BGM と効果音、テクスチャ、Web 版の動きの記録（tools/bake/import_part.sh）
2. 移植レポートを作る: `build/port_p7/REPORT.md`
   - 新しいブロック、効果音と BGM（収録済みかどうか）、タイムライン
   - director.js の関数ごとに、ネイティブに同名の関数があるか
   - 前回の Web ソースを渡すと、エンジンの JS の変更点を関数ごとに差分で表示
3. アプリへの登録: Parts.kt（パート一覧）、Catalog.kt（ライブラリ）、Blocks.kt（新ブロックの番号）
4. `Part7.kt` のひな形: JS の関数ごとに中身が TODO の関数を作り、元の JS をコメントで横に置く

手作業: Part7.kt の TODO を埋める → もう一度 port.sh を実行すると、ビルドと Web 版との動きの比較（trace_cmp.py）まで進みます。
ずれがあると、最初にずれた時刻を表示し、その前後を細かく見るコマンドも出します。

パート数は Parts.LAST とアセットの p*.meta.json から自動で決まります（ライブラリの表示、CI の全パート確認、リリース前のテストも追従）。
