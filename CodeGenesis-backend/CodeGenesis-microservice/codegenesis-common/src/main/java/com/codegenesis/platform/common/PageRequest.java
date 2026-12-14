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
     * 校验基础分页参数
     */
    public void checkParam() {
        ThrowUtils.throwIf(pageNum < 1, ErrorCode.PARAMS_ERROR, "页号必须大于等于 1");
        ThrowUtils.throwIf(pageSize < 1 || pageSize > 50, ErrorCode.PARAMS_ERROR, "每页数量必须在 1~50 之间");
    }
}
