package me.panhaskins.itemLimiter.util;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/**
 * Converts legacy {@code &} codes, {@code &#RRGGBB}, {@code {#RRGGBB>}gradients{#RRGGBB<}}
 * and MiniMessage tags into a vanilla {@link Component} (via Adventure JSON).
 */
public final class Messager {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final GsonComponentSerializer GSON = GsonComponentSerializer.gson();

    private static final Map<Character, String> COLOUR_MAP = Map.ofEntries(
            Map.entry('0', "<black>"),          Map.entry('8', "<dark_gray>"),
            Map.entry('1', "<dark_blue>"),      Map.entry('9', "<blue>"),
            Map.entry('2', "<dark_green>"),     Map.entry('a', "<green>"),
            Map.entry('3', "<dark_aqua>"),      Map.entry('b', "<aqua>"),
            Map.entry('4', "<dark_red>"),       Map.entry('c', "<red>"),
            Map.entry('5', "<dark_purple>"),    Map.entry('d', "<light_purple>"),
            Map.entry('6', "<gold>"),           Map.entry('e', "<yellow>"),
            Map.entry('7', "<gray>"),           Map.entry('f', "<white>")
    );

    private static final Map<Character, String> DECORATION_MAP = Map.ofEntries(
            Map.entry('k', "obfuscated"),
            Map.entry('l', "bold"),
            Map.entry('m', "strikethrough"),
            Map.entry('n', "underlined"),
            Map.entry('o', "italic")
    );

    private Messager() {}

