package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.dream07code.innovationspace.entity.Report;
import org.apache.ibatis.annotations.Mapper;

/**
 * 日报/周报。通用 CRUD 走 BaseMapper；报告列表的范围过滤等复杂 SQL 由报告模块按需补充，
 * 旧的 Map 版查询暂留给未迁移的服务，迁完即删。
 */
@Mapper
public interface ReportMapper extends BaseMapper<Report> {
}
