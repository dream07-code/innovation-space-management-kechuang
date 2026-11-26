package io.github.dream07code.innovationspace.security;

import io.github.dream07code.innovationspace.common.api.ApiResponse;
import io.github.dream07code.innovationspace.common.api.ErrorCode;
import io.github.dream07code.innovationspace.common.exception.ApiException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 写命令的幂等执行器：同一个用户、同一个接口、同一个 Idempotency-Key，24 小时内只真正执行一次，
 * 之后的重复请求直接返回第一次存下来的响应。
 *
 * <p>执行和记录在同一个数据库事务里：业务写入成功但记录失败会整体回滚，不会出现"做了却查不到"的情况。
 */
@Service
public class IdempotencyService {

    /** 旧式返回（JSON 字符串），只给还没迁到 VO 的命令用，迁完即删。 */
    public record StoredResponse(int status, String body) {}

    private static final long RETENTION_SECONDS = 24 * 3600L;

    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final JsonMapper json;
    private final TransactionTemplate tx;

    public IdempotencyService(
            JdbcTemplate jdbc, Clock clock, PlatformTransactionManager manager, JsonMapper json) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.json = json;
        this.tx = new TransactionTemplate(manager);
        // 幂等键查重走「唯一索引精确匹配」，不需要间隙锁。默认 REPEATABLE READ 下，
        // SELECT ... FOR UPDATE 命中空区间会加间隙锁：几十名学生同时交卷时，不同幂等键
        // 之间也会互相锁等待甚至死锁。改用 READ COMMITTED 只锁命中的记录。
        this.tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * 执行一个带幂等键的命令。{@code operation} 在本方法开启的事务里运行，不需要再自己加事务。
     *
     * @param request 请求对象，只用来算摘要：同一个键但请求体不同，视为幂等冲突
     */
    public <T> IdempotentResponse<T> execute(
            SessionPrincipal actor,
            String method,
            String path,
            String key,
            Object request,
            Supplier<IdempotentResponse<T>> operation) {
        Outcome outcome = run(actor, method, path, key, json.writeValueAsString(request), () -> {
            IdempotentResponse<T> result = operation.get();
            return new Outcome(result.status(), json.writeValueAsString(result.body()));
        });
        // 首次执行和重放走同一条路：都从存下来的 JSON 读回，保证两次响应字节级一致。
        @SuppressWarnings("unchecked")
        ApiResponse<T> body = (ApiResponse<T>) (Object) json.readTree(outcome.bodyJson());
        return new IdempotentResponse<>(outcome.status(), body);
    }

    /** 旧式入口：请求体和响应都是已经序列化好的 JSON 字符串。 */
    public StoredResponse executeLegacy(
            SessionPrincipal actor,
            String method,
            String path,
            String key,
            String requestJson,
            Supplier<StoredResponse> operation) {
        Outcome outcome = run(actor, method, path, key, requestJson, () -> {
            StoredResponse result = operation.get();
            return new Outcome(result.status(), result.body());
        });
        return new StoredResponse(outcome.status(), outcome.bodyJson());
    }

    private record Outcome(int status, String bodyJson) {}

    private Outcome run(
            SessionPrincipal actor,
            String method,
            String path,
            String key,
            String requestJson,
            Supplier<Outcome> operation) {
        if (key == null || !UUID.fromString(key).toString().equalsIgnoreCase(key)) {
            throw new ApiException(400, ErrorCode.INVALID_REQUEST);
        }
        String digest = RequestDigest.digest(requestJson);
        try {
            return tx.execute(status -> {
                // 顺手把账号状态再核一遍：被禁用或已改密的会话即使在幂等窗口内也不能继续写。
                var user = jdbc.queryForMap(
                        "SELECT status,auth_revision FROM app_user WHERE id=? FOR UPDATE",
                        actor.userId());
                if (!"ENABLED".equals(user.get("status"))
                        || ((Number) user.get("auth_revision")).longValue() != actor.authRevision()) {
                    throw new ApiException(401, ErrorCode.UNAUTHORIZED);
                }
                var rows = jdbc.queryForList(
                        "SELECT * FROM api_idempotency WHERE actor_user_id=? AND http_method=? AND"
                                + " normalized_path=? AND idempotency_key=? FOR UPDATE",
                        actor.userId(),
                        method,
                        path,
                        key);
                if (!rows.isEmpty()) {
                    var row = rows.getFirst();
                    if (expiresAt(row).isAfter(clock.instant())) {
                        return replayOf(row, digest);
                    }
                    jdbc.update("DELETE FROM api_idempotency WHERE id=?", row.get("id"));
                }
                Outcome result = operation.get();
                Instant now = clock.instant();
                jdbc.update(
                        "INSERT INTO"
                                + " api_idempotency(actor_user_id,http_method,normalized_path,idempotency_key,request_digest,response_status,response_body,created_at,expires_at)"
                                + " VALUES (?,?,?,?,UNHEX(?),?,?,?,?)",
                        actor.userId(),
                        method,
                        path,
                        key,
                        digest,
                        result.status(),
                        result.bodyJson(),
                        Timestamp.from(now),
                        Timestamp.from(now.plusSeconds(RETENTION_SECONDS)));
                return result;
            });
        } catch (DuplicateKeyException race) {
            // 同键并发：READ COMMITTED 下两个请求都可能穿过上面的查询，先提交者写入成功，
            // 后者在插入唯一键时才失败。此时事务已整体回滚（业务副作用不会重复），
            // 直接重放先写入方保存的响应即可。
            return replay(actor, method, path, key, digest);
        }
    }

    /** 同键并发落败后重放已提交的结果；找不到则按幂等冲突处理。 */
    private Outcome replay(SessionPrincipal actor, String method, String path, String key, String digest) {
        var rows = jdbc.queryForList(
                "SELECT * FROM api_idempotency WHERE actor_user_id=? AND http_method=? AND"
                        + " normalized_path=? AND idempotency_key=?",
                actor.userId(),
                method,
                path,
                key);
        if (rows.isEmpty()) {
            throw new ApiException(409, ErrorCode.IDEMPOTENCY_CONFLICT);
        }
        return replayOf(rows.getFirst(), digest);
    }

    private Outcome replayOf(Map<String, Object> row, String digest) {
        if (!Arrays.equals((byte[]) row.get("request_digest"), HexFormat.of().parseHex(digest))) {
            throw new ApiException(409, ErrorCode.IDEMPOTENCY_CONFLICT);
        }
        Object body = row.get("response_body");
        String raw = body instanceof byte[] bytes
                ? new String(bytes, java.nio.charset.StandardCharsets.UTF_8)
                : String.valueOf(body);
        // 统一成结构化 JSON 再输出，避免历史上被二次序列化的字符串响应。
        return new Outcome(
                ((Number) row.get("response_status")).intValue(), json.writeValueAsString(json.readTree(raw)));
    }

    private static Instant expiresAt(Map<String, Object> row) {
        Object expiry = row.get("expires_at");
        if (expiry instanceof Timestamp timestamp) {
            return timestamp.toInstant();
        }
        if (expiry instanceof LocalDateTime local) {
            return local.toInstant(ZoneOffset.UTC);
        }
        return (Instant) expiry;
    }
}
