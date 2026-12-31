package com.template.iconpack.update;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class StrictJson {
    private static final int MAX_DEPTH = 32;

    private final String source;
    private int index;

    private StrictJson(String source) {
        this.source = source;
    }

    static String readUtf8(InputStream input, int maxBytes) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int count;
        while ((count = input.read(buffer)) != -1) {
            total += count;
            if (total > maxBytes) {
                throw new IOException("JSON 超过大小限制");
            }
            output.write(buffer, 0, count);
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(output.toByteArray()))
                    .toString();
        } catch (CharacterCodingException error) {
            throw new IOException("JSON 不是有效的 UTF-8", error);
        }
    }

    static Object parse(String json) {
        if (json == null) throw new IllegalArgumentException("JSON 不能为空");
        StrictJson parser = new StrictJson(json);
        Object value = parser.readValue(0);
        parser.skipWhitespace();
        if (parser.index != json.length()) {
            throw parser.error("JSON 末尾存在多余内容");
        }
        return value;
    }

    private Object readValue(int depth) {
        if (depth > MAX_DEPTH) throw error("JSON 嵌套过深");
        skipWhitespace();
        if (index >= source.length()) throw error("JSON 意外结束");
        char current = source.charAt(index);
        if (current == '{') return readObject(depth);
        if (current == '[') return readArray(depth);
        if (current == '"') return readString();
        if (current == 't') return readLiteral("true", Boolean.TRUE);
        if (current == 'f') return readLiteral("false", Boolean.FALSE);
        if (current == 'n') return readLiteral("null", null);
        if (current == '-' || (current >= '0' && current <= '9')) return readNumber();
        throw error("JSON 值无效");
    }

    private Map<String, Object> readObject(int depth) {
        expect('{');
        LinkedHashMap<String, Object> result = new LinkedHashMap<>();
        skipWhitespace();
        if (consume('}')) return result;
        while (true) {
            skipWhitespace();
            if (index >= source.length() || source.charAt(index) != '"') {
                throw error("JSON 对象键无效");
            }
            String key = readString();
            if (result.containsKey(key)) throw error("JSON 存在重复键: " + key);
            skipWhitespace();
            expect(':');
            result.put(key, readValue(depth + 1));
            skipWhitespace();
            if (consume('}')) return result;
            expect(',');
        }
    }

    private List<Object> readArray(int depth) {
        expect('[');
        ArrayList<Object> result = new ArrayList<>();
        skipWhitespace();
        if (consume(']')) return result;
        while (true) {
            result.add(readValue(depth + 1));
            skipWhitespace();
            if (consume(']')) return result;
            expect(',');
        }
    }

    private String readString() {
        expect('"');
        StringBuilder result = new StringBuilder();
        while (index < source.length()) {
            char current = source.charAt(index++);
            if (current == '"') return result.toString();
            if (current < 0x20) throw error("JSON 字符串包含控制字符");
            if (current != '\\') {
                result.append(current);
                continue;
            }
            if (index >= source.length()) throw error("JSON 转义不完整");
            char escaped = source.charAt(index++);
            switch (escaped) {
                case '"': result.append('"'); break;
                case '\\': result.append('\\'); break;
                case '/': result.append('/'); break;
                case 'b': result.append('\b'); break;
                case 'f': result.append('\f'); break;
                case 'n': result.append('\n'); break;
                case 'r': result.append('\r'); break;
                case 't': result.append('\t'); break;
                case 'u':
                    if (index + 4 > source.length()) throw error("JSON Unicode 转义不完整");
                    try {
                        result.append((char) Integer.parseInt(
                                source.substring(index, index + 4), 16));
                    } catch (NumberFormatException error) {
                        throw error("JSON Unicode 转义无效");
                    }
                    index += 4;
                    break;
                default:
                    throw error("JSON 转义字符无效");
            }
        }
        throw error("JSON 字符串未结束");
    }

    private Object readNumber() {
        int start = index;
        if (source.charAt(index) == '-') index++;
        if (index >= source.length()) throw error("JSON 数字无效");
        if (source.charAt(index) == '0') {
            index++;
        } else {
            readDigits();
        }
        if (index < source.length() && source.charAt(index) == '.') {
            index++;
            readDigits();
        }
        if (index < source.length() &&
                (source.charAt(index) == 'e' || source.charAt(index) == 'E')) {
            index++;
            if (index < source.length() &&
                    (source.charAt(index) == '+' || source.charAt(index) == '-')) {
                index++;
            }
            readDigits();
        }
        String text = source.substring(start, index);
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException error) {
            throw error("JSON 数字无效");
        }
    }

    private void readDigits() {
        int start = index;
        while (index < source.length()) {
            char current = source.charAt(index);
            if (current < '0' || current > '9') break;
            index++;
        }
        if (index == start) throw error("JSON 数字无效");
    }

    private Object readLiteral(String literal, Object value) {
        if (!source.startsWith(literal, index)) throw error("JSON 字面量无效");
        index += literal.length();
        return value;
    }

    private void skipWhitespace() {
        while (index < source.length()) {
            char current = source.charAt(index);
            if (current != ' ' && current != '\n' && current != '\r' && current != '\t') break;
            index++;
        }
    }

    private void expect(char expected) {
        if (index >= source.length() || source.charAt(index) != expected) {
            throw error("JSON 缺少字符 " + expected);
        }
        index++;
    }

    private boolean consume(char expected) {
        if (index < source.length() && source.charAt(index) == expected) {
            index++;
            return true;
        }
        return false;
    }

    private IllegalArgumentException error(String message) {
        return new IllegalArgumentException(message + "，位置 " + index);
    }
}