    /** Translates legacy codes, hex, gradient shortcodes and MiniMessage tags into a vanilla component. */
    public static Component translate(String message) {
        if (message == null || message.isEmpty()) return Component.empty();
        net.kyori.adventure.text.Component adventure;
        try {
            adventure = MINI_MESSAGE.deserialize(translateFormats(message));
        } catch (Exception e) {
            return Component.literal(message);
        }
        JsonElement json = GSON.serializeToTree(adventure);
        return ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, json)
                .result().orElseGet(() -> Component.literal(message));
    }

    private static String translateFormats(String input) {
        boolean hasLegacy = input.indexOf('&') >= 0 || input.indexOf('§') >= 0;
        boolean hasBrace  = input.indexOf('{') >= 0;
        if (!hasLegacy && !hasBrace) return input;

        char[] chars = input.toCharArray();
        int len = chars.length;
        StringBuilder out = new StringBuilder(len + 32);
        Deque<String> decorStack = new ArrayDeque<>();

        // Gradient state (lazy-initialized on first gradient token)
        boolean gradOpen = false;
        StringBuilder gradBuf = null;
        List<String> gradColors = null;

        for (int i = 0; i < len; i++) {
            char c = chars[i];
            StringBuilder target = gradOpen ? gradBuf : out;

            // 1. Skip MiniMessage tags verbatim
            if (c == '<' && i + 1 < len && isMiniMessageTagStart(chars[i + 1])) {
                int end = findTagEnd(chars, i, len);
                if (end > i) {
                    target.append(chars, i, end - i + 1);
                    i = end;
                    continue;
                }
            }

            // 2. Brace patterns: {#RRGGBB...}
            if (c == '{' && i + 8 < len && chars[i + 1] == '#' && isHexSequence(chars, i + 2, 6)) {
                int afterHex = i + 8;

                // {#RRGGBB} plain brace hex color
                if (afterHex < len && chars[afterHex] == '}') {
                    closeDecorations(decorStack, target);
                    target.append("<#").append(chars, i + 2, 6).append('>');
                    i = afterHex;
                    continue;
                }

                // {#RRGGBB>} gradient start
                if (afterHex + 1 < len && chars[afterHex] == '>' && chars[afterHex + 1] == '}') {
                    if (gradOpen) {
                        out.append("{#").append(gradColors.getFirst()).append('>').append(gradBuf);
                    }
                    gradOpen = true;
                    if (gradColors == null) gradColors = new ArrayList<>(4); else gradColors.clear();
                    if (gradBuf == null) gradBuf = new StringBuilder(); else gradBuf.setLength(0);
                    gradColors.add(lowercaseHex(chars, i + 2));
                    i = afterHex + 1;
                    continue;
                }

                // {#RRGGBB<} gradient end
                if (afterHex + 1 < len && chars[afterHex] == '<' && chars[afterHex + 1] == '}') {
                    if (gradOpen) {
                        gradColors.add(lowercaseHex(chars, i + 2));
                        out.append("<gradient:#")
                                .append(String.join(":#", gradColors))
                                .append('>')
                                .append(gradBuf)
                                .append("</gradient>");
                        gradOpen = false;
                    } else {
                        target.append(chars, i, afterHex + 2 - i);
                    }
                    i = afterHex + 1;
                    continue;
                }

                // {#RRGGBB<>} gradient midpoint
                if (afterHex + 2 < len && chars[afterHex] == '<'
                        && chars[afterHex + 1] == '>' && chars[afterHex + 2] == '}') {
                    if (gradOpen) {
                        gradColors.add(lowercaseHex(chars, i + 2));
                    } else {
                        target.append(chars, i, afterHex + 3 - i);
                    }
                    i = afterHex + 2;
                    continue;
                }
            }

            // 3. Legacy &/§ codes
            if ((c == '&' || c == '§') && i + 1 < len) {
                char code = Character.toLowerCase(chars[i + 1]);

                // &#RRGGBB / §#RRGGBB simple hex
                if (code == '#' && i + 7 < len && isHexSequence(chars, i + 2, 6)) {
                    closeDecorations(decorStack, target);
                    target.append("<#").append(chars, i + 2, 6).append('>');
                    i += 7;
                    continue;
                }

                // &x&R&R&G&G&B&B Spigot-style hex
                if (code == 'x' && i + 13 < len) {
                    StringBuilder hex = new StringBuilder(6);
                    boolean valid = true;
                    for (int j = 0; j < 6; j++) {
                        char prefix = chars[i + 2 + j * 2];
                        char digit  = chars[i + 3 + j * 2];
                        if ((prefix != '&' && prefix != '§') || Character.digit(digit, 16) < 0) {
                            valid = false;
                            break;
                        }
                        hex.append(digit);
                    }
                    if (valid) {
                        closeDecorations(decorStack, target);
                        target.append("<#").append(hex).append('>');
                        i += 13;
                        continue;
                    }
                }

                // Named colour
                String colour = COLOUR_MAP.get(code);
                if (colour != null) {
                    closeDecorations(decorStack, target);
                    target.append(colour);
                    i++;
                    continue;
                }

                // Decoration
                String deco = DECORATION_MAP.get(code);
                if (deco != null) {
                    target.append('<').append(deco).append('>');
                    decorStack.push(deco);
                    i++;
                    continue;
                }

                // Reset
                if (code == 'r') {
                    closeDecorations(decorStack, target);
                    target.append("<reset>");
                    i++;
                    continue;
                }
            }

            target.append(c);
        }

        // Unclosed gradient, restore as literal text
        if (gradOpen) {
            out.append("{#").append(gradColors.getFirst()).append('>').append(gradBuf);
        }

        closeDecorations(decorStack, out);
        return out.toString();
    }

    private static boolean isMiniMessageTagStart(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                || c == '/' || c == '!' || c == '#';
    }

    private static int findTagEnd(char[] chars, int start, int len) {
        for (int i = start + 1; i < len; i++) {
            char c = chars[i];
            if (c == '\'' || c == '"') {
                char quote = c;
                for (i++; i < len; i++) {
                    if (chars[i] == '\\' && i + 1 < len) { i++; continue; }
                    if (chars[i] == quote) break;
                }
            } else if (c == '>') {
                return i;
            }
        }
        return -1;
    }

    private static boolean isHexSequence(char[] chars, int start, int count) {
        for (int j = 0; j < count; j++) {
            if (Character.digit(chars[start + j], 16) < 0) return false;
        }
        return true;
    }

    private static String lowercaseHex(char[] chars, int start) {
        char[] hex = new char[6];
        for (int j = 0; j < 6; j++) {
            hex[j] = Character.toLowerCase(chars[start + j]);
        }
        return new String(hex);
    }

    private static void closeDecorations(Deque<String> decorations, StringBuilder builder) {
        while (!decorations.isEmpty()) {
            builder.append("</").append(decorations.pop()).append('>');
        }
    }

}
