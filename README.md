# ACheckIn

[![Minecraft](https://img.shields.io/badge/Paper-26.3%20--%2026.4-brightgreen.svg)](https://papermc.io/)
[![Java](https://img.shields.io/badge/Java-25-orange.svg)](https://adoptium.net/)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

專為 **Minecraft Paper 26.3 / 26.4（Java 25）** 設計的現代化每日簽到插件。整合 SQLite 資料儲存、繁體中文／英文雙語系、無損 NBT 加權隨機／固定全領禮包、可預覽且限時的實體禮物盒、玩家簽到日曆 GUI、節日特別簽到、禮包商店（支援 Vault / PlayerPoints）、遊戲內雙語管理員箱子編輯介面（GUI）、Discord Webhook 通知，以及 GitHub Release 自動更新機制。

---

## ✨ 功能特色

- **彈性簽到模式（全面採用 UTC 時間基準）**：
  - `UTC_DAILY`：每日於固定 UTC 時間重置（可自訂重置時間 `HH:mm`）。
  - `COOLDOWN_24H`：依玩家上次簽到時間計算冷卻與連續簽到寬限期（`grace-hours` 設為 `0` 時仍具 5 分鐘安全緩衝）。
  - 支援登入未簽到聊天點擊提醒與**全幅 Title 提醒**（`check-in.join-notify.title`），以及連續／累積簽到里程碑獎勵。
  - 若玩家於簽到或節日領獎非同步存檔期間斷線，會自動安全回滾紀錄，確保下次登入仍可重新收到提醒與領獎。
- **玩家簽到進度／日曆 GUI 與補簽卡機制**：
  - 透過 `/acheckin calendar` 或 `/acheckin menu` 開啟當月（UTC）簽到日曆介面，直覺檢視本月已簽到、已補簽、漏簽與節日標記日期。
  - 支援**補簽卡機制**（可修復連續簽到中斷並選擇指定漏簽日期補簽）：支援 `BOTH`（預設並行：系統額度與實體卡片並存，實體卡可交易轉售，右鍵開日曆、Shift+右鍵存入系統）、`SYSTEM`（獲得自動轉入系統額度）與 `ITEM`（純實體物品）三種模式。
  - 支援依相鄰連續補簽天數遞增消耗的**漸進消耗公式**（預設 `1 + {consecutive_makeup}`，單天 1 張、連續第 2 天 2 張、第 3 天 3 張，可於設定或 Admin GUI 自訂），並可設定補簽是否發放獎勵、最大可補簽天數，以及在獎勵／禮包中直接附贈補簽卡。
  - 介面內整合今日一鍵簽到、點擊漏簽日直接補簽、連續／累積天數與補簽卡餘額統計、下一個里程碑獎勵預覽、今日進行中節日活動，以及禮包商店快速入口。
- **節日特殊簽到**：
  - 透過 `holidays.yml` 設定特定日期區間（支援跨年如 `12-25 ~ 01-02`）的節日活動，簽到時自動疊加節日專屬獎勵（支援全活動限領一次或每日領取）。
  - 管理員於遊戲內設定或啟用今日進行中的節日／簽到功能後，可自動或手動推播全幅 Title 提醒尚未簽到的線上玩家。
- **加權隨機禮包、固定全領模式與實體禮物盒**：
  - 支援雙重發放模式：`RANDOM`（依權重隨機抽取 1 項）與 `ALL`（固定全領模式，100% 依序發放禮包內所有內容物）。
  - 玩家可透過指令或右鍵禮物盒預覽內容與機率並在介面中開啟，也可直接使用 `Shift + 右鍵` 快速開啟或按 `Q` 丟出轉交其他玩家。
  - 完整保留物品原始 NBT / DataComponents（附魔、自訂名稱、Lore、藥水效果、頭顱材質等），支援無損序列化儲存；無自訂名稱的物品自動採用 Minecraft 原生翻譯鍵，依玩家客戶端語言顯示。
  - 支援設定禮物盒有效期限、防掉落消失，以及自訂頭顱貼圖、CustomModelData 與 Paper `item_model`。
- **禮包商店系統**：
  - 軟依賴整合 **Vault**（金幣）與 **PlayerPoints**（點數），支援貨幣價格與**多物品提交兌換**（兩者可並存或 `price: 0` 純物品兌換）。
  - 管理員可於遊戲內 GUI 直接放入背包物品設定購買需求，並為每個項目獨立切換「僅比對材質 ID」或「精確比對完整 NBT/Data」。
  - 支援自訂**每日限購數學公式**（例如 `({streak} - 1) + 5`，可用 `{streak}`、`{total_days}` 變數）與帳號總限購次數；商店圖示即時顯示個人已購進度，購買採「左鍵提示確認 → `Shift + 左鍵` 確認購買」兩段式防誤觸機制，並支援右鍵預覽後一鍵返回商店頁面。
- **與 `ashop` 跨插件整合**：
  - 支援與全物品商店插件 `ashop` 無縫連動，從 `ashop` 主面板直接開啟禮包商店並一鍵返回系統商店。
- **PlaceholderAPI 佔位符整合**：
  - 軟依賴整合 **PlaceholderAPI**，提供 `%acheckin_streak%`、`%acheckin_total_days%`、`%acheckin_makeup_cards%`、`%acheckin_makeup_cards_total%`、`%acheckin_checked_in_today%`、`%acheckin_can_checkin%`、`%acheckin_remaining_time%` 與 `%acheckin_pack_daily_limit_<packId>%` 供其他插件使用。
- **遊戲內雙語管理員 GUI 編輯器**：
  - 無需手動修改 YAML，透過 `/acheckin admin edit` 即可在遊戲內直接編輯全部 `config.yml` 系統設定、禮包內容／發放模式／權重／數量／Lore／指令／排序／外觀、每日與里程碑獎勵，以及節日活動。
  - 完整支援 `zh_TW` 與 `en_US` 雙語動態切換與聊天室輸入驗證重試（60 秒逾時自動退回面板）。
- **離線玩家管理支援與通知整合**：
  - `/acheckin admin makeup`、`/acheckin admin reset`、`/acheckin admin resetcooldown` 皆支援依玩家名稱（不分大小寫）查詢資料庫並對離線玩家執行補簽或重置。
  - 內建 `zh_TW`（繁體中文）與 `en_US`（英文）語系，支援 MiniMessage 漸層與格式；Discord Webhook 事件通知同樣完整支援雙語系顯示。
- **GitHub 自動更新**：
  - 支援 `/acheckin update check [latest|prerelease]` 檢查版本，以及 `/acheckin update [latest|prerelease|tag]` 搭配 Tab 自動補全下載、驗證 SHA-256 並替換插件 JAR（預設 `DIRECT` 直接覆寫熱替換，被鎖定時自動退回 `plugins/update/`）。

---

## 📋 環境需求

- **伺服器核心**：Paper `26.3` / `26.4`（或相容之衍生核心）
- **Java 版本**：Java `25` 以上
- **選用依賴**（依需求選裝）：[Vault](https://www.spigotmc.org/resources/vault.34315/)、[PlayerPoints](https://www.spigotmc.org/resources/playerpoints.80745/)、[PlaceholderAPI](https://www.spigotmc.org/resources/placeholderapi.6245/)

---

## 🚀 安裝與建置

### 方式一：直接下載（推薦）

1. 前往本專案的 [Releases 頁面](https://github.com/Avery11111101/acheckin/releases) 下載最新版本的 `acheckin-<版號>.jar`。
2. 將 JAR 檔案放入伺服器的 `plugins/` 資料夾。
3. 重新啟動伺服器，插件會自動生成 `config.yml`、`rewards.yml`、`packs.yml`、`holidays.yml` 與 `lang/` 語系檔。

### 方式二：自行從原始碼建置

需要安裝 **JDK 25**（專案內附 Gradle Wrapper `9.4.1`，無須另外安裝 Gradle）：

```bash
# Linux / macOS
./gradlew build
```

```powershell
# Windows PowerShell
.\gradlew.bat build
```

編譯與單元測試完成後的成品位於 `build/libs/acheckin-1.5.1.jar`。

---

## 🎮 指令與權限

### 玩家指令

| 指令 | 別名 | 說明 | 權限 |
| :--- | :--- | :--- | :--- |
| `/acheckin` | `/checkin` | 執行每日簽到並領取獎勵 | `acheckin.use`（預設所有玩家） |
| `/acheckin status` | - | 查看目前連續簽到天數、累積天數與冷卻狀態 | `acheckin.use` |
| `/acheckin calendar` | `/acheckin menu` | 開啟當月（UTC）簽到日曆與進度總覽 GUI（可點擊漏簽日期補簽） | `acheckin.use` |
| `/acheckin makeup [yyyy-MM-dd]` | - | 不帶日期開啟日曆補簽；帶日期則直接消耗補簽卡補簽指定過去日期 | `acheckin.use` |
| `/acheckin makeup deposit [數量\|all]` | - | 將背包內的實體補簽卡存入系統額度 | `acheckin.use` |
| `/acheckin shop` | - | 開啟禮包商店 GUI 購買禮包 | `acheckin.shop`（預設所有玩家） |
| `/acheckin preview <禮包ID>` | - | 預覽指定禮包的內容物與抽取機率 | `acheckin.preview`（預設所有玩家） |
| `/acheckin animation [pseudo\|true\|default]` | - | 查看或切換個人抽獎動畫模式（僅結果隨機俄羅斯轉盤／跳動真隨機／跟隨全域預設） | `acheckin.use` |

### 管理員指令

以下指令皆須具備 `acheckin.admin` 權限（預設為 `op`，並自動繼承 `acheckin.use`、`acheckin.shop`、`acheckin.preview`）：

| 指令 | 說明 |
| :--- | :--- |
| `/acheckin admin edit`（別名 `gui`） | 開啟遊戲內雙語管理員箱子編輯介面（全域設定、禮包、獎勵、節日） |
| `/acheckin admin reload` | 重新載入 `config.yml`、`rewards.yml`、`packs.yml`、`holidays.yml` 與 `lang/*.yml` |
| `/acheckin admin makeup <玩家>` | 為指定玩家進行補簽（支援線上與資料庫內離線玩家） |
| `/acheckin admin makeupcard <give\|remove\|set\|info> <玩家> [數量] [auto\|system\|item]` | 給予、移除、設定或查詢玩家的補簽卡（支援系統額度與實體卡片） |
| `/acheckin admin reset <玩家>` | 清除指定玩家的完整簽到紀錄（支援線上與離線玩家） |
| `/acheckin admin resetcooldown <玩家>` | 重置指定玩家的簽到冷卻時間（保留連續與累積天數，支援離線玩家） |
| `/acheckin admin givebox <玩家> <禮包ID> [數量]` | 發放實體禮物盒給指定線上玩家 |
| `/acheckin update check [latest\|prerelease]` | 檢查 GitHub 最新正式版或測試版更新 |
| `/acheckin update [latest\|prerelease\|tag]` | 從 GitHub Releases 下載、校驗 SHA-256 並更新插件（支援 Tab 自動補全） |

---

## ⚙️ 設定檔概覽

插件設定位於 `plugins/ACheckIn/` 目錄下：

### `config.yml` 完整設定項目

| 設定鍵 | 預設值 | 說明 |
| :--- | :--- | :--- |
| `language` | `"zh_TW"` | 全伺服器統一語系（`zh_TW` 繁體中文 / `en_US` 英文） |
| `check-in.enabled` | `true` | 是否啟用每日簽到功能 |
| `check-in.mode` | `"UTC_DAILY"` | 重置模式：`UTC_DAILY`（固定 UTC 時間重置）或 `COOLDOWN_24H`（依上次簽到計算冷卻） |
| `check-in.utc-reset-time` | `"00:00"` | `UTC_DAILY` 模式下每日重置時間（24 小時制 `HH:mm`） |
| `check-in.cooldown-hours` | `24` | `COOLDOWN_24H` 模式下的簽到冷卻小時數 |
| `check-in.grace-hours` | `24` | `COOLDOWN_24H` 模式下的連續簽到容錯寬限小時數 |
| `check-in.milestone-cycle.streak` | `false` | 是否開啟「連續簽到」里程碑循環（開啟後 `N` 天里程碑於 `N`、`2N`、`3N`... 天重複觸發） |
| `check-in.milestone-cycle.cumulative` | `false` | 是否開啟「累積簽到」里程碑循環（開啟後 `N` 天里程碑於 `N`、`2N`、`3N`... 天重複觸發） |
| `check-in.join-notify.enabled` | `true` | 玩家登入時若尚未簽到是否發送提醒 |
| `check-in.join-notify.title` | `true` | 登入未簽到時是否同時顯示今日簽到／節日活動全幅 Title |
| `check-in.join-notify.delay-ticks` | `20` | 登入後延遲發送提醒的 tick 數（20 ticks = 1 秒） |
| `gift-box.enabled` | `true` | 是否啟用實體禮物盒功能 |
| `gift-box.default-expire-hours` | `24` | 禮物盒預設有效期限（小時，`<= 0` 代表永久有效） |
| `gift-box.prevent-despawn` | `false` | 丟出在地面上的禮物盒是否防止自然消失 |
| `gift-box.default-appearance.*` | `PLAYER_HEAD` | 禮物盒預設材質、`skull-texture`、`custom-model-data`、`item-model` |
| `discord-webhook.enabled` | `false` | 是否啟用 Discord Webhook 通知 |
| `discord-webhook.url` | `""` | Discord Webhook HTTPS 網址 |
| `discord-webhook.username` | `"ACheckIn"` | Webhook 顯示名稱 |
| `discord-webhook.avatar-url` | `""` | Webhook 頭像圖片網址 |
| `discord-webhook.events.*` | 全 `true` | 各事件通知開關（`check-in`、`pack-open`、`gift-box-open`、`admin-action`） |
| `updater.enabled` | `true` | 是否啟用 GitHub Release 自動更新檢查與下載功能 |
| `updater.notify-admin-on-join` | `true` | 擁有 `acheckin.admin` 權限的管理員登入時是否提醒有新版本 |
| `updater.replace-mode` | `"DIRECT"` | 更新替換模式：`DIRECT`（直接覆寫執行中 JAR，被鎖定時退回 `plugins/update/`）或 `UPDATE_FOLDER` |
| `pack-draw.default-animation-mode` | `"PSEUDO_RANDOM"` | 全域預設抽獎動畫模式：`PSEUDO_RANDOM`（僅結果隨機／俄羅斯轉盤）或 `TRUE_RANDOM`（跳動真隨機） |
| `integration.ashop.notify-missing` | `true` | 未安裝 `ashop` 時，是否於開機 Console 與管理員進服時發送整合引導提示 |

### 其他設定檔

- **`rewards.yml`**：每日基礎獎勵、連續簽到里程碑獎勵與累積簽到獎勵（支援無損 NBT 物品、指令、禮包、禮物盒，以及單項 `cycle: true/false` 覆寫循環設定）。
- **`packs.yml`**：各禮包的顯示名稱、發放模式（`RANDOM` / `ALL`）、有效期限、權重項目、外觀貼圖、商店售價／提交物品需求（`required-items`）與限購／公式設定。
- **`holidays.yml`**：節日簽到活動日期區間（`MM-dd`）與疊加獎勵設定。
- **`lang/zh_TW.yml`、`lang/en_US.yml`**：所有遊戲內提示訊息、GUI 介面與 Discord Webhook 通知文字模板。

---

## 📝 更新日誌 (Changelog)

### v1.5.0
- 🛍️ **禮包多物品提交購買與獨立比對模式**：禮包商店支援設定多項提交物品（`shop.required-items`），可與貨幣並存或設 `price: 0` 純物品兌換；管理員可於遊戲內介面直接點擊背包物品加入，並為每項獨立切換「僅比對材質 ID」或「精確比對完整 NBT」。
- 🧮 **每日限購自訂數學公式**：`shop.daily-limit` 支援四則運算、括號與 `{streak}`、`{total_days}` 變數（例如 `({streak} - 1) + 5`），即時依玩家簽到紀錄計算當日購買上限。
- 🔌 **PlaceholderAPI 佔位符整合**：軟依賴支援 `%acheckin_streak%`、`%acheckin_total_days%`、`%acheckin_checked_in_today%`、`%acheckin_can_checkin%`、`%acheckin_remaining_time%` 與 `%acheckin_pack_daily_limit_<packId>%`。

### v1.4.0
- 🧩 **Paper 26.3 / 26.4 相容性支援**：擴充支援 Paper `26.3` 與 `26.4` 伺服器環境（以 `26.3` 為最低編譯基準以維持雙版本相容），並同步更新 Modrinth 自動發布目標版本清單。
- 🛡️ **獎勵指令安全強化**：收緊獎勵指令玩家名稱白名單驗證，保留 Geyser / Floodgate 前綴支援的同時阻擋獨立 `*` 萬用字元與 `-` 開頭旗標注入風險，並補齊對應單元測試。

### v1.3.0
- 🎰 **6×9 箱子雙模式抽獎動畫（預設俄羅斯轉盤）**：`RANDOM` 模式禮包預設採用「僅結果隨機（俄羅斯轉盤）」順時針 18 格環形軌道動畫與中央即時預覽，並保留「跳動真隨機」模式；動畫介面 `slot 52` 支援即時切換並明確標註「跳動為固定轉盤／跳動真隨機」，另提供 `/acheckin animation` 指令與管理員全域預設設定。
- 🎲 **可驗證隨機種子與聊天室檢視**：抽獎種子由「商品名稱 + 伺服器 UTC 時間 + 伺服器運作時間 + `random.org` 真隨機數（逾時自動降級 `SecureRandom`）」組成；抽獎箱右下角固定顯示種子按鈕，點擊可於聊天室完整檢視並一鍵複製。
- 🔁 **里程碑循環觸發機制**：支援連續簽到與累積簽到里程碑依倍數循環觸發（支援全域開關與單項覆寫）。
- 🧪 **測試擴充**：新增隨機種子產生器與確定性抽獎單元測試，全專案共 `43/43` 單元測試通過。

### v1.2.0
- 📅 **玩家簽到進度／日曆 GUI**：新增 `/acheckin calendar`（別名 `/acheckin menu`），提供 UTC 當月日曆、一鍵簽到、里程碑預覽、今日節日展示與商店入口。
- 🕒 **全面統一 UTC 與斷線安全回滾**：將簽到、節日與商店每日限購全面統一為 `ZoneOffset.UTC`；離線或停機未發獎自動回滾並於重登時重新提示，管理員設定或啟用今日節日／簽到後自動推播全幅 Title。
- 🛒 **商店安全與管理面板雙語升級**：商店補齊個人限購進度、`Shift + 左鍵` 兩段確認與發放失敗自動退款；管理面板全面支援 `zh_TW`／`en_US` 雙語、修正拿物品設定與 NBT 保留、指令分頁、項目排序與離線玩家補簽／重置。
- 🧪 **測試與 CI/CD 強化**：補齊核心模組純 JUnit 5 測試至 `36/36` 通過，並最佳化 GitHub Actions Release 流程。

### v1.1.0
- 📦 **固定全領模式 (`PackMode.ALL`)**：禮包新增 `ALL` 發放模式，可不隨機直接 100% 發放全部內容物，並支援管理員介面一鍵切換。
- 🎁 **禮物盒快速開啟**：手持任何形式／類型禮包時，使用 `Shift + 右鍵` 可直接快速開啟並領獎；一般 `右鍵` 保留開啟預覽介面、`Q` 可丟出轉交其他玩家。
- 🌐 **獎勵本地化顯示**：無自訂名稱之禮包物品獎勵改用 Minecraft 原生翻譯鍵（`TranslatableComponent`），自動依玩家客戶端語言顯示。

### v1.0.0
- 🎉 **正式版釋出**：支援 Minecraft Paper `26.3` 與 Java `25`。
- 📦 **簽到與獎勵系統**：實作 `UTC_DAILY` 與 `COOLDOWN_24H` 雙模式、SQLite 儲存、每日／里程碑／累積／節日疊加獎勵。
- 🎁 **禮包與禮物盒**：實作加權隨機抽取、無損 NBT 物品序列化、右鍵預覽與介面內直接開啟、有效期限與自訂外觀。
- 🛒 **禮包商店**：整合 Vault 與 PlayerPoints 經濟軟依賴，支援售價與限購機制。
- 🛠️ **全功能管理員 GUI**：支援於遊戲內箱子介面直接編輯 `config.yml`、禮包、獎勵與節日設定。
- 🌐 **雙語系與整合**：內建繁體中文／英文語系（含 Discord Webhook i18n），並提供 GitHub Releases 自動更新與 CI/CD 同步發布。

---

## 📄 授權條款

本專案採用 [GNU General Public License v3.0 (GPL-3.0)](LICENSE) 授權。
