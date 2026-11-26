package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.converter.MemberConverter;
import io.github.dream07code.innovationspace.mapper.DirectionMapper;
import io.github.dream07code.innovationspace.vo.DirectionVO;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 七个方向的公开目录（登录即可读），按 id 稳定排序。 */
@RestController
@RequestMapping("/api/v1/directions")
public class DirectionController {

    private final DirectionMapper directions;

    public DirectionController(DirectionMapper directions) {
        this.directions = directions;
    }

    @GetMapping
    public ApiResponse<List<DirectionVO>> list() {
        return ApiResponse.success(directions.selectList(Wrappers.<io.github.dream07code.innovationspace.entity.Direction>lambdaQuery()
                        .orderByAsc(io.github.dream07code.innovationspace.entity.Direction::getId))
                .stream()
                .map(MemberConverter::toVO)
                .toList());
    }

    @GetMapping("/{directionId}")
    public ApiResponse<DirectionVO> get(@PathVariable long directionId) {
        var direction = directions.selectById(directionId);
        if (direction == null) {
            throw ApiException.notFound();
        }
        return ApiResponse.success(MemberConverter.toVO(direction));
    }
}
