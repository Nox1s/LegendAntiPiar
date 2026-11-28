package ru.legendmine.antipiar.chat;

import java.util.Locale;
import java.util.Set;

/** Извлекает текст из типовых команд личных сообщений без запуска и разбора самих команд. */
public final class PrivateMessageParser {

    private PrivateMessageParser() {
    }

    /**
     * Возвращает текст ЛС, null если команда не настроена или текст отсутствует.
     * Для команд с получателем пропускает первый аргумент (ник адресата).
     */
    public static String extractMessage(String commandLine,
                                        Set<String> commandsWithTarget,
                                        Set<String> commandsWithoutTarget) {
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

        int argsStart = skipWhitespace(commandLine, commandEnd);
        if (commandsWithoutTarget.contains(command)) {
            return nonEmptyTail(commandLine, argsStart);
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
        return nonEmptyTail(commandLine, messageStart);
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
