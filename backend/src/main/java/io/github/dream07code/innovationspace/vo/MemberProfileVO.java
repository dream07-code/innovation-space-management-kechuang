package io.github.dream07code.innovationspace.vo;

/**
 * 学生的基本资料。没绑学生档案的管理员全部字段为 null——前端靠 membershipStatus 区分，
 * 这里保持显式的 null 键而不是省略字段。
 */
public record MemberProfileVO(String studentNo, String major, String className, Integer grade, String contact) {

    /** 全空档案：管理员登录 /auth/me 时返回。 */
    public static MemberProfileVO empty() {
        return new MemberProfileVO(null, null, null, null, null);
    }
}
