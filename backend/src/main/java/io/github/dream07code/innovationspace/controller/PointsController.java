package io.github.dream07code.innovationspace.controller;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.PageResult;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.security.CurrentUser;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.service.PointLedgerService;
import io.github.dream07code.innovationspace.service.RankingService;
import io.github.dream07code.innovationspace.vo.MyRankingVO;
import io.github.dream07code.innovationspace.vo.PointEntryVO;
import io.github.dream07code.innovationspace.vo.PointsSummaryVO;
import io.github.dream07code.innovationspace.vo.RankingPageVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 积分查询与排行榜。/points/me 只对学生开放；ledger 由服务层做范围授权。 */
@RestController
@RequestMapping("/api/v1")
public class PointsController {

    private final PointLedgerService points;
    private final RankingService rankings;

    public PointsController(PointLedgerService points, RankingService rankings) {
        this.points = points;
        this.rankings = rankings;
    }

    @GetMapping("/points/me")
    public ApiResponse<PointsSummaryVO> myPoints(
            @RequestParam(required = false) String month, @CurrentUser SessionPrincipal actor) {
        if (actor.memberId() == null) {
            throw new ApiException(403, ErrorCode.FORBIDDEN);
        }
        return ApiResponse.success(points.summary(actor.memberId(), month));
    }

    @GetMapping("/points/ledger")
    public ApiResponse<PageResult<PointEntryVO>> ledger(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) String month,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(points.ledger(actor, memberId, month, page, size));
    }

    @GetMapping("/rankings/overall")
    public ApiResponse<RankingPageVO> overall(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "ALL_TIME") String period,
            @RequestParam(required = false) String month) {
        return ApiResponse.success(rankings.overall(page, size, period, month));
    }

    @GetMapping("/rankings/directions/{directionId}")
    public ApiResponse<RankingPageVO> byDirection(
            @PathVariable long directionId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "ALL_TIME") String period,
            @RequestParam(required = false) String month) {
        return ApiResponse.success(rankings.byDirection(directionId, page, size, period, month));
    }

    @GetMapping("/rankings/me")
    public ApiResponse<MyRankingVO> myRanking(
            @RequestParam(defaultValue = "ALL_TIME") String period,
            @RequestParam(required = false) String month,
            @CurrentUser SessionPrincipal actor) {
        return ApiResponse.success(rankings.myRanking(actor, period, month));
    }
}
