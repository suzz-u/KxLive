# KxLive — PENTAX K-x / Canon EOS Kiss Digital X USB テザーモニター (Android)

PENTAX K-x または Canon EOS Kiss Digital X (EOS 400D / Digital Rebel XTi) を USB で Android 端末につなぎ、
撮影した写真をすぐに大きな画面で確認するためのアプリです。
スマホ／タブレットを外部モニターのように使えます（画面いっぱい表示、ピンチズーム、常時点灯）。

どちらのカメラも USB 経由のライブビューには対応していないため、シャッターを切った直後の写真を取り込んで表示します。
カメラ本体のシャッターを切った場合も自動で取り込みます。
取り込んだ写真は端末の `Pictures/KxLive` に JPEG で保存されます。

## 対応カメラ

- PENTAX K-x（カメラの [USB接続] を **MSC** に設定）
- Canon EOS Kiss Digital X / EOS 400D / Digital Rebel XTi（カメラの [通信設定] を **PC接続** に設定）

## 必要なもの

- 上記カメラと USB ケーブル
- **USB OTG アダプター**
- Android 8.0 以上の USB ホスト対応端末
- カメラの電池（USB 接続中もカメラの電源は ON にしておきます）

## インストール / アップデート

GitHub の [Releases (latest)](https://github.com/suzz-u/KxLive/releases/tag/latest) から `app-debug.apk` をダウンロードしてインストールします。
アプリ内の「アップデートを確認」（接続画面の下部、またはモニター画面のメニュー）からも GitHub Releases の最新ビルドを
ダウンロードして更新できます（端末によって「提供元不明のアプリ」の許可が必要です）。

## 使い方

1. カメラの USB 接続設定を合わせる（K-x: MSC / Kiss Digital X: PC接続）。
2. USB OTG アダプターでカメラと端末をつなぐ。
3. アプリを開き、表示されたカメラの「接続」を押して USB アクセスを許可する。
4. モニター画面で、アプリのシャッターまたはカメラ本体のシャッターを切ると、写真が大きく表示される。
5. 画面をタップで HUD 表示切替、ピンチ／ダブルタップでズーム。
6. 右上メニューから「ログを表示」「アップデート」「切断する」。

## しくみ

- PENTAX K-x: MSC モードの USB マスストレージ (Bulk-Only Transport) 越しに、ベンダ独自の SCSI コマンド (`0xF0 ...`) で制御します。
- Canon EOS: Still Image クラス (PTP) の bulk エンドポイントに PTP コンテナを直接送り、Canon EOS 拡張のリモートレリーズと
  イベント (ObjectAdded / ObjectTransfer) で新しい写真を取り込みます。
- root 不要。Android の `UsbManager` + `bulkTransfer` だけで通信します。
- プロトコル実装は [pkTriggerCord](https://github.com/asalamon74/pktriggercord) と
  [libgphoto2](https://github.com/gphoto/libgphoto2) の実装を Kotlin に移植したものです。
- アプリ内アップデートは GitHub Releases API で最新ビルドを確認し、APK をダウンロードしてインストーラーを開きます。

## ビルド (GitHub Actions)

`main` に push すると `.github/workflows/android.yml` がデバッグ APK をビルドし、
GitHub の Releases（タグ `latest`）に `app-debug.apk` を添付します。
デバッグ署名のキーストアは GitHub Actions のキャッシュに保存して使い回しています（キャッシュが消えると再インストールが必要になる場合があります）。

## 既知の制限

- K-x / Kiss Digital X とも USB 経由のライブビューは未対応（撮影後の即時プレビューになります）。
- カメラの画質が RAW / RAW+ の場合、K-x は JPEG バッファを取得できないことがあります。Canon は RAW ファイルをスキップします。JPEG 設定を推奨します。
- K-x はテザー中に撮った写真がカメラの SD カードには保存されず、端末側 (`Pictures/KxLive`) に保存されます。
- 本アプリは PENTAX K-x と Canon EOS Kiss Digital X を対象にしています（他の機種は未確認です）。
