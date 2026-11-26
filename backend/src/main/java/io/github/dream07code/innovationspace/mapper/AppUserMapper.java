package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.dream07code.innovationspace.entity.AppUser;
import org.apache.ibatis.annotations.Mapper;

/** app_user 表的 MyBatis-Plus 通用 Mapper。 */
@Mapper
public interface AppUserMapper extends BaseMapper<AppUser> {}
