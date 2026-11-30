package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 积分流水：每一笔积分变动的来源、业务生效时间与事件键。 */
@TableName("point_ledger")
public class PointLedger implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 成员 id */
    @TableField("member_id")
    private Long memberId;

    /** 关联报告 id */
    @TableField("report_id")
    private Long reportId;

    /** 关联报告版本 id */
    @TableField("report_version_id")
    private Long reportVersionId;

    /** 积分变动值（正加负减） */
    @TableField("delta")
    private Integer delta;

    /** 变动来源 SUBMISSION_BASE/AI_ADJUSTMENT/MANUAL_ADJUSTMENT/REVERSAL/ASSESSMENT_REWARD */
    @TableField("source")
    private String source;

    /** 业务生效时间（UTC） */
    @TableField("business_effective_at")
    private LocalDateTime businessEffectiveAt;

    /** 入账时间（UTC） */
    @TableField("recorded_at")
    private LocalDateTime recordedAt;

    /** 积分规则版本 */
    @TableField("rule_version")
    private String ruleVersion;

    /** 幂等事件键 */
    @TableField("event_key")
    private String eventKey;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getMemberId() {
        return memberId;
    }

    public void setMemberId(Long memberId) {
        this.memberId = memberId;
    }

    public Long getReportId() {
        return reportId;
    }

    public void setReportId(Long reportId) {
        this.reportId = reportId;
    }

    public Long getReportVersionId() {
        return reportVersionId;
    }

    public void setReportVersionId(Long reportVersionId) {
        this.reportVersionId = reportVersionId;
    }

    public Integer getDelta() {
        return delta;
    }

    public void setDelta(Integer delta) {
        this.delta = delta;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public LocalDateTime getBusinessEffectiveAt() {
        return businessEffectiveAt;
    }

    public void setBusinessEffectiveAt(LocalDateTime businessEffectiveAt) {
        this.businessEffectiveAt = businessEffectiveAt;
    }

    public LocalDateTime getRecordedAt() {
        return recordedAt;
    }

    public void setRecordedAt(LocalDateTime recordedAt) {
        this.recordedAt = recordedAt;
    }

    public String getRuleVersion() {
        return ruleVersion;
    }

    public void setRuleVersion(String ruleVersion) {
        this.ruleVersion = ruleVersion;
    }

    public String getEventKey() {
        return eventKey;
    }

    public void setEventKey(String eventKey) {
        this.eventKey = eventKey;
    }
}
