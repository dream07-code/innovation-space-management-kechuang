package io.github.dream07code.innovationspace.vo;

/** 方向（七选一）。enabled=false 表示已停用，不能再建号/发公告。 */
public record DirectionVO(String id, String code, String name, Boolean enabled) {
}
