# HybridAC

Плагин **HybridAC** для серверов Minecraft (Paper / Purpur / Folia 1.16.5–1.21.x), собирающий кинематику PvP-ударов и отправляющий окна в ML-шлюз HybridAC (`https://hybridac.ru/api/v1/ml`).

> **[Скачать последний JAR](https://github.com/Xoady/HybridAC/releases/latest)** — поместите `hybridac-plugin-1.0.0.jar` в папку `plugins/` и привяжите сервер командой `/hac auth <код>`.

## Возможности
- **ML-анализ PvP:** сбор кинематики ударов и вращений камеры (`yaw`/`pitch` с нормализацией на `dt`, `aim_error`, raycast по `BoundingBox` цели, скользящий CPS за 1 с) и асинхронная отправка окон на ML-шлюз без блокировки игрового тика.
- **Зависимости:** `ProtocolLib` не требуется. Опционально поддерживается `PlaceholderAPI` (`%hybridac_alerts%`).
- **Модерация:** алерты (`/hac alerts`), action bar-монитор (`/hac monitor`), GUI подозреваемых (`/hac menu`), списки (`/hac suspicious <list|top|flagged>`).
- **Сбор датасетов:** ручная запись и отправка размеченных сессий (`/hac datacollector <record|status|stop>`), локальный экспорт в `snake_case` JSONL.
- **Санкции:** простой запуск консольных команд по номеру флага (`punishment.flags` в `config.yml`, плейсхолдеры `%player%`, `%flag%`, `%probability%`), с `reset-seconds`, `cooldown-seconds` и переключателем `enabled`.
- **Локализация:** русский и английский (`messages/ru.yml`, `messages/en.yml`).

## Сборка
```bash
./gradlew test pluginJar
```
Готовый файл собирается в `build/libs/hybridac-plugin-1.0.0.jar`.

## Файлы после запуска
- `plugins/HybridAC/config.yml` — настройки ML-шлюза, окон, порогов, санкций и меню.
- `plugins/HybridAC/messages/` — локализации `ru.yml` и `en.yml`.
- `plugins/HybridAC/storage/credentials.json` — ключи привязки сервера (открытый JSON, права `600` на POSIX).
- `plugins/HybridAC/hybridac.db` — локальная SQLite-база (WAL).
