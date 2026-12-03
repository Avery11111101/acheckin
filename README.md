# ACheckIn (Paper 26.3 / Java 25)

Daily check-in plugin for Minecraft Paper `26.3` with SQLite storage, i18n (`en_US` / `zh_TW`), weighted random packs with preview GUI, expiring gift boxes, Discord Webhook logging, and GitHub Release self-updater.

## Build

Requires **JDK 25** and **Gradle**:

```bash
gradle build
```

Output JAR will be in `build/libs/acheckin-1.0.0.jar`.

## Commands

- `/acheckin` (alias `/checkin`) — Perform daily check-in
- `/acheckin status` — View current streak, total days, and availability
- `/acheckin shop` — Open the Pack Shop GUI (Vault / PlayerPoints)
- `/acheckin preview <pack>` — Preview weighted random pack contents and percentages
- `/acheckin update [latest|prerelease|tag]` — Download & replace plugin JAR from GitHub Releases (`latest` for stable, `prerelease` for pre-release, or a specific tag, with Tab completion)
- `/acheckin admin edit` (alias `gui`) — Open the in-game Admin Chest UI Editor (global `config.yml` settings, packs & full entry details/appearance/commands, NBT items, weights, daily/milestone/holiday rewards, shop pricing)
- `/acheckin admin reload` — Reload `config.yml`, `rewards.yml`, `packs.yml`, `holidays.yml`, and `lang/*.yml`
- `/acheckin admin makeup <player>` — Grant a makeup check-in to a player
- `/acheckin admin reset <player>` — Reset a player's check-in record
- `/acheckin admin resetcooldown <player>` — Reset a player's check-in cooldown while preserving streak and total days
- `/acheckin admin givebox <player> <pack> [amount]` — Give a gift box item to a player

## Configuration Highlights

- `config.yml`: `language` (`en_US` / `zh_TW`), `check-in.mode` (`UTC_DAILY` or `COOLDOWN_24H`), `gift-box.default-expire-hours`, `discord-webhook` per-event toggles, and `updater.replace-mode` (`DIRECT` for `plm` or `UPDATE_FOLDER`).
