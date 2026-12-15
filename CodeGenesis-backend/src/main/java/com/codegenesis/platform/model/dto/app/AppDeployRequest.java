package com.codegenesis.platform.model.dto.app;

import lombok.Data;

import java.io.Serializable;

/**
 * 应用部署请求
 */
@Data
public class AppDeployRequest implements Serializable {

    /**
     * 应用 id
     */
    private Long appId;
    private Long expectedCurrentVersionId;
    private String requestId;

    private static final long serialVersionUID = 1L;
}
