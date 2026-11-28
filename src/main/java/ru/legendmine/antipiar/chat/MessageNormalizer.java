package ru.legendmine.antipiar.chat;

import java.text.Normalizer;
import java.util.Locale;

/** Локальная Unicode-нормализация без Bukkit API и без регулярных выражений в цикле по символам. */
public final class MessageNormalizer {

    public String normalize(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }

        String normalized = Normalizer.normalize(input, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        StringBuilder result = new StringBuilder(normalized.length());
        for (int offset = 0; offset < normalized.length(); ) {
            int codePoint = normalized.codePointAt(offset);
            offset += Character.charCount(codePoint);
            int type = Character.getType(codePoint);
            if (type == Character.FORMAT || type == Character.SURROGATE
                    || type == Character.NON_SPACING_MARK
                    || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK) {
                continue;
            }
            if (type == Character.CONTROL) {
                result.append(' ');
                continue;
            }
            if (type == Character.DECIMAL_DIGIT_NUMBER) {
                int digit = Character.digit(codePoint, 10);
                if (digit >= 0) {
                    result.append((char) ('0' + digit));
                    continue;
                }
            }
            result.appendCodePoint(codePoint);
        }
        return result.toString();
    }

    /** Складывает похожие символы и leetspeak для поиска рекламных ключевых слов. */
    public String foldLookalikes(String input) {
        return fold(input, true);
    }

    /** Нормализация адресов без преобразования цифр: цифры являются валидной частью домена. */
    public String foldAddressLookalikes(String input) {
        return fold(input, false);
    }

    private String fold(String input, boolean foldLeetDigits) {
        StringBuilder result = new StringBuilder(input.length());
        for (int offset = 0; offset < input.length(); ) {
            int codePoint = input.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (codePoint == 'р' && offset < input.length()) {
                int next = input.codePointAt(offset);
                if (next == 'ф') {
                    result.append("рф");
                    offset += Character.charCount(next);
                    continue;
                }
                // Частый обход: русское «ру» вместо доменного окончания .ru.
                if (next == 'у') {
                    result.append("ru");
                    offset += Character.charCount(next);
                    continue;
                }
            }
            result.appendCodePoint(switch (codePoint) {
                case 'а' -> 'a';
                case 'в' -> 'b';
                case 'е', 'ё' -> 'e';
                case 'к' -> 'k';
                case 'м' -> 'm';
                case 'н' -> 'h';
                case 'о' -> 'o';
                case 'р' -> 'p';
                case 'с' -> 'c';
                case 'т' -> 't';
                case 'у' -> 'y';
                case 'х' -> 'x';
                case 'з' -> 'z';
                case '0' -> foldLeetDigits ? 'o' : '0';
                case '1' -> foldLeetDigits ? 'i' : '1';
                case '3' -> foldLeetDigits ? 'e' : '3';
                case '4' -> foldLeetDigits ? 'a' : '4';
                case '5' -> foldLeetDigits ? 's' : '5';
                case '7' -> foldLeetDigits ? 't' : '7';
                case '2' -> foldLeetDigits ? 'z' : '2';
                case '8' -> foldLeetDigits ? 'b' : '8';
                case '@' -> 'a';
                case '$' -> 's';
                case '|' -> 'i';
                case 'і', 'ӏ', 'ı' -> 'i';
                case 'ј' -> 'j';
                case 'ѕ', 'σ' -> 's';
                case 'ԁ' -> 'd';
                case 'α' -> 'a';
                case 'β' -> 'b';
                case 'ε' -> 'e';
                case 'ι' -> 'i';
                case 'κ' -> 'k';
                case 'ο' -> 'o';
                case 'ρ' -> 'p';
                case 'τ' -> 't';
                case 'χ' -> 'x';
                default -> codePoint;
            });
        }
        return result.toString();
    }



}
