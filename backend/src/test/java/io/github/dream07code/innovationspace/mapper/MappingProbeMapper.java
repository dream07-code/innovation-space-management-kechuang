package io.github.dream07code.innovationspace.mapper;

import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 只给映射探针测试用：验证 XML 列别名能否直接映射到 record。 */
@Mapper
public interface MappingProbeMapper {

    record Summary(Long id, String title, String status, LocalDateTime startAt, String directionName) {}

    Summary selectSummary(@Param("id") long id);
}
