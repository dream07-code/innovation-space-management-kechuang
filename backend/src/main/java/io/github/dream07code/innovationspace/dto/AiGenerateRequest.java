package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** AI 出题请求：知识点必填，难度/题型可选（题型缺省时由模型自定）。 */
public record AiGenerateRequest(
        @NotBlank(message = "topic 不能为空") @Size(max = 60, message = "topic 最长 60 字符") String topic,
        @NotBlank(message = "difficulty 不能为空")
                @Pattern(regexp = "EASY|MEDIUM|HARD", message = "difficulty 只能是 EASY、MEDIUM 或 HARD")
                String difficulty,
        @Size(max = 40, message = "category 最长 40 字符") String category,
        @Size(min = 1, max = 64, message = "requestId 长度必须在 1 到 64 之间") String requestId) {

    @Override
    public String toString() {
        return "AiGenerateRequest[topic=" + topic + ",difficulty=" + difficulty + "]";
    }
}
