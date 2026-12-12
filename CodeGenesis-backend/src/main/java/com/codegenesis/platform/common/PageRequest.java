package com.codegenesis.platform.common;

import com.codegenesis.platform.exception.ErrorCode;
import com.codegenesis.platform.exception.ThrowUtils;
import lombok.Data;

/**
 * 请求封装类
 */
@Data
public class PageRequest {

    /**
     * 当前页号
     */
    private int pageNum = 1;

    /**
     * 页面大小
     */
    private int pageSize = 10;

    /**
     * 排序字段
     */
    private String sortField;

    /**
     * 排序顺序（默认降序）
     */
    private String sortOrder = "descend";

    /**
     * 校验分页参数，避免非法页码导致分页组件抛出运行时异常
     */
    public void checkParam() {
        ThrowUtils.throwIf(pageNum < 1, ErrorCode.PARAMS_ERROR, "页码必须大于 0");
        ThrowUtils.throwIf(pageSize < 1 || pageSize > 50, ErrorCode.PARAMS_ERROR, "每页数量必须在 1-50 之间");
    }
}
