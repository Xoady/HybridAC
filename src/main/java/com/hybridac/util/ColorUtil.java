package com.hybridac.util;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ColorUtil {

    private static final Pattern AMPERSAND_HEX = Pattern.compile("(?i)&#([0-9a-f]{6})");
    private static final Pattern MINI_HEX = Pattern.compile("(?i)<#([0-9a-f]{6})>");
    private static final Pattern MINI_CLOSE_HEX = Pattern.compile("(?i)</#([0-9a-f]{6})>");
    private static final String LEGACY_CODES = "0123456789AaBbCcDdEeFfKkLlMmNnOoRrXx";

    private ColorUtil() {
    }

    public static String colorize(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String resolved = replaceHex(input, MINI_HEX);
        resolved = replaceHex(resolved, AMPERSAND_HEX);
        resolved = MINI_CLOSE_HEX.matcher(resolved).replaceAll(Matcher.quoteReplacement("§r"));
        resolved = resolved.replace("<reset>", "§r");
        return translateAmpersandCodes(resolved);
    }

    public static String colorize(String input, Map<String, String> placeholders) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String resolved = input;
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            resolved = resolved.replace("%" + entry.getKey() + "%", entry.getValue());
        }
        return colorize(resolved);
    }

    private static String replaceHex(String input, Pattern pattern) {
        Matcher matcher = pattern.matcher(input);
        StringBuffer output = new StringBuffer();
        while (matcher.find()) {
            matcher.appendReplacement(output, Matcher.quoteReplacement(toLegacyHex(matcher.group(1))));
        }
        matcher.appendTail(output);
        return output.toString();
    }

    private static String toLegacyHex(String hex) {
        StringBuilder builder = new StringBuilder("§x");
        for (char character : hex.toUpperCase().toCharArray()) {
            builder.append('§').append(character);
        }
        return builder.toString();
    }

    private static String translateAmpersandCodes(String input) {
        char[] characters = input.toCharArray();
        for (int i = 0; i < characters.length - 1; i++) {
            if (characters[i] == '&' && LEGACY_CODES.indexOf(characters[i + 1]) >= 0) {
                characters[i] = '§';
            }
        }
        return new String(characters);
    }
}
