package com.codegenesis.platform.config;

import com.qcloud.cos.COSClient;
import com.qcloud.cos.ClientConfig;
import com.qcloud.cos.auth.BasicCOSCredentials;
import com.qcloud.cos.auth.COSCredentials;
import com.qcloud.cos.region.Region;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;


/**
 * 腾讯云COS配置类
 */
@Configuration
@ConfigurationProperties(prefix = "cos.client")
@Data
public class CosClientConfig {

    /**
     * 域名
     */
    private String host;

    /**
     * secretId
     */
    private String secretId;

    /**
     * 密钥（注意不要泄露）
     */
    private String secretKey;

    /**
     * 区域
     */
    private String region;

    /**
     * 桶名
     */
    private String bucket;

    /**
     * 判断 COS 是否已完成有效配置
     */
    public boolean isConfigured() {
        return isValidValue(host) && !"localhost".equalsIgnoreCase(host.trim())
                && isValidValue(secretId)
                && isValidValue(secretKey)
                && isValidValue(region)
                && isValidValue(bucket);
    }

    private boolean isValidValue(String val) {
        return val != null && !val.isBlank() && !"not-configured".equalsIgnoreCase(val.trim());
    }

    @Bean
    public COSClient cosClient() {
        String safeSecretId = (secretId == null || secretId.isBlank()) ? "not-configured" : secretId;
        String safeSecretKey = (secretKey == null || secretKey.isBlank()) ? "not-configured" : secretKey;
        String safeRegion = (region == null || region.isBlank()) ? "ap-shanghai" : region;
        // 初始化用户身份信息(secretId, secretKey)
        COSCredentials cred = new BasicCOSCredentials(safeSecretId, safeSecretKey);
        // 设置bucket的区域, COS地域的简称请参照 https://www.qcloud.com/document/product/436/6224
        ClientConfig clientConfig = new ClientConfig(new Region(safeRegion));
        // 生成cos客户端
        return new COSClient(cred, clientConfig);
    }
}
