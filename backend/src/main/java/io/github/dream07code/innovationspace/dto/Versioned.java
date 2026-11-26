package io.github.dream07code.innovationspace.dto;

/** 带乐观锁版本号的管理操作请求；adminAction 统一做版本校验与行锁。 */
public interface Versioned {

    Long version();
}
