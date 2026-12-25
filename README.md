# KxLive — PENTAX K-x USB テザーモニター (Android)

PENTAX K-x を USB で Android 端末につなぎ、撮影した写真をすぐに大きな画面で確認するためのアプリです。
スマホ／タブレットを外部モニターのように使えます（画面いっぱい表示、ピンチズーム、常時点灯）。

K-x は USB 経由のライブビューには対応していないため、シャッターを切った直後の写真をカメラの内蔵バッファから読み出して表示します。
カメラ本体のシャッターを切った場合も、バッファに溜まった写真を自動で取り込みます。
取り込んだ写真は端末の `Pictures/KxLive` に JPEG で保存されます。

## 必要なもの

- PENTAX K-x（[USB接続] を **MSC** に設定）
- USB ケーブル（K-x 付属の I-USB7 など）＋ **USB OTG アダプター**
- Android 8.0 以上の USB ホスト対応端末
- カメラの電池（USB 接続中もカメラの電源は ON にしておきます）

> K-x の MENU →「USB接続」を「MSC」に変更してください。「PTP」のままだとアプリから見えません。

## ビルド (GitHub Actions)

`main` に push すると `.github/workflows/android.yml` がデバッグ APK をビルドします。

- かんたんな方法: GitHub の **Releases** ページ（タグ `latest`）から `app-debug.apk` を直接ダウンロードして端末にインストール。
- または Actions タブ → 実行 → Artifacts から `KxLive-debug-apk` をダウンロードし、展開した `app-debug.apk` をインストール。

## 使い方

1. カメラの [USB接続] を MSC にする。
2. USB OTG アダプターでカメラと端末をつなぐ。
3. アプリを開き、表示された PENTAX デバイスの「接続」を押し、USB アクセスを許可する。
4. モニター画面で、アプリのシャッターまたはカメラ本体のシャッターを切ると、写真が大きく表示される。
5. 画面をタップで HUD 表示切替、ピンチ／ダブルタップでズーム。
6. 右上メニューから「ログを表示」「切断する」。

## しくみ

- PENTAX のカメラは MSC モードで USB マスストレージ (Bulk-Only Transport) として見え、ベンダ独自の SCSI コマンド (`0xF0 ...`) で制御できます。
- 本アプリは root 不要で、Android の `UsbManager` + `bulkTransfer` で SCSI コマンドを直接送ります。
- プロトコル実装は [pkTriggerCord](https://github.com/asalamon74/pktriggercord)（LGPL）の K-x 用実装を Kotlin に移植したものです。
- カメラのバッファから JPEG を読み出し、読み出し後にバッファを削除します。撮影中は画面を消灯しません。

## 既知の制限

- K-x の USB 経由ライブビューは未対応（撮影後の即時プレビューになります）。
- カメラの画質が RAW / RAW+ の場合、JPEG バッファを取得できないことがあります。JPEG 設定を推奨します。
- テザー中に撮った写真はカメラの SD カードには保存されず、端末側 (`Pictures/KxLive`) に保存されます。
- 本アプリは PENTAX K-x 専用です（他の Pentax 機種のステータス配置には未対応）。
