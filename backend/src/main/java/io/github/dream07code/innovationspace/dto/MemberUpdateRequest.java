package io.github.dream07code.innovationspace.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 资料修改（PATCH）。这里必须区分「没传」和「传了 null」：契约规定传 null 表示清空该字段
 * （例如清空联系方式），没传表示保持不变——所以不能用 record（两者会混成 null），
 * 改用普通类，在 setter 里记 provided 标志。directionId 只允许管理员改且必须给值。
 */
public class MemberUpdateRequest implements Versioned {

    @NotNull(message = "version 不能为空")
    private Long version;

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

    /** 除 version 外至少要带一个字段，否则没有可改的东西。 */
    public boolean hasNoChanges() {
        return !nameProvided
                && !majorProvided
                && !classNameProvided
                && !gradeProvided
                && !contactProvided
                && !directionIdProvided;
    }
}
