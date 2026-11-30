package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 初始化锁：保证管理员初始化命令只成功执行一次。 */
@TableName("bootstrap_lock")
public class BootstrapLock implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 锁名称 */
    @TableId(value = "lock_name", type = IdType.INPUT)
    private String lockName;

    /** 加锁时间（UTC） */
    @TableField("created_at")
    private LocalDateTime createdAt;

    public String getLockName() {
        return lockName;
    }

    public void setLockName(String lockName) {
        this.lockName = lockName;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
