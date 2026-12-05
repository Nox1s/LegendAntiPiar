# Интеграция с LegendAntiPiar API (v1.5.0+)

LegendAntiPiar предоставляет быстрый потокобезопасный API для чат-плагинов, кланов, тикетов, GUI и модерации пользовательского контента.

## Подключение

В релизе доступны два артефакта:
- `LegendAntiPiar-1.5.0.jar` — основной плагин для папки `plugins`.
- `LegendAntiPiar-API-1.5.0.jar` — только compile-time API (не требует shading в ваш плагин).

```kotlin
dependencies {
    compileOnly(files("libs/LegendAntiPiar-API-1.5.0.jar"))
}
```

В `plugin.yml` вашего плагина укажите:
```yaml
softdepend: [LegendAntiPiar]
```

## Получение сервиса

```java
ChatModerationService antiPiar = ChatModerationProvider.get().orElse(null);
```

## 1. Гибкая проверка с `ModerationContext`

Вы можете передать собственный канал (например, клановый чат или тикет) и тонко настроить побочные эффекты:

```java
ModerationContext clanContext = ModerationContext.builder(ChannelType.CLAN_CHAT)
        .channelDisplayName("Клан [LEGEND]")
        .checkNewPlayerDelay(false)
        .notifyPlayer(true)
        .triggerAlerts(true)
        .recordIncident(true)
        .build();

ModerationResult result = antiPiar.moderate(
        player.getUniqueId(),
        player.getName(),
        plainMessage,
        clanContext
);

if (result.isBlocked()) {
    // result.reason() -> ModerationReason
    // result.matchedFragmentOptional() -> Optional<String> (например, "mc.evil.ru")
    // result.denialMessageOptional() -> Optional<Component>
    return;
}
```

## 2. Dry-Run инспекция без игрока (`inspect`)

Для проверки названий кланов, варпов, регионов или префиксов без записи в SQLite и без отправки алертов:

```java
ModerationResult check = antiPiar.inspect(clanTitle);
if (check.isBlocked()) {
    player.sendMessage("Недопустимое название: " + check.reason());
}
```

## 3. Событие `LegendChatBlockedEvent`

Любой сторонний плагин может подписаться на событие блокировки, чтобы выдать автоматический мут, изменить сообщение отказа или отменить блокировку в спец-зоне:

```java
@EventHandler
public void onChatBlocked(LegendChatBlockedEvent event) {
    // Внимание: event.isAsynchronous() == true при вызове из AsyncChatEvent!
    if (event.context().channelType() == ChannelType.CUSTOM) {
        event.setNotifyPlayer(false);
    }
}
```

## 4. Цензура (`censorFor` / `censorComponent`)

- `censorFor(UUID viewerId, Component message)` — персональная цензура (учитывает `/cenzyr` конкретного зрителя).
- `censorComponent(Component message)` / `censorText(String message)` — безусловная цензура (например, для голограмм, Discord-моста или общих объявлений).
