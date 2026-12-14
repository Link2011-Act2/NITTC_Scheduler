# Legacy ビルド

通常版と同じ端末で過去の UI と動作を比較するためのビルドです。対象バージョンのソースに Legacy 対応が必要です。未対応のタグを使う場合は、独立した worktree に変更を適用してください。

## ビルド方法

プロジェクト直下で次のいずれかを実行します。

```powershell
# ローカルで試す場合（デバッグ署名付き）
.\gradlew.bat -Plegacy=true :app:assembleDebug

# 保存版を作る場合（Release 構成、署名は別途）
.\gradlew.bat -Plegacy=true :app:assembleRelease
```

出力先は通常版と同じ `app/build/outputs/apk/debug/` または `app/build/outputs/apk/release/` です。次のビルド前に保存してください。通常版に戻すには `-Plegacy=true` を外します。

Release APK は Android SDK の Build Tools で署名します。次は PowerShell でローカルのデバッグ鍵を使う例です。`apksigner` と `aapt` に PATH を通し、パスワードは入力を求められたときに指定します。

```powershell
$apk = "NITTC-Scheduler-v1.1.1-Legacy.apk" # 対象のバージョンに合わせて変更
apksigner sign --ks "$HOME\.android\debug.keystore" --ks-key-alias androiddebugkey --out $apk app/build/outputs/apk/release/app-release-unsigned.apk
apksigner verify --verbose $apk
aapt dump badging $apk | Select-String "^package:|^application-label:"
```

## 比較時の注意

- インストール前に ID が `jp.linkserver.nittcsc.legacy`、名前が `NITTC Scheduler Legacy` であることを確認します。Legacy 版同士は同じ ID を使います。
- バージョン番号とアイコンは元のままです。DB・設定・ファイルは通常版と別です。データは対象バージョンの JSON バックアップから復元できます。
- `BuildConfig.LEGACY` が有効なときは、アプリ更新、通知、自動同期・常時待ち受け、端末カレンダーへの自動反映を停止します。通常版の予定を保護するため、カレンダーの一括削除も表示しません。
