# Depth Studio Android — 開發與發佈流程（給 Claude 的工作守則）

使用者只會描述「想要的功能／修正」。從改程式到手機可安裝的 APK，其餘步驟都由 Claude 完成：

```
改程式 → commit/push 到工作分支 → GitHub Actions（ubuntu）測試＋編譯
       → 失敗：讀 log、修正、再 push（重複到成功）
       → 成功：自動建立 GitHub Release（DepthStudio.apk + DepthStudio.aab）
       → 回報 Release 連結；使用者在 Android 手機下載 APK 安裝
```

## 與 iOS 版的關係

- iOS 版（`rs963258741-alt/DepthStudio-iOS`）是**功能與介面規格的基準**。移植時照 iOS 的行為、文字、配色（`DepthStudioColors`）實作；兩邊的計算結果（距離插值、時間同步、FIT/UDDF 解析）必須一致。
- 對應關係：SwiftUI → Jetpack Compose；AVFoundation 輸出 → Media3 Transformer + OverlayEffect；Garmin FIT Obj‑C SDK → Garmin FIT Java SDK；PhotosPicker → Android Photo Picker；存相簿 → MediaStore。
- 移植順序：資料計算邏輯（含單元測試）→ 深度潛水模式 → 泳池平潛 V1。

## 專案結構

- 兩個 module：
  - `:core`（純 Kotlin，不需 Android SDK）：FIT（Garmin FIT Java SDK）／UDDF 解析、`DiveSessionSplitter`、`DiveSyncState`（Smart Sync）、`PoolTimeline`／`PoolFormat`、`FrameMotion`（泳池 AI 速率的影格比對）、`ExportNaming`、`ExportSizing`、HUD 設定與預設排版。單元測試在 `core/src/test`（含 iOS 的 Garmin 去識別化 fixture）。
  - `:app`（Compose）：`hud/`（HUD 繪製，預覽與輸出**共用同一套程式**）、`export/`（Media3 Transformer 輸出、`VideoInfo`、`PoolMotionAnalyzer`）、`ui/`（`DepthModeScreen`、`PoolModeScreen`、`DiveSyncPanel`、`HudStage`、共用元件）。
- Application ID：`com.bananaflow.depthstudio`；minSdk 26（Android 8.0）、targetSdk 36；只支援直式。
- 啟動流程：`MainActivity` → `DepthStudioApp`（啟動動畫 → `ModeSelectionScreen` → `DepthModeScreen`／`PoolModeScreen`）。返回鍵在模式畫面會詢問是否回到模式選擇。
- 說明文字：`HelpText(...)`（預設隱藏，「?」按鈕顯示），對應 iOS 的 `.helpText()`。
- 國家選項（1.7.1，同 iOS）：已移除「中華民國」與 `flag_roc` 圖檔；舊設定的 `roc` 由 `mergingDefaults` 改為中華台北。
- 數值＋單位＋標籤區塊（Android 1.8.x／iOS 1.8.0）：即時深度「DEPTH」、泳池累積距離「DISTANCE」，數值、單位「M」與標籤是同一區塊（`HudItems.labeled` 的 `unitLabel`），一起移動、縮放、旋轉。
- iOS 1.8.x 同步（Android 1.10.0）：02 資料來源「手錶數據／手動節點（無需手錶）」（`ManualNodes.kt`、`ManualNodesUi.kt`）、宣告深度與 Early Turn（`EarlyTurn.kt`，深度計 `GaugeGeometry`）、平均速率、深度計「左右鏡像」（`HUDSettings.gaugeMirrored`）、平滑速率與水溫單位、可拖曳的小／中／大預覽影像（`FloatingPreview.kt`）、輸出狀態＋取消＋重試儲存（`ExportJob.kt`、`ExportJobs.kt`）。iOS 的背景輸出（BGContinuedProcessingTask）沒有移植：Android 不用前景服務（避免 Play 的 FGS 宣告），輸出期間請留在 App 內。
- iOS 1.9.0（Android 1.11.0，2026-12-24 V2）：`core/HudResize.kt`（`DepthProfileBox`、`HUDResizeHandle`、`DepthProfileResize`、`DiveSurfacing`，與 iOS 同規則）；`HUDTransform.width／height`（只有 `profileBlock`，`withChartBox`）、`HUDSettings.hidesAfterSurfacing`（預設關，舊設定相容）。`HudStage` 的手柄、雙指縮放（只在主舞台）；`HudFrameDrawer.hiding` 讓輸出從出水那一格起不畫 HUD（依實際影格時間，不受 20 Hz HUD 量化影響）。測試 `V2BriefTest`、`V2IntegrationTest`（`[v2]`）。Compose 部分沒有 UI 測試，只靠 CI 編譯與 lint。
- iOS 1.9.3（Android 1.11.3，使用者要求）：Reels 安全區功能全部移除（1.11.0–1.11.2 的開關、框線、橘色外框），不要再加回來。舊設定的 `showsReelsSafeArea` 讀取時忽略。
- 與 iOS 的差異：字體顏色用色盤（Android 沒有系統調色盤）；泳池 AI 分析用區塊比對光流（`FrameMotion`），iOS 用 Apple Vision；輸出存到相簿的 Movies/DepthStudio。

