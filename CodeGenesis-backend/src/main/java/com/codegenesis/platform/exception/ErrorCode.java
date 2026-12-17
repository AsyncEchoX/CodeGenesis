package com.codegenesis.platform.exception;

import lombok.Getter;

@Getter
public enum ErrorCode {

    SUCCESS(0, "ok"),
    PARAMS_ERROR(40000, "请求参数错误"),
    NOT_LOGIN_ERROR(40100, "未登录"),
    NO_AUTH_ERROR(40101, "无权限"),
    TOO_MANY_REQUEST(42900, "请求过于频繁"),
    NOT_FOUND_ERROR(40400, "请求数据不存在"),
    FORBIDDEN_ERROR(40300, "禁止访问"),
    VERSION_STALE(40901, "工作版本已更新，请刷新后再操作"),
    VERSION_BUSY(40902, "应用正在处理其他操作，请稍后重试"),
    VERSION_REQUEST_CONFLICT(40903, "请求编号已用于其他操作"),
    VERSION_DAMAGED(40904, "版本文件不完整，原版本仍保留"),
    VERSION_LIMIT(40905, "文件数量或大小超过快照限制"),
    GENERATION_CANCELLED(40906, "已停止生成，工作版本未改变"),
    SYSTEM_ERROR(50000, "系统内部异常"),
    OPERATION_ERROR(50001, "操作失败");

    /**
     * 状态码
     */
    private final int code;

    /**
     * 信息
     */
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

}
