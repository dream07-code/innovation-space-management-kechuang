package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.github.dream07code.innovationspace.entity.Member;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 人员查询。member 与 app_user 是一对一的"档案 + 登录账号"组合，
 * 统一在这张 join 视图上取数；复杂条件（列表筛选、按方向过滤负责人）写在本模块的 XML 里。
 */
@Mapper
public interface MemberMapper extends BaseMapper<Member> {

    /** 成员 + 登录账号的整行视图，列表与详情共用。 */
    record MemberRow(
            Long id,
            Long userId,
            String studentNo,
            String name,
            String major,
            String className,
            Integer grade,
            String contact,
            String role,
            Long directionId,
            String membershipStatus,
            String accountStatus,
            Boolean mustChangePassword,
            LocalDateTime joinedAt,
            LocalDateTime membershipStartedAt,
            LocalDateTime removedAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            String removalReason,
            Long version) {}

    /** 负责人的授权方向（user_id -> direction_id），批量取，避免逐行查询。 */
    record ScopeRow(Long userId, Long directionId) {}

    /** 成员的净积分（point_ledger 求和），批量取。 */
    record PointsRow(Long memberId, Long total) {}

    @Select(
            "SELECT m.id AS id, u.id AS userId, m.student_no AS studentNo, m.name AS name,"
                    + " m.major AS major, m.class_name AS className, m.grade AS grade, m.contact AS contact,"
                    + " u.role AS role, m.direction_id AS directionId, m.membership_status AS membershipStatus,"
                    + " u.status AS accountStatus, u.must_change_password AS mustChangePassword,"
                    + " m.joined_at AS joinedAt, m.membership_started_at AS membershipStartedAt,"
                    + " m.removed_at AS removedAt, m.created_at AS createdAt, m.updated_at AS updatedAt,"
                    + " m.removal_reason AS removalReason, m.version AS version"
                    + " FROM member m JOIN app_user u ON u.member_id=m.id WHERE m.id=#{id}")
    MemberRow findRow(@Param("id") long id);

    /** 详情同款查询加行锁，给改资料/管理操作用，必须在事务内调用。 */
    @Select(
            "SELECT m.id AS id, u.id AS userId, m.student_no AS studentNo, m.name AS name,"
                    + " m.major AS major, m.class_name AS className, m.grade AS grade, m.contact AS contact,"
                    + " u.role AS role, m.direction_id AS directionId, m.membership_status AS membershipStatus,"
                    + " u.status AS accountStatus, u.must_change_password AS mustChangePassword,"
                    + " m.joined_at AS joinedAt, m.membership_started_at AS membershipStartedAt,"
                    + " m.removed_at AS removedAt, m.created_at AS createdAt, m.updated_at AS updatedAt,"
                    + " m.removal_reason AS removalReason, m.version AS version"
                    + " FROM member m JOIN app_user u ON u.member_id=m.id WHERE m.id=#{id} FOR UPDATE")
    MemberRow lockRow(@Param("id") long id);

    Page<MemberRow> listRows(
            Page<MemberRow> page,
            @Param("admin") boolean admin,
            @Param("scopes") List<Long> scopes,
            @Param("direction") Long direction,
            @Param("keyword") String keyword,
            @Param("status") String status);

    Page<MemberRow> listLeaders(Page<MemberRow> page, @Param("direction") Long direction);

    List<ScopeRow> scopesFor(@Param("userIds") List<Long> userIds);

    List<PointsRow> pointsFor(@Param("memberIds") List<Long> memberIds);
}
