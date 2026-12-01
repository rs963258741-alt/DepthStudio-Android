# Google Play 上架步驟（Depth Studio Android）

## 0. 已由 Claude 完成
- App 目標版本 Android 16（API 36），符合 Google Play 2026 年新 App 的要求。
- CI 產生兩個檔案：`DepthStudio.apk`（直接安裝用，沿用預覽簽名）與 `DepthStudio.aab`（上傳 Play 用，使用上傳金鑰簽名）。
- 上傳金鑰已產生（由使用者保管，**不在 repo 內**）。
- 隱私權政策：`PRIVACY.md`；商店文字與圖片：`store/play/`。

## 1. 設定上傳金鑰（一次）
GitHub → `DepthStudio-Android` → Settings → Secrets and variables → Actions → New repository secret，建立 4 個：
`ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`（upload）、`ANDROID_KEY_PASSWORD`。
完成後告訴 Claude，重新編譯一次，Release 中的 `DepthStudio.aab` 就是可上傳 Play 的版本。

## 2. 開發人員帳戶
1. https://play.google.com/console 註冊（一次性 US$25）。
2. 帳戶類型選「個人」，完成身分驗證（需證件，可能要幾天）。
3. 驗證 Android 裝置與電話號碼（Play Console 會指示）。

## 3. 建立應用程式
- 應用程式名稱：Depth Studio 潛水數據影片；預設語言：中文（台灣）
- 應用程式或遊戲：應用程式；免費
- 勾選開發人員計畫政策與美國出口法規聲明

## 4. 「設定您的應用程式」各項回答
| 項目 | 回答 |
|---|---|
| 隱私權政策 | `https://github.com/rs963258741-alt/DepthStudio-Android/blob/HEAD/PRIVACY.md` |
| 應用程式存取權 | 所有功能皆不需特殊存取權（無登入） |
| 廣告 | 否，應用程式不含廣告 |
| 內容分級 | 問卷：類別選「公用程式、生產力、通訊或其他」；暴力、性、毒品、賭博、使用者互動、分享位置、數位購買全部「否」→ 預期為 3+／全年齡 |
| 目標對象 | 18 歲以上（避免適用兒童與家庭政策） |
| 新聞應用程式 | 否 |
| 資料安全性 | 「是否收集或分享使用者資料」→ **否**（全部在裝置上處理，App 沒有網路權限） |
| 政府應用程式 | 否 |
| 金融功能 | 否 |
| 健康 | 否（不是健康／醫療 App） |

## 5. 商店資訊
依 `store/play/LISTING.md` 貼上文字，上傳 `icon-512.png`；主題圖片在中文（台灣）上傳 `feature-graphic-zh-TW-1024x500.png`，在英文 en-US 翻譯上傳 `feature-graphic-en-US-1024x500.png`。

**手機截圖（需要你截圖）**：建議 6 張，用手機直式截圖：
1. 模式選擇畫面
2. 深度潛水：匯入後的預覽（HUD 都顯示）
3. 深度潛水：02 時間同步（手動同步雙時間軸）
4. 03 HUD 外觀與自由排版（排版開啟、選取欄位）
5. 泳池平潛：預覽＋距離／速率曲線
6. 06 輸出影片完成畫面
截圖傳給 Claude，可協助加上標題文字做成商店圖。

## 6. 封閉測試（個人帳戶必要）
2023 年 11 月後建立的個人帳戶，上架正式版前需要：
- 建立「封閉測試」軌道，上傳 `DepthStudio.aab`
- **至少 12 位測試人員，連續 14 天**保持加入測試
- 測試人員用 Google 帳戶（Gmail）加入：在測試軌道建立電子郵件清單，或分享加入連結
- 14 天後在 Play Console 申請正式版存取權（會問測試過程與回饋），核准後即可上架正式版

## 7. Play 應用程式簽署
第一次上傳 AAB 時選擇「由 Google 管理並保護應用程式簽署金鑰」（預設）。你保管的是上傳金鑰；遺失可在 Play Console 申請重設。

## 8. 之後的更新
每次 Claude 發佈新版，Release 會附上新的 `DepthStudio.aab`（版本號自動遞增），在 Play Console 建立新版本上傳即可。
