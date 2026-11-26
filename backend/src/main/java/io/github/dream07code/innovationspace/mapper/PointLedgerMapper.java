package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.entity.PointLedger;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 积分流水。通用 CRUD 走 BaseMapper；排行/汇总类的复杂统计 SQL 由积分模块按需补充，
 * 旧的 Map 版查询暂留给未迁移的服务，迁完即删。
 */
@Mapper
public interface PointLedgerMapper extends BaseMapper<PointLedger> {
}