## 本機檢查（不需 Android SDK）

容器連不到 Google Maven／dl.google.com，無法用 Gradle 編譯 `:app`。可以：
- `:core` 用 kotlinc 直接編譯並跑 JUnit（kotlinc 從 GitHub release 下載、相依 jar 從 Maven Central 下載）。
- `hud/`、`export/`（非 Compose、非 Media3 的檔案）可用 Robolectric 的 `android-all` jar 當 classpath 做型別檢查。
- Compose／Media3 的編譯錯誤只能靠 CI。

## 版本號

- 只在 `app/build.gradle.kts` 維護 `versionName`（例如 `0.1.0`）。每次交付使用者可見的變更就遞增。
- `versionCode` 由 CI 自動產生（`GITHUB_RUN_NUMBER + 100`，環境變數 `APP_BUILD_NUMBER`），不要手動改。

## 簽名

- `DepthStudio.apk`（直接安裝用）：一律用 repo 內的 `app/preview.keystore`（密碼公開在 build.gradle.kts），使用者手機上的 App 才能一直覆蓋更新。
- `DepthStudio.aab`（上傳 Google Play 用）：CI 在有 Secrets 時用上傳金鑰簽名：`ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`（upload）、`ANDROID_KEY_PASSWORD`。沒有 Secrets 時 AAB 用預覽金鑰（不能上傳 Play，CI 會出現 warning）。
- 上傳金鑰（`depthstudio-upload.jks`）由使用者保管；Play 應用程式簽署由 Google 管理正式簽署金鑰。
- 絕對不要把上傳金鑰（`*.jks`）或密碼 commit 進 repo。Claude 無法透過 API 寫入 GitHub Secrets（proxy 封鎖），需請使用者在 GitHub 網頁設定。

## Google Play 上架

- 目標 API 36（Android 16；AGP 8.10.1、compileSdk 36）。App 沒有網路權限、不收集資料。
- 隱私權政策：公開網址 `https://bananaflow-freediving.vercel.app/depthstudio/privacy/`（放在 `bananaflow-freediving` repo 的 `depthstudio/privacy/index.html`，Vercel 從 main 部署；本 repo 是私人的，GitHub 網址 Google 打不開）。內容來源 `PRIVACY.md`，修改時兩邊一起改。App 內模式選擇畫面底部有連結（`PRIVACY_POLICY_URL`）。
- 商店文字、圖示、主題圖片、Play Console 填寫步驟：`store/play/`（`LISTING.md`、`PLAY-CONSOLE-GUIDE.md`）。

## CI：`.github/workflows/android-build.yml`

- 觸發：push 到 `main` 或 `claude/**`（只改 `.md`/`.txt` 不觸發），或手動 `workflow_dispatch`（可填 `notes`）。
- 執行 `:core:test testDebugUnitTest lintRelease assembleRelease`（APK，預覽金鑰），再 `bundleRelease`（AAB，上傳金鑰），報告存在 artifact。
- Release tag：`v<versionName>-build.<N>`，標為 latest。最新 APK 固定網址：
  `https://github.com/rs963258741-alt/DepthStudio-Android/releases/latest/download/DepthStudio.apk`
- **Commit message 第一段（到第一個空行為止）會成為 Release 顯示的更新說明**，用繁體中文寫給使用者看；技術細節寫在後面段落。
- Commit message 含 `[no release]` 時只編譯檢查、不發佈。
- Google Play 內部測試自動上傳：**只有 push 到 `main`**（或手動 `workflow_dispatch` 勾選 `play_upload`）才會以 `scripts/play-upload.mjs`（Google Play Developer API v3）把上傳金鑰簽署的 `DepthStudio.aab` 送到 internal 軌道；需要 Secret `PLAY_SERVICE_ACCOUNT_JSON`（服務帳戶 `play-upload@bananatrip-21cb2.iam.gserviceaccount.com`）。上傳失敗不影響 Release（`continue-on-error`）。新 App 的第一個 AAB 必須先在 Play Console 手動上傳。目前 repo 沒有 `main` 分支（預設分支是 `claude/depthstudio-android-launch-4d53c6`），建立 `main` 前只能用手動執行上傳。
- Artifact 上傳步驟為 `continue-on-error`：帳號的 Actions 暫存空間額度滿時不影響 Release。

### 監看與修正（GitHub MCP 工具）

1. push 後用 `mcp__github__actions_list`（`method: list_workflow_runs`，`resource_id: android-build.yml`，`workflow_runs_filter.branch` = 目前分支）找最新 run。
2. 一次編譯約 5–10 分鐘；等待時用背景指令計時，不要密集輪詢。
3. 失敗時：`mcp__github__get_job_logs`（`run_id`、`failed_only: true`、`return_content: true`、`tail_lines: 300`）。
4. 成功時：`mcp__github__list_releases` 取得最新 Release，回報版本、變更摘要、連結。

## 需要實機驗證的項目

選片、FIT/UDDF 實檔匯入、4K MP4 輸出與存入相簿、啟動畫面與 App 圖示。交付時提醒使用者實測並回報（截圖或錄影）。
