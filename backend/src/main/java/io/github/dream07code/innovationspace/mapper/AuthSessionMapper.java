package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.dream07code.innovationspace.entity.AuthSession;
import org.apache.ibatis.annotations.Mapper;

/** auth_session 表的 MyBatis-Plus 通用 Mapper。 */
@Mapper
public interface AuthSessionMapper extends BaseMapper<AuthSession> {}
