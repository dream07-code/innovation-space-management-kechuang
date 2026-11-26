package io.github.dream07code.innovationspace.vo;

import java.util.List;

/**
 * 公告列表响应：与旧接口一致只有 items 与 total（无分页参数），total 为本次实际返回条数。
 */
public record AnnouncementListVO(List<AnnouncementVO> items, long total) {}
