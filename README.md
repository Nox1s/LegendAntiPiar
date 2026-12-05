# LegendAntiPiar

Высокопроизводительный Paper-плагин для защиты чата, команд, табличек и книг от рекламы сторонних серверов, IP-адресов и спама приглашениями, с системой оповещений администрации (In-Game + Discord Webhook с поддержкой прокси) и персональной цензурой нецензурной лексики.

## Совместимость и стек

- **Платформа:** Paper 1.21+ (`1.21.11-R0.1-SNAPSHOT`)
- **Java:** 21
- **Хранилище:** SQLite (асинхронный выделенный поток записи, WAL, `BoundedMpscQueue`; драйвер загружается через `plugin.yml -> libraries`)

## Сборка

```bash
gradle clean build
```

В `build/libs/` создаются три артефакта:
- `LegendAntiPiar-1.5.0.jar` — основной плагин для папки `plugins/`.
- `LegendAntiPiar-API-1.5.0.jar` — compile-time API для сторонних плагинов (`compileOnly`).
- `LegendAntiPiar-API-1.5.0-sources.jar` — исходники API для IDE.

## Команды и права

### Команды
- `/lap reload` — перезагрузить `config.yml`, `rules.yml` и `lang.yml` без перезапуска сервера.
- `/lap refresh` — принудительно обновить snapshot-кэш прав онлайн-игроков.
- `/lap stats` — мониторинг Fast Path (среднее/макс. время, p50/p95/p99, очереди SQLite).
- `/lap alerts` — персонально включить или отключить уведомления о риске пиара в чате (сохраняется в `PersistentDataContainer`).
- `/cenzyr` — персональный фильтр мата и оскорблений (маскирует слова только для включившего игрока).

### Права
- `legendantipiar.admin` — доступ к командам управления `/lap` (по умолчанию `op`).
- `legendantipiar.alerts` — получение оповещений о перехваченной рекламе (по умолчанию `op`).
- `legendantipiar.bypass` — полный обход всех проверок фильтра.
- `legendantipiar.bypass.delay` — обход задержки чата для новых игроков.

## Ключевые возможности v1.5.0

1. **Перехват поверх всех чат-плагинов**
   - `loadbefore` в `plugin.yml` (включая `LegendChatUtils`, `Chatty`, `Essentials`, `CMI`, `VentureChat`, `CarbonChat`, `FlectoneChat` и др.) гарантирует выполнение слушателей `LegendAntiPiar` первыми в очереди событий.
   - Двухфазные барьеры (`LOWEST` + `HIGHEST`) и режим `chat.hard-intercept: true` очищают получателей и текст заблокированного события, исключая утечку рекламы даже через плагины, игнорирующие `isCancelled()`.
   - `ChatDeduplicator` предотвращает двойное срабатывание при одновременном вызове `AsyncChatEvent` и устаревшего `AsyncPlayerChatEvent`.

2. **Защита команд, табличек и книг**
   - Проверка команд ЛС (`/msg`, `/tell`, `/w`, `/r` и др.) и канальных/публичных команд (`/me`, `/g`, `/global`, `/shout`, `/l`, `/try`, `/do`, `/bc`) на `EventPriority.LOWEST`.
   - Проверка текста на табличках (`SignChangeEvent`) и в книгах (`PlayerEditBookEvent`) через секцию `surfaces`.

3. **Два канала оповещений администрации**
   - **In-Game:** кликабельные MiniMessage-уведомления в стиле `LEGEND` с отображением канала, причины, сработавшего триггера, hover-подсказкой полного текста, кнопками `[Наказать]` / `[Телепорт]` и звуковым сигналом.
   - **Discord Webhook:** асинхронная отправка embed-карточек с защитой от `@everyone`/`@here` (`allowed_mentions`) и встроенной поддержкой **HTTP** и **SOCKS** прокси (`alerts.discord.proxy`).

4. **Расширенный API для разработчиков (`LegendAntiPiar-API`)**
   - `ModerationContext` и `ChannelType` для проверки кастомных каналов (кланы, тикеты, GUI).
   - `inspect(String)` — чистый dry-run анализ текста без побочных эффектов.
   - `LegendChatBlockedEvent` — cancellable событие Bukkit/Paper для кастомизации наказаний и исключений.
   - Подробная документация: [CHAT_PLUGIN_INTEGRATION.md](CHAT_PLUGIN_INTEGRATION.md).
