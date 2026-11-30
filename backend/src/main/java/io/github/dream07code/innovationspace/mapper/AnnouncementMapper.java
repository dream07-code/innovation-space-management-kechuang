package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.dream07code.innovationspace.entity.Announcement;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
  * announcement 表 Mapper：单表 CRUD 走 BaseMapper；两级可见性列表、带方向名的单条查询、
  * 撤回用的 FOR UPDATE 行锁与可见性依赖的两条小查询在 resources/mapper/AnnouncementMapper.xml。
  */
@Mapper
public interface AnnouncementMapper extends BaseMapper<Announcement> {

    /** 公告查询投影：direction_name 由 LEFT JOIN direction 带出，学院级时为 null。 */
    record AnnouncementView(
            Long id,
            String title,
            String content,
            Long directionId,
            String directionName,
            LocalDateTime createdAt) {}

    /**
      * 查询当前用户可见且未撤回的公告，created_at 倒序。
      *
      * @param visibleAll true 表示管理员全量可见；false 时按 scopes 过滤，scopes 为空则只剩学院级
      */
    List<AnnouncementView> selectVisible(
            @Param("limit") int limit,
            @Param("visibleAll") boolean visibleAll,
            @Param("scopes") List<Long> scopes);

    /** 按 id 查单条公告（含方向名），用于创建/撤回的响应体。 */
    AnnouncementView selectViewById(@Param("id") long id);

    /** 按 id 加行锁取整行公告，用于撤回前的权限判断与状态检查，必须在事务内调用。 */
    Announcement selectByIdForUpdate(@Param("id") long id);

    /** 方向存在性检查，发布方向级公告前用。 */
    long countDirectionById(@Param("id") long id);

    /** 学生成员所属方向，两级可见性过滤用。 */
    Long selectDirectionIdByMemberId(@Param("memberId") long memberId);
}
