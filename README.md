# Cam Tether — USB カメラテザーモニター (Android)

USB でつないだデジタルカメラの写真を、Android 端末ですぐに大きな画面で確認するためのアプリです。
スマホ／タブレットを外部モニターのように使えます（画面いっぱい表示、ピンチズーム、常時点灯、写真の詳細表示）。
電池残量も画面上部に表示します（PENTAX は電圧から推定、PTP カメラはカメラが返す残量）。

多くのカメラは USB 経由のライブビューに対応していないため、シャッターを切った直後の写真を取り込んで表示します。
カメラ本体のシャッターを切った場合も自動で取り込みます。
取り込んだ写真は端末の `Pictures/KxLive` に JPEG で保存されます。

## 対応カメラ

### PENTAX DSLR（USB マスストレージ / SCSI モード、カメラの [USB接続] を「MSC」に）
[pkTriggerCord](https://github.com/asalamon74/pktriggercord) が対応している機種のうち、ステータス取得に対応するもの:
K-x / K-7 / K-5 / K-5II / K-5IIs / K-r / K-3 / K-3II / K-3III / K-1 / K-1 II / K-70 / KP / K-30 / K-50 / K-500 / K-01 /
K-m / K-2000 / K200D / K10D / K20D / GX10 / GX20 / K-S1 / K-S2 / *ist DS

### PTP カメラ（カメラの USB 接続を「PC接続」または「PTP」に）
- Canon EOS（EOS Kiss Digital X / EOS 400D / Digital Rebel XTi など EOS リモートレリーズ対応機）
- Canon PowerShot、Nikon、Sony、FUJIFILM、Olympus / OM SYSTEM、LUMIX など PTP 対応カメラ
- 汎用 PTP モードでは、カメラのストレージに新しく増えた JPEG を自動で取り込みます。
  リモートシャッターは標準 InitiateCapture や各社コマンド（Canon PowerShot / Nikon / Sony / Panasonic / Olympus OMD）を順に試します。
  機種によってはリモートシャッターが使えず、カメラ本体のシャッター撮影のみ自動取り込みになります。

## 必要なもの

- 上記カメラと USB ケーブル
- **USB OTG アダプター**
- Android 8.0 以上の USB ホスト対応端末
- カメラの電池（USB 接続中もカメラの電源は ON にしておきます）

## インストール / アップデート

GitHub の [Releases (latest)](https://github.com/suzz-u/KxLive/releases/tag/latest) から `app-debug.apk` をダウンロードしてインストールします。
アプリ内の「再確認する」（接続画面の上部、またはモニター画面のメニュー）からも GitHub Releases の最新ビルドを
ダウンロードして更新できます（端末によって「提供元不明のアプリ」の許可が必要です）。

APK はリポジトリ内の固定の署名キー `signing/kxlive.keystore` で署名しています（パスワードはビルド設定内、公開）。
以前のビルドからインストールしている場合は署名が異なるため、一度アンインストールしてから入れてください
（`Pictures/KxLive` の写真は残ります）。それ以降のアップデートは上書きインストールできます。

## 使い方

1. カメラの USB 接続設定を合わせる（PENTAX: MSC / その他: PC接続・PTP）。
2. USB OTG アダプターでカメラと端末をつなぐ。
3. アプリを開き、表示されたカメラの「接続」を押して USB アクセスを許可する。
4. モニター画面で、アプリのシャッターまたはカメラ本体のシャッターを切ると、写真が大きく表示される。
5. 画面をタップで HUD の表示切替、ピンチ／ダブルタップ／ボタンでズーム。上部のグリッドボタンで三分割グリッドを表示。
   横画面では操作ボタンが右側にまとまります。
6. 写真を表示した状態で「詳細」（上部の ⓘ ボタン、ドックの「詳細」、またはメニュー）を押すと、
   撮影日時・シャッタースピード・絞り・ISO・露出補正・明るさ・焦点距離・解像度などを確認できます。
7. 上部の電池表示をタップすると、残量（％）と電圧の詳細が出ます。
8. 上部のスライダーアイコン（またはメニューの「露出設定」）から、露出モード（AUTO / P / Sv / Tv / Av / TAv / M / B / X）、
   シャッタースピード、絞り、ISO、ホワイトバランスを変更できます。PENTAX の 0x18 コマンドでカメラに反映し、
   変更後はステータスを読み直して HUD の表示を更新します。
9. 右上メニューから「露出設定」「写真の詳細」「グリッドを表示」「ログを表示」「更新を再確認」「切断する」。

## しくみ

- PENTAX: MSC モードの USB マスストレージ (Bulk-Only Transport) 越しに、ベンダ独自の SCSI コマンド (`0xF0 ...`) で制御します。
- PTP カメラ: Still Image クラス (PTP) の bulk エンドポイントに PTP コンテナを直接送ります。
  Canon EOS は EOS 拡張のリモートレリーズとイベントで取り込み、その他のカメラはストレージのファイル一覧を
  ポーリングして新しい写真を取り込みます。
- root 不要。Android の `UsbManager` + `bulkTransfer` だけで通信します。
- プロトコル実装は [pkTriggerCord](https://github.com/asalamon74/pktriggercord) と
  [libgphoto2](https://github.com/gphoto/libgphoto2) の実装を Kotlin に移植したものです。
- アプリ内アップデートは GitHub Releases API で最新ビルドを確認し、APK をダウンロードしてインストーラーを開きます。

## ビルド (GitHub Actions)

`main` に push すると `.github/workflows/android.yml` がデバッグ APK をビルドし、
GitHub の Releases（タグ `latest`）に `app-debug.apk` を添付します。
固定の署名キーストア（`signing/kxlive.keystore`）が無い場合は、ワークフローが一度だけ自動生成してリポジトリにコミットします。

## 既知の制限

- カメラの画質が RAW / RAW+ の場合、K-x は JPEG バッファを取得できないことがあります。PTP カメラは RAW ファイルをスキップします。JPEG 設定を推奨します。
- PENTAX は電池残量そのものを返さないため、％表示は電圧からの推定値です（電圧もあわせて確認できます）。
- 写真の詳細は JPEG の EXIF 情報から作ります。カメラが EXIF を記録していない場合は一部の項目が出ません。
- PENTAX のテザー中に撮った写真はカメラの SD カードには保存されず、端末側 (`Pictures/KxLive`) に保存されます。
- 露出設定の変更は PENTAX（0x18 コマンド対応機種）のみです。カメラ本体のモードダイヤルや自動設定が優先される場合があります。
- PTP カメラの対応は機種ごとのクセがあり、すべての機種での動作を確認したわけではありません。うまくいかない場合はアプリのログを確認してください。
- 本アプリは上記の対応カメラを対象にしています（それ以外の機種は未確認です）。
