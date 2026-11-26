package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 建号请求：学生账号只能由负责人或管理员创建，不开放自注册。 */
public record MemberCreateRequest(
        @NotBlank(message = "学号不能为空")
                @Size(max = 32, message = "学号最长 32 字符")
                @Pattern(regexp = "[A-Za-z0-9_-]+", message = "学号只能是字母、数字、下划线或连字符")
                String studentNo,
        @NotBlank(message = "姓名不能为空") @Size(max = 64, message = "姓名最长 64 字符") String name,
        @Size(max = 100, message = "专业最长 100 字符") String major,
        @Size(max = 100, message = "班级最长 100 字符") String className,
        @Min(value = 1900, message = "年级必须在 1900 到 2200 之间")
                @Max(value = 2200, message = "年级必须在 1900 到 2200 之间")
                Integer grade,
        @Size(max = 100, message = "联系方式最长 100 字符") String contact,
        @NotNull(message = "方向不能为空") Long directionId) {

    @Override
    public String toString() {
        return "MemberCreateRequest[studentNo=" + studentNo + ",name=" + name + "]";
    }
}
