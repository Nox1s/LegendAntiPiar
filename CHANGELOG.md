# Changelog

## 1.5.0

- Реализован перехват чата поверх всех сторонних чат-плагинов: `loadbefore` в `plugin.yml` (22 популярных плагина), двухфазные барьеры `LOWEST` + `HIGHEST` и режим `chat.hard-intercept`.
- Добавлен `ChatDeduplicator`, устраняющий двойную обработку сообщений при одновременном вызове `AsyncChatEvent` и legacy `AsyncPlayerChatEvent`.
- Расширен перехват команд (`LOWEST` + `HIGHEST`): добавлена проверка канальных и публичных чат-команд (`chat-commands`: `/me`, `/g`, `/global`, `/shout`, `/l`, `/local` и др.).
- Добавлена защита табличек (`SignChangeEvent`) и книг (`PlayerEditBookEvent`), настраиваемая в секции `surfaces`.
- Переработан и расширен публичный API (`LegendAntiPiar-API`): добавлены `ModerationContext`, `ChannelType`, dry-run метод `inspect(String)`, cancellable событие `LegendChatBlockedEvent`, расширенный `ModerationResult` и `ChatModerationProvider.get()`.
- `CensorWordMatcher` переведён на префиксное дерево (Trie) со сложностью `O(длина_слова)`, а цензура компонента в `ChatListener` мемоизируется один раз на событие.
- Исправлена потенциальная гонка в `BoundedMpscQueue` и закрытие старого `HttpClient` при пересоздании прокси.

## 1.4.1

- Добавлена поддержка `HTTP` и `SOCKS` прокси (с опциональной авторизацией) для отправки Discord Webhook уведомлений (`alerts.discord.proxy`).

## 1.4.0

- Добавлена система оповещений онлайн-администраторов (`legendantipiar.alerts`) со звуковым сигналом и персональным переключателем `/lap alerts` (сохраняется в `PersistentDataContainer`).
- Добавлены асинхронные уведомления в Discord через Webhook (`LegendAntiPiar-Discord`) с защитой от JSON-инъекций и блокировкой `@everyone`/`@here`.
- Устранено дублирование логики модерации между `DefaultChatModerationService` и `PrivateMessageListener`.
- Обновлён визуальный стиль `lang.yml` (`censor.*`, `alerts.in-game` с hover-подсказкой и кликабельными кнопками модерации).

## 1.3.1-SNAPSHOT

- Добавлен отдельный compile-time артефакт `LegendAntiPiar-API` для сторонних чат-плагинов.
- Добавлен `ChatModerationProvider.find(plugin)` для безопасного поиска API через Bukkit ServicesManager при `softdepend`.
- Обновлена инструкция интеграции: пример собственного pipeline, per-viewer цензура после форматирования, Redis и fail-open при отсутствии LegendAntiPiar.

## 1.3.0-SNAPSHOT

- Добавлен публичный `ChatModerationService` в Bukkit `ServicesManager` для сторонних плагинов с собственным чатом.
- Стандартный Paper `AsyncChatEvent` проверяется на `LOWEST`, чтобы остальные обработчики получали уже проверенное событие.
- Добавлена совместимость с legacy Bukkit `AsyncPlayerChatEvent` для плагинов, которые используют старый API.
- Персональная цензура Paper оборачивает текущий `ChatRenderer` после типичных форматтеров, не заменяя его.
- Добавлено API `censorFor(UUID, Component/String)` для отдельной обработки текста для каждого получателя.
- Добавлена документация и пример интеграции стороннего chat pipeline.
