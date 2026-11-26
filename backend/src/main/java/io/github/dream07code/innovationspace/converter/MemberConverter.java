package io.github.dream07code.innovationspace.converter;

import io.github.dream07code.innovationspace.common.util.TimeFormat;
import io.github.dream07code.innovationspace.entity.Direction;
import io.github.dream07code.innovationspace.mapper.MemberMapper.MemberRow;
import io.github.dream07code.innovationspace.vo.DirectionVO;
import io.github.dream07code.innovationspace.vo.MemberVO;
import java.util.List;

/** 人员/方向视图组装。id 转字符串、UTC 时间转业务时区，字段顺序即接口 JSON 顺序。 */
public final class MemberConverter {

    private MemberConverter() {
    }

    public static MemberVO toVO(MemberRow row, List<String> managedDirectionIds, Long totalPoints) {
        return new MemberVO(
                String.valueOf(row.id()),
                String.valueOf(row.userId()),
                row.studentNo(),
                row.name(),
                row.major(),
                row.className(),
                row.grade(),
                row.contact(),
                row.role(),
                String.valueOf(row.directionId()),
                managedDirectionIds,
                row.membershipStatus(),
                row.accountStatus(),
                row.mustChangePassword(),
                TimeFormat.toOffset(row.joinedAt()),
                TimeFormat.toOffset(row.membershipStartedAt()),
                TimeFormat.toOffset(row.removedAt()),
                TimeFormat.toOffset(row.createdAt()),
                TimeFormat.toOffset(row.updatedAt()),
                row.removalReason(),
                totalPoints,
                row.version());
    }

    public static DirectionVO toVO(Direction direction) {
        return new DirectionVO(
                String.valueOf(direction.getId()),
                direction.getCode(),
                direction.getName(),
                direction.getEnabled());
    }
}
