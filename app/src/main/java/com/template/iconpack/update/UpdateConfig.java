package com.template.iconpack.update;

import android.content.Context;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class UpdateConfig {
    private static final String ASSET_NAME = "iconpack-update.json";
    private static final int MAX_BYTES = 512 * 1024;
    private static final UpdateConfig EMPTY =
            new UpdateConfig(Collections.emptyList());

    private final List<UpdateSourceConfig> sources;

    private UpdateConfig(List<UpdateSourceConfig> sources) {
        this.sources = Collections.unmodifiableList(new ArrayList<>(sources));
    }

    public static UpdateConfig load(Context context) {
        try (InputStream input = context.getApplicationContext()
                .getAssets().open(ASSET_NAME)) {
            return fromJson(StrictJson.readUtf8(input, MAX_BYTES));
        } catch (Exception ignored) {
            return EMPTY;
        }
    }

    public static UpdateConfig fromJson(String json) throws UpdateException {
        try {
            Object root = StrictJson.parse(json);
            Map<String, Object> rootObject = object(root, "更新配置");
            requireKeys(rootObject, setOf("schemaVersion", "sources"));
            int schemaVersion = integer(rootObject.get("schemaVersion"), "schemaVersion");
            if (schemaVersion != 1) throw new UpdateException("schema", "不支持的更新配置版本");

            Object sourcesValue = rootObject.get("sources");
            if (!(sourcesValue instanceof List)) {
                throw new UpdateException("sources", "sources 必须是数组");
            }
            List<UpdateSourceConfig> result = new ArrayList<>();
            Set<String> platforms = new HashSet<>();
            Set<UpdateSourceConfig> exact = new HashSet<>();
            for (Object item : (List<?>) sourcesValue) {
                Map<String, Object> source = object(item, "更新源");
                requireKeys(source, setOf("platform", "owner", "repo"));
                UpdateSourceConfig config = new UpdateSourceConfig(
                        string(source.get("platform"), "platform"),
                        string(source.get("owner"), "owner"),
                        string(source.get("repo"), "repo")
                );
                if (!config.isValid()) {
                    throw new UpdateException("source", "更新源格式无效");
                }
                if (exact.add(config)) {
                    if (!platforms.add(config.getPlatform())) {
                        throw new UpdateException("source", "同一平台只能配置一个仓库");
                    }
                    result.add(config);
                }
            }
            return result.isEmpty() ? EMPTY : new UpdateConfig(result);
        } catch (UpdateException error) {
            throw error;
        } catch (RuntimeException error) {
            throw new UpdateException("config", "更新配置无效", error);
        }
    }

    public boolean hasSources() {
        return !sources.isEmpty();
    }

    public List<UpdateSourceConfig> getSources() {
        return sources;
    }

    private static Map<String, Object> object(Object value, String label) throws UpdateException {
        if (!(value instanceof Map)) throw new UpdateException("json", label + " 必须是对象");
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) value;
        return result;
    }

    private static void requireKeys(Map<String, Object> object, Set<String> expected)
            throws UpdateException {
        if (!object.keySet().equals(expected)) {
            throw new UpdateException("json", "JSON 字段不符合当前协议");
        }
    }

    private static String string(Object value, String field) throws UpdateException {
        if (!(value instanceof String)) {
            throw new UpdateException("json", field + " 必须是字符串");
        }
        return (String) value;
    }

    private static int integer(Object value, String field) throws UpdateException {
        if (!(value instanceof BigDecimal)) {
            throw new UpdateException("json", field + " 必须是整数");
        }
        try {
            return ((BigDecimal) value).intValueExact();
        } catch (ArithmeticException error) {
            throw new UpdateException("json", field + " 超出整数范围", error);
        }
    }

    private static Set<String> setOf(String... values) {
        Set<String> result = new HashSet<>();
        Collections.addAll(result, values);
        return result;
    }
}
