# HybridAC

Плагин **HybridAC** для серверов Minecraft (Paper / Purpur / Folia `1.16.5–26.2`), собирающий кинематику PvP-ударов и отправляющий окна в ML-шлюз HybridAC (`https://hybridac.ru/api/v1/ml`).

> **[Скачать последний JAR](https://github.com/Xoady/HybridAC/releases/latest)** — поместите `hybridac-plugin-1.0.0.jar` в папку `plugins/` и привяжите сервер командой `/hac auth <код>`.

## Требования Java
- **Байткод плагина:** Java 16 (`options.release = 16`, class major version `60`).
- **Paper / Purpur / Folia `1.16.5–1.17.x`:** Java 16+.
- **Paper / Purpur / Folia `1.18–1.20.4`:** Java 17+.
- **Paper / Purpur / Folia `1.20.5–1.21.11`:** Java 21+.
- **Paper / Purpur / Folia `26.1–26.2`:** Java 25 (JAR собран под Java 16 и работает на Java 16–25).

## Зависимости
- **Внешние (`compileOnly`, в JAR не входят):** `io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT` (API сервера), `me.clip:placeholderapi:2.11.6` (опционально, `softdepend`). `ProtocolLib` не требуется.
- **Внутри JAR (`shade`, ставить отдельно не нужно):** `jackson-databind:2.17.2` (+ `jackson-core`, `jackson-annotations`), `jackson-datatype-jsr310:2.17.2`, `sqlite-jdbc:3.46.0.1` (с нативами), `HikariCP:5.1.0` (+ `slf4j-api:1.7.36`).
- **Только тесты (`testImplementation`):** `org.junit.jupiter:junit-jupiter:5.10.2`, `paper-api`.

## Возможности
- **ML-анализ PvP:** сбор кинематики ударов и вращений камеры (`yaw`/`pitch` с нормализацией на `dt`, `aim_error`, raycast по `BoundingBox` цели, скользящий CPS за 1 с) и асинхронная отправка окон на ML-шлюз без блокировки игрового тика.
- **Зависимости:** `ProtocolLib` не требуется. Опционально поддерживается `PlaceholderAPI` (`%hybridac_alerts%`).
- **Модерация:** алерты (`/hac alerts`), action bar-монитор (`/hac monitor`), GUI подозреваемых (`/hac menu`), списки (`/hac suspicious <list|top|flagged>`).
- **Сбор датасетов:** ручная запись и отправка размеченных сессий (`/hac datacollector <record|status|stop>`), локальный экспорт в `snake_case` JSONL.
- **Санкции:** запуск консольных команд по номеру флага (`punishment.flags` в `config.yml`; по умолчанию для флага `1` — `kick %player% HybridAC detected cheats`). Поддерживаются плейсхолдеры `%player%`, `%flag%`, `%probability%`, а также `reset-seconds`, `cooldown-seconds` и переключатель `enabled`.
- **Локализация:** русский и английский (`messages/ru.yml`, `messages/en.yml`).

## Сборка и проверка
```bash
./gradlew test pluginJar
```
Готовый файл собирается в `build/libs/hybridac-plugin-1.0.0.jar`.

Проверка компиляции и тестов против Paper `26.2` (Gradle запускается на JDK 21, компиляция и тесты — на JDK 25):
```bash
./gradlew clean test --console=plain \
  -PpaperApi=io.papermc.paper:paper-api:26.2.build.135-stable \
  -PpaperJvmVersion=25 \
  -PjavaCompiler="$JDK25/bin/javac" \
  -PtestJavaExecutable="$JDK25/bin/java"
```

## Файлы после запуска
- `plugins/HybridAC/config.yml` — настройки ML-шлюза, окон, порогов, санкций и меню.
- `plugins/HybridAC/messages/` — локализации `ru.yml` и `en.yml`.
- `plugins/HybridAC/storage/credentials.json` — ключи привязки сервера (открытый JSON, права `600` на POSIX).
- `plugins/HybridAC/hybridac.db` — локальная SQLite-база (WAL).
