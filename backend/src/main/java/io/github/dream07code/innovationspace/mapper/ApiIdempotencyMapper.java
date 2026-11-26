package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.dream07code.innovationspace.entity.ApiIdempotency;
import org.apache.ibatis.annotations.Mapper;

/** api_idempotency 表的 MyBatis-Plus 通用 Mapper。 */
@Mapper
public interface ApiIdempotencyMapper extends BaseMapper<ApiIdempotency> {}
