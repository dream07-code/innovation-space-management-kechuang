package io.github.dream07code.innovationspace.common.util;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/**
 * 实体里 JSON 列的读写工具。MySQL 的 JSON 列在实体里统一按 {@code String} 存，
 * 需要结构化数据时再在这里解析，避免给每张表都配一个 TypeHandler。
 *
 * <p>{@link JsonMapper} 构建一次全局复用：它是线程安全的，没必要每个服务各建一个。
 */
public final class Jsons {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private Jsons() {
    }

    public static String toJson(Object value) {
        return MAPPER.writeValueAsString(value);
    }

    public static <T> T fromJson(String json, Class<T> type) {
        return json == null ? null : MAPPER.readValue(json, type);
    }

    public static <T> T fromJson(String json, TypeReference<T> type) {
        return json == null ? null : MAPPER.readValue(json, type);
    }

    /** JSON 列按字符串数组读出来，题目允许语言、标签这类列都用它。 */
    public static List<String> toStringList(String json) {
        return json == null ? List.of() : MAPPER.readValue(json, new TypeReference<List<String>>() {
        });
    }

    public static JsonNode readTree(String json) {
        return json == null ? null : MAPPER.readTree(json);
    }
}
