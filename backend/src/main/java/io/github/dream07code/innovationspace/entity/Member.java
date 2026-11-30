package io.github.dream07code.innovationspace.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 成员：学生的基本学籍信息与在方向中的成员状态。 */
@TableName("member")
public class Member implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 学号 */
    @TableField("student_no")
    private String studentNo;

    /** 所属方向 id */
    @TableField("direction_id")
    private Long directionId;

    /** 姓名 */
    @TableField("name")
    private String name;

    /** 专业 */
    @TableField("major")
    private String major;

    /** 班级 */
    @TableField("class_name")
    private String className;

    /** 年级 */
    @TableField("grade")
    private Integer grade;

    /** 联系方式 */
    @TableField("contact")
    private String contact;

    /** 成员状态 ACTIVE/REMOVED */
    @TableField("membership_status")
    private String membershipStatus;

    /** 加入时间（UTC） */
    @TableField("joined_at")
    private LocalDateTime joinedAt;

    /** 本轮成员身份生效起始时间（UTC） */
    @TableField("membership_started_at")
    private LocalDateTime membershipStartedAt;

    /** 移出时间（UTC） */
    @TableField("removed_at")
    private LocalDateTime removedAt;

    /** 移出原因 */
    @TableField("removal_reason")
    private String removalReason;

    /** 乐观锁版本号 */
    @TableField("version")
    private Long version;

    /** 创建时间（UTC） */
    @TableField("created_at")
    private LocalDateTime createdAt;

    /** 更新时间（UTC） */
    @TableField("updated_at")
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getStudentNo() {
        return studentNo;
    }

    public void setStudentNo(String studentNo) {
        this.studentNo = studentNo;
    }

    public Long getDirectionId() {
        return directionId;
    }

    public void setDirectionId(Long directionId) {
        this.directionId = directionId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getMajor() {
        return major;
    }

    public void setMajor(String major) {
        this.major = major;
    }

    public String getClassName() {
        return className;
    }

    public void setClassName(String className) {
        this.className = className;
    }

    public Integer getGrade() {
        return grade;
    }

    public void setGrade(Integer grade) {
        this.grade = grade;
    }

    public String getContact() {
        return contact;
    }

    public void setContact(String contact) {
        this.contact = contact;
    }

    public String getMembershipStatus() {
        return membershipStatus;
    }

    public void setMembershipStatus(String membershipStatus) {
        this.membershipStatus = membershipStatus;
    }

    public LocalDateTime getJoinedAt() {
        return joinedAt;
    }

    public void setJoinedAt(LocalDateTime joinedAt) {
        this.joinedAt = joinedAt;
    }

    public LocalDateTime getMembershipStartedAt() {
        return membershipStartedAt;
    }

    public void setMembershipStartedAt(LocalDateTime membershipStartedAt) {
        this.membershipStartedAt = membershipStartedAt;
    }

    public LocalDateTime getRemovedAt() {
        return removedAt;
    }

    public void setRemovedAt(LocalDateTime removedAt) {
        this.removedAt = removedAt;
    }

    public String getRemovalReason() {
        return removalReason;
    }

    public void setRemovalReason(String removalReason) {
        this.removalReason = removalReason;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
