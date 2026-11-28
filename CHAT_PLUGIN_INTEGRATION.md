# Интеграция чат-плагинов с LegendAntiPiar API

LegendAntiPiar предоставляет публичный API для любого плагина, который сам принимает, форматирует или рассылает чат. API не привязан к KodaChat, ChatEx или конкретной реализации каналов.

## Что скачать разработчику

В релизе есть два JAR:

- `LegendAntiPiar-1.3.1-SNAPSHOT.jar` — устанавливается на сервер как обычный плагин.
- `LegendAntiPiar-API-1.3.1-SNAPSHOT.jar` — только compile-time API; его не нужно класть в папку `plugins` и не нужно включать/shade в JAR чат-плагина.

Для Gradle:

```kotlin
dependencies {
    compileOnly(files("libs/LegendAntiPiar-API-1.3.1-SNAPSHOT.jar"))
}
```

В `plugin.yml` чат-плагина:

```yaml
softdepend: [LegendAntiPiar]
```

`softdepend` обеспечивает загрузку LegendAntiPiar раньше интегрирующегося плагина, если он установлен, но не делает его обязательным.

## Получение API

Выполнить один раз в `onEnable()`:

```java
import org.bukkit.plugin.java.JavaPlugin;
import ru.legendmine.antipiar.api.ChatModerationProvider;
import ru.legendmine.antipiar.api.ChatModerationService;

public final class MyChatPlugin extends JavaPlugin {
    private ChatModerationService antiPiar; // null, если LegendAntiPiar не установлен

    @Override
    public void onEnable() {
        antiPiar = ChatModerationProvider.find(this).orElse(null);
    }
}
```

Альтернативно можно напрямую использовать Bukkit `ServicesManager` и `ChatModerationService.class`.

## Интеграция в собственный pipeline

Вызвать `moderate(...)` один раз после получения обычного текста и до форматирования/рассылки. Если `allowed()` равно `false`, отправку прекратить. LegendAntiPiar сам регистрирует инцидент и отправляет игроку уведомление с учётом cooldown.

```java
import ru.legendmine.antipiar.api.ModerationResult;

private boolean isAllowed(Player sender, String plainText) {
    if (antiPiar == null) {
        return true; // fail-open, если защитный плагин не установлен
    }

    ModerationResult result = antiPiar.moderate(
        sender.getUniqueId(),
        sender.getName(),
        plainText
    );
    return result.allowed();
}
```

После форматирования сообщения цензуру применять отдельно для каждого получателя:

```java
Component formatted = buildFormattedMessage(sender, plainText);

for (Player viewer : recipients) {
    Component visible = antiPiar == null
        ? formatted
        : antiPiar.censorFor(viewer.getUniqueId(), formatted);
    viewer.sendMessage(visible);
}
```

Это важно: нельзя один раз цензурировать общий `Component` и разослать его всем, иначе персональная настройка `/cenzyr` станет общей. `censorFor(UUID, Component)` сохраняет оформление Adventure-компонента и маскирует слова только для конкретного получателя, у которого включена цензура.

Для строковых legacy-форматтеров доступен `censorFor(UUID, String)`, но предпочтительнее Adventure `Component`.

## Пример обработчика собственного события

```java
@EventHandler
public void onCustomChat(MyChatMessageEvent event) {
    Player sender = event.getPlayer();
    String plainText = event.getPlainMessage();

    if (!isAllowed(sender, plainText)) {
        event.setCancelled(true);
        return;
    }

    Component formatted = formatter.format(sender, plainText);
    for (Player viewer : event.getRecipients()) {
        Component visible = antiPiar == null
            ? formatted
            : antiPiar.censorFor(viewer.getUniqueId(), formatted);
        viewer.sendMessage(visible);
    }
    event.setCancelled(true); // если ваш pipeline сам выполняет рассылку
}
```

Названия `MyChatMessageEvent`, `getPlainMessage()`, `getRecipients()` и `formatter` здесь иллюстративные — замените их API своего чат-плагина.

## Что делает API

- `moderate(UUID senderId, String senderName, String plainMessage)` — синхронная проверка рекламы, IP, ссылок, запрещённых фраз, повторных приглашений и ограничения новых игроков. Возвращает `ModerationResult`.
- `ModerationResult.allowed()` — разрешено ли сообщение.
- `ModerationResult.reason()` — `ModerationReason`, если сообщение отклонено.
- `censorFor(UUID viewerId, Component message)` — персональная Adventure-цензура.
- `censorFor(UUID viewerId, String message)` — персональная цензура строки.
- `isCensorshipEnabled(UUID viewerId)` — проверка персональной настройки с учётом глобального конфига.

Все методы API потокобезопасны, не выполняют SQL/HTTP и не ожидают фоновые задачи. `moderate()` можно вызывать из async pipeline. Bukkit API для отправки сообщений сторонний чат-плагин должен использовать согласно своим потоковым требованиям; сам API LegendAntiPiar этого не делает, кроме планирования уведомления заблокированному игроку на основной поток.

## Важные правила

1. Вызывайте `moderate()` ровно один раз на одно сообщение в собственном pipeline. Повторный вызов может повлиять на счётчик повторных приглашений.
2. Не вызывайте `moderate()` повторно для стандартных `AsyncChatEvent`/`AsyncPlayerChatEvent`: LegendAntiPiar проверяет их автоматически.
3. Если ваш плагин отменяет стандартное событие и после этого рассылает собственное сообщение, вызовите API в своём обработчике до рассылки.
4. Вызывайте `censorFor()` после форматирования и отдельно для каждого получателя.
5. Если API отсутствует (`antiPiar == null`), продолжайте работу без модерации — это ожидаемое поведение `softdepend`.
6. Для Redis/межсерверной рассылки применяйте `censorFor()` на каждом сервере-получателе отдельно, используя UUID конкретного игрока. Не отправляйте один уже цензурированный текст всем игрокам.

## Границы автоматического перехвата

Paper/Bukkit не предоставляет единого события для произвольных внутренних API всех чат-плагинов. Если сторонний плагин использует собственное событие, команды, Redis или напрямую вызывает `Player#sendMessage`, он должен вызвать этот API в своей точке отправки. Само наличие `softdepend` не заставляет сторонний плагин автоматически использовать модерацию.
