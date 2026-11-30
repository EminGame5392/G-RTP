<!-- Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins -->
<!-- SPDX-License-Identifier: GPL-3.0-only -->
<!-- gortex | https://g-world.fun -->

# G-RTP

Случайная телепортация в явно включённых обычных мирах. Первый локальный срез GMCPlugins.

## Возможности

`/grtp`, `/grtp cancel`, право `grtp.use`. Поиск идёт в загруженных чанках вокруг точки спавна мира. Смена блока и урон отменяют поиск. Кулдаун включается после успешной телепортации. G-Combat проверяет телепортацию с причиной `COMMAND`.

## Сборка и установка

Цель среза — Paper/Purpur 1.16.5 и Java 8 bytecode. Нужен совместимый [G-Core](https://github.com/EminGame5392/G-Core) и Gradle под JDK 17. Для компиляции поместите исходники G-Core в соседний каталог `G-Core`.

```sh
sh gradlew :common:check :distributions:legacy:verifyLegacyJar
```

После загрузки зависимостей команду можно запустить с `--offline`. JAR находится в `distributions/legacy/build/libs/`. Для проверки на тестовом сервере установите G-Core и JAR плагина в каталог `plugins` до запуска.

## Настройки

Файл `plugins/G-RTP/config.yml` читается при запуске. `worlds` (пусто), `min-radius` (64) и `max-radius` (256), `probes-per-tick` (8, максимум 16), `timeout-seconds` (10), `cooldown-seconds` (30), `queue-limit` (32) и `messages`.

`safety.min-y` и `safety.max-y` ограничивают высоту ног игрока (1–254).
`allowed-floor` задаёт допустимую опору, `excluded-biomes` — запрещённые
биомы. Перед переносом проверяется область 3×3 вокруг точки от уровня
опоры до головы. Наличие жидкости, блока из `hazards` или выгруженного
соседнего чанка отклоняет точку. Поиск не загружает чанки.

## Границы среза

На тестовом Purpur 1.16.5 клиент подтвердил перенос в заданное кольцо и
кулдаун. Генерация чанков, Nether/End, GUI, оплата и адаптеры защиты регионов
впереди. Включайте поиск только в мирах, полностью выделенных под RTP.

## Лицензия

[GPL-3.0-only](LICENSE). Автор — gortex.

[Руководство проекта](docs/wiki/Home.md).
