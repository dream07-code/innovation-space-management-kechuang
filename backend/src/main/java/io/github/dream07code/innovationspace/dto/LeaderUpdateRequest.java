package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 负责人信息维护（PATCH）。同人员资料修改一样区分「没传」和「传了 null」；
 * managedDirectionIds / accountStatus 传了就生效（给 null 值按非法处理）。
 */
public class LeaderUpdateRequest implements Versioned {

    @NotNull(message = "version 不能为空")
    private Long version;

    @NotBlank(message = "原因不能为空")
    @Size(max = 1000, message = "原因最长 1000 字符")
    private String reason;

    @Size(max = 64, message = "姓名最长 64 字符")
    private String name;
    private boolean nameProvided;

    @Size(max = 100, message = "专业最长 100 字符")
    private String major;
    private boolean majorProvided;

    @Size(max = 100, message = "班级最长 100 字符")
    private String className;
    private boolean classNameProvided;

    @Min(value = 1900, message = "年级必须在 1900 到 2200 之间")
    @Max(value = 2200, message = "年级必须在 1900 到 2200 之间")
    private Integer grade;
    private boolean gradeProvided;

    @Size(max = 100, message = "联系方式最长 100 字符")
    private String contact;
    private boolean contactProvided;

    private Long directionId;
    private boolean directionIdProvided;

    private List<String> managedDirectionIds;
    private boolean managedDirectionIdsProvided;

    @Size(max = 16, message = "accountStatus 取值不合法")
    private String accountStatus;
    private boolean accountStatusProvided;

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    @Override
    public Long version() {
        return version;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
        this.nameProvided = true;
    }

    public boolean isNameProvided() {
        return nameProvided;
    }

    public String getMajor() {
        return major;
    }

    public void setMajor(String major) {
        this.major = major;
        this.majorProvided = true;
    }

    public boolean isMajorProvided() {
        return majorProvided;
    }

    public String getClassName() {
        return className;
    }

    public void setClassName(String className) {
        this.className = className;
        this.classNameProvided = true;
    }

    public boolean isClassNameProvided() {
        return classNameProvided;
    }

    public Integer getGrade() {
        return grade;
    }

    public void setGrade(Integer grade) {
        this.grade = grade;
        this.gradeProvided = true;
    }

    public boolean isGradeProvided() {
        return gradeProvided;
    }

    public String getContact() {
        return contact;
    }

    public void setContact(String contact) {
        this.contact = contact;
        this.contactProvided = true;
    }

    public boolean isContactProvided() {
        return contactProvided;
    }

    public Long getDirectionId() {
        return directionId;
    }

    public void setDirectionId(Long directionId) {
        this.directionId = directionId;
        this.directionIdProvided = true;
    }

    public boolean isDirectionIdProvided() {
        return directionIdProvided;
    }

    public List<String> getManagedDirectionIds() {
        return managedDirectionIds;
    }

    public void setManagedDirectionIds(List<String> managedDirectionIds) {
        this.managedDirectionIds = managedDirectionIds;
        this.managedDirectionIdsProvided = true;
    }

    public boolean isManagedDirectionIdsProvided() {
        return managedDirectionIdsProvided;
    }

    public String getAccountStatus() {
        return accountStatus;
    }

    public void setAccountStatus(String accountStatus) {
        this.accountStatus = accountStatus;
        this.accountStatusProvided = true;
    }

    public boolean isAccountStatusProvided() {
        return accountStatusProvided;
    }

    /** 除 version/reason 外至少要带一个字段（旧契约要求 request 至少三项）。 */
    public boolean hasNoChanges() {
        return !nameProvided
                && !majorProvided
                && !classNameProvided
                && !gradeProvided
                && !contactProvided
                && !directionIdProvided
                && !managedDirectionIdsProvided
                && !accountStatusProvided;
    }
}
