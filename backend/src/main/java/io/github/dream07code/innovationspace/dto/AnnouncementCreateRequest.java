package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 发布公告请求：directionId 缺省为学院级；负责人必须携带本人所辖方向 ID。
 * id 按接口约定传十进制字符串，前导零、0 与非数字一律 400。
 */
public record AnnouncementCreateRequest(
    @NotBlank(message = "标题不能为空") @Size(max = 120, message = "标题不能超过 120 字") String title,
    @NotBlank(message = "内容不能为空") @Size(max = 2000, message = "内容不能超过 2000 字") String content,
    @Pattern(regexp = "[1-9][0-9]{0,18}", message = "directionId 必须是不带前导零的十进制整数") String directionId) {}
