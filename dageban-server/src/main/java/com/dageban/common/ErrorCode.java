package com.dageban.common;

public enum ErrorCode {
    SUCCESS(0, "ok"),
    VALIDATION(40001, "请求参数校验失败"),
    SENSITIVE_WORD(40002, "命中敏感词"),
    UNAUTHORIZED(40101, "未登录、JWT 无效或已过期"),
    BANNED(40301, "账号已被封禁"),
    LEVEL_REQUIRED(40302, "需要先完成 Lv2 学籍核验"),
    FORBIDDEN(40303, "权限不足或越权"),
    CREDIT_RESTRICTED(40304, "信誉分受限或处于冻结期"),
    NOT_FOUND(40401, "目标资源不存在"),
    TIME_CONFLICT(40901, "报名时间重叠"),
    INVALID_STATE(40902, "组局已满员、已开始或状态不允许当前操作"),
    LIMIT_EXCEEDED(40903, "发起人不可退出或超出活跃组局上限"),
    DUPLICATE(40904, "重复绑定或重复操作"),
    TIME_WINDOW(42201, "超出业务时间窗约束"),
    RATE_LIMITED(42901, "触发频控限制"),
    INTERNAL(50001, "服务端未预期异常");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public int code() { return code; }
    public String message() { return message; }
}
