# ACheckIn

[![Minecraft](https://img.shields.io/badge/Paper-26.3-brightgreen.svg)](https://papermc.io/)
[![Java](https://img.shields.io/badge/Java-25-orange.svg)](https://adoptium.net/)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

專為 **Minecraft Paper 26.3 / Java 25** 設計的現代化每日簽到插件。整合 SQLite 資料儲存、繁體中文／英文雙語系、無損 NBT 加權隨機禮包、可預覽且限時的實體禮物盒、節日特別簽到、禮包商店（支援 Vault / PlayerPoints）、遊戲內管理員箱子編輯介面（GUI）、Discord Webhook 通知，以及 GitHub Release 自動更新機制。

---

## ✨ 功能特色

- **彈性簽到模式**：
  - `UTC_DAILY`：每日於固定 UTC 時間重置（可自訂重置時間）。
  - `COOLDOWN_24H`：依玩家上次簽到時間計算冷卻與連續簽到寬限期。
  - 支援登入未簽到自動提醒，以及連續簽到里程碑獎勵。
- **節日特殊簽到**：
  - 透過 `holidays.yml` 設定特定日期區間的節日活動，簽到時自動疊加節日專屬獎勵。
- **加權隨機禮包與實體禮物盒**：
  - 支援多獎勵池與精確權重百分比計算，玩家可透過指令或右鍵禮物盒預覽內容與機率並在介面中開啟，也可直接使用 `Shift + 右鍵` 快速開啟或按 `Q` 丟出轉交其他玩家。
  - 完整保留物品原始 NBT / DataComponents（附魔、自訂名稱、Lore、藥水效果、頭顱材質等），支援無損序列化儲存。
  - 支援設定禮物盒有效期限、防掉落消失，以及自訂頭顱貼圖、CustomModelData 與 Paper `item_model`。
- **禮包商店系統**：
  - 軟依賴整合 **Vault**（金幣）與 **PlayerPoints**（點數），支援自訂售價與玩家限購次數。
- **遊戲內管理員 GUI 編輯器**：
  - 無需手動修改 YAML，透過 `/acheckin admin edit` 即可在遊戲內直接編輯全域設定（`config.yml`）、禮包內容／權重／外觀／指令、每日與里程碑獎勵，以及節日活動。
- **多語系與通知整合**：
  - 內建 `zh_TW`（繁體中文）與 `en_US`（英文）語系，支援 MiniMessage 漸層與格式。
  - 支援 Discord Webhook 事件通知（簽到、開禮包／禮物盒、管理員操作），同樣完整支援雙語系顯示。
- **GitHub 自動更新**：
  - 支援 `/acheckin update [latest|prerelease|tag]` 搭配 Tab 自動補全，直接從 GitHub Releases 下載並替換插件 JAR（支援 `DIRECT` 熱替換或 `UPDATE_FOLDER` 重啟套用）。

---

## 📋 環境需求

- **伺服器核心**：Paper `26.3`（或相容之衍生核心）
- **Java 版本**：Java `25` 以上
- **選用依賴**（使用禮包商店時）：[Vault](https://www.spigotmc.org/resources/vault.34315/)、[PlayerPoints](https://www.spigotmc.org/resources/playerpoints.80745/)

---

## 🚀 安裝與建置

### 方式一：直接下載（推薦）

1. 前往本專案的 [Releases 頁面](https://github.com/Avery11111101/acheckin/releases) 下載最新版本的 `acheckin-<版號>.jar`。
2. 將 JAR 檔案放入伺服器的 `plugins/` 資料夾。
3. 重新啟動伺服器，插件會自動生成 `config.yml`、`rewards.yml`、`packs.yml`、`holidays.yml` 與 `lang/` 語系檔。

### 方式二：自行從原始碼建置

需要安裝 **JDK 25** 與 **Gradle**：

```bash
gradle build
```

編譯完成後的成品位於 `build/libs/acheckin-1.0.0.jar`。

---

## 🎮 指令與權限

### 玩家指令

| 指令 | 別名 | 說明 | 權限 |
| :--- | :--- | :--- | :--- |
| `/acheckin` | `/checkin` | 執行每日簽到並領取獎勵 | `acheckin.use`（預設所有玩家） |
| `/acheckin status` | - | 查看目前連續簽到天數、累積天數與冷卻狀態 | `acheckin.use` |
| `/acheckin shop` | - | 開啟禮包商店 GUI 購買禮包 | `acheckin.use` |
| `/acheckin preview <禮包ID>` | - | 預覽指定禮包的內容物與抽取機率 | `acheckin.use` |

### 管理員指令

以下指令皆須具備 `acheckin.admin` 權限（預設為 `op`）：

| 指令 | 說明 |
| :--- | :--- |
| `/acheckin admin edit`（別名 `gui`） | 開啟遊戲內管理員箱子編輯介面（全域設定、禮包、獎勵、節日） |
| `/acheckin admin reload` | 重新載入 `config.yml`、`rewards.yml`、`packs.yml`、`holidays.yml` 與 `lang/*.yml` |
| `/acheckin admin makeup <玩家>` | 為指定玩家進行補簽 |
| `/acheckin admin reset <玩家>` | 清除指定玩家的完整簽到紀錄（含連續與累積天數） |
| `/acheckin admin resetcooldown <玩家>` | 重置指定玩家的簽到冷卻時間（保留連續與累積天數） |
| `/acheckin admin givebox <玩家> <禮包ID> [數量]` | 發放實體禮物盒給指定玩家 |
| `/acheckin update [latest\|prerelease\|tag]` | 從 GitHub Releases 下載並更新插件（支援 Tab 自動補全） |

---

## ⚙️ 設定檔概覽

插件設定位於 `plugins/ACheckIn/` 目錄下：

- **`config.yml`**：語系設定（`zh_TW` / `en_US`）、簽到模式（`UTC_DAILY` / `COOLDOWN_24H`）、登入提醒、禮物盒預設過期時間與外觀、Discord Webhook 開關與連結、自動更新替換模式（`DIRECT` / `UPDATE_FOLDER`）。
- **`rewards.yml`**：每日基礎獎勵、連續簽到里程碑獎勵與累積簽到獎勵（支援物品與指令）。
- **`packs.yml`**：各加權隨機禮包的顯示名稱、權重項目、外觀貼圖與商店售價／限購次數。
- **`holidays.yml`**：節日簽到活動日期區間與疊加獎勵設定。
- **`lang/zh_TW.yml`、`lang/en_US.yml`**：所有遊戲內提示訊息與 Discord Webhook 通知文字模板。

---

## 📝 更新日誌 (Changelog)

### v1.1.0
- 🎁 **禮物盒快速開啟**：手持任何形式／類型禮包時，使用 `Shift + 右鍵` 可直接快速開啟並領獎；一般 `右鍵` 保留開啟預覽介面、`Q` 可丟出轉交其他玩家。
- 🌐 **獎勵本地化顯示**：無自訂名稱之禮包物品獎勵改用 Minecraft 原生翻譯鍵（`TranslatableComponent`），自動依玩家客戶端語言顯示。

### v1.0.0
- 🎉 **正式版釋出**：支援 Minecraft Paper `26.3` 與 Java `25`。
- 📦 **簽到與獎勵系統**：實作 `UTC_DAILY` 與 `COOLDOWN_24H` 雙模式、SQLite 儲存、每日／里程碑／累積／節日疊加獎勵。
- 🎁 **禮包與禮物盒**：實作加權隨機抽取、無損 NBT 物品序列化、右鍵預覽與介面內直接開啟、有效期限與自訂外觀。
- 🛒 **禮包商店**：整合 Vault 與 PlayerPoints 經濟軟依賴，支援售價與限購機制。
- 🛠️ **全功能管理員 GUI**：支援於遊戲內箱子介面直接編輯 `config.yml`、禮包、獎勵與節日設定。
- 🌐 **雙語系與整合**：內建繁體中文／英文語系（含 Discord Webhook i18n），遊戲內獎勵物品支援依玩家本地語言自動顯示，並提供 GitHub Releases 自動更新與 CI/CD 同步發布。

---

## 📄 授權條款

本專案採用 [GNU General Public License v3.0 (GPL-3.0)](LICENSE) 授權。
