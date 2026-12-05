package ru.legendmine.antipiar.chat;

import ru.legendmine.antipiar.api.ModerationContext;

import java.util.Locale;
import java.util.Set;

/** Извлекает текст из команд личных сообщений и канального чата без запуска самих команд. */
public final class PrivateMessageParser {

    private PrivateMessageParser() {
    }

    public record ExtractedCommandMessage(
            String commandName,
            String message,
            ModerationContext context
    ) {
    }

    /** Обратно совместимое извлечение текста ЛС. */
    public static String extractMessage(String commandLine,
                                        Set<String> commandsWithTarget,
                                        Set<String> commandsWithoutTarget) {
        ExtractedCommandMessage extracted = extractCommand(
                commandLine, commandsWithTarget, commandsWithoutTarget, Set.of()
        );
        return extracted == null ? null : extracted.message();
    }

    /** Извлекает текст и соответствующий контекст из ЛС или чат-команд (/g, /me, /shout и т.д.). */
    public static ExtractedCommandMessage extractCommand(String commandLine,
                                                         Set<String> commandsWithTarget,
                                                         Set<String> commandsWithoutTarget,
                                                         Set<String> chatCommands) {
        if (commandLine == null || commandLine.length() < 2 || commandLine.charAt(0) != '/') {
            return null;
        }

        int commandStart = skipWhitespace(commandLine, 1);
        int commandEnd = findWhitespace(commandLine, commandStart);
        String command = commandLine.substring(commandStart, commandEnd).toLowerCase(Locale.ROOT);
        int namespaceSeparator = command.lastIndexOf(':');
        if (namespaceSeparator >= 0) {
            command = command.substring(namespaceSeparator + 1);
        }
        if (command.isEmpty()) {
            return null;
        }

        int argsStart = skipWhitespace(commandLine, commandEnd);
        if (commandsWithoutTarget.contains(command)) {
            String message = nonEmptyTail(commandLine, argsStart);
            return message == null
                    ? null
                    : new ExtractedCommandMessage(command, message, ModerationContext.privateMessage());
        }
        if (chatCommands != null && chatCommands.contains(command)) {
            String message = nonEmptyTail(commandLine, argsStart);
            return message == null
                    ? null
                    : new ExtractedCommandMessage(command, message, ModerationContext.command(command));
        }
        if (!commandsWithTarget.contains(command)) {
            return null;
        }

        // Первый аргумент /msg <ник> — адресат. Проверяем только текст после него.
        int targetEnd = findWhitespace(commandLine, argsStart);
        if (targetEnd == commandLine.length()) {
            return null;
        }
        int messageStart = skipWhitespace(commandLine, targetEnd);
        String message = nonEmptyTail(commandLine, messageStart);
        return message == null
                ? null
                : new ExtractedCommandMessage(command, message, ModerationContext.privateMessage());
    }

    private static int skipWhitespace(String value, int index) {
        int cursor = index;
        while (cursor < value.length() && Character.isWhitespace(value.charAt(cursor))) {
            cursor++;
        }
        return cursor;
    }

    private static int findWhitespace(String value, int index) {
        int cursor = index;
        while (cursor < value.length() && !Character.isWhitespace(value.charAt(cursor))) {
            cursor++;
        }
        return cursor;
    }

    private static String nonEmptyTail(String value, int index) {
        if (index >= value.length()) {
            return null;
        }
        String tail = value.substring(index).trim();
        return tail.isEmpty() ? null : tail;
    }
}
