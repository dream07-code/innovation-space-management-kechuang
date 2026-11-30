package io.github.dream07code.innovationspace.converter;

import io.github.dream07code.innovationspace.common.util.TimeFormat;
import io.github.dream07code.innovationspace.mapper.AnnouncementMapper.AnnouncementView;
import io.github.dream07code.innovationspace.vo.AnnouncementVO;
import java.util.List;

/**
  * 公告投影 record 到响应 VO 的转换：id 转十进制字符串、时间转业务时区、scope 按 directionId 派生。
  */
public final class AnnouncementConverter {

    private AnnouncementConverter() {}

    public static AnnouncementVO toVO(AnnouncementView view) {
        boolean directed = view.directionId() != null;
        return new AnnouncementVO(
                String.valueOf(view.id()),
                view.title(),
                view.content(),
                directed ? "DIRECTION" : "COLLEGE",
                directed ? String.valueOf(view.directionId()) : null,
                view.directionName(),
                TimeFormat.toOffset(view.createdAt()));
    }

    public static List<AnnouncementVO> toVOList(List<AnnouncementView> views) {
        return views.stream().map(AnnouncementConverter::toVO).toList();
    }
}
