package io.github.dream07code.innovationspace.ai;

/**
 * 解析大模型返回的正文。
 *
 * <p>不少 OpenAI 兼容服务会把 JSON 包在 ```json 围栏里，或者前后带一句「好的，结果如下」。
 * 直接 {@code readTree} 会解析失败，所以统一在解析前剥掉围栏、取最外层的对象字面量。
 * 对本来就是纯 JSON 的返回不做任何改动。
 */
public final class AiResponseText {

    private AiResponseText() {
    }

    public static String unwrapJson(String content) {
        if (content == null) return "";
        String text = content.strip();
        if (text.startsWith("```")) {
            int firstLineEnd = text.indexOf('\n');
            if (firstLineEnd > 0) {
                text = text.substring(firstLineEnd + 1);
            }
            int fence = text.lastIndexOf("```");
            if (fence >= 0) {
                text = text.substring(0, fence);
            }
            text = text.strip();
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            text = text.substring(start, end + 1);
        }
        return text;
    }
}
