package com.codegenesis.platform.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonStreamContext;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import org.springframework.boot.jackson.JsonComponent;
import org.springframework.context.annotation.Bean;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.io.IOException;
import java.util.Set;

/**
 * Spring MVC Json 配置
 */
@JsonComponent
public class JsonConfig {

    /**
     * 分页元数据字段，这些字段数值较小，保持数字类型以匹配前端分页组件
     */
    private static final Set<String> PAGE_NUMERIC_FIELDS =
            Set.of("pageNumber", "pageSize", "totalPage", "totalRow");

    /**
     * 添加 Long 转 json 精度丢失的配置
     */
    @Bean
    public ObjectMapper jacksonObjectMapper(Jackson2ObjectMapperBuilder builder) {
        ObjectMapper objectMapper = builder.createXmlMapper(false).build();
        SimpleModule module = new SimpleModule();
        module.addSerializer(Long.class, new LongToStringSerializer());
        module.addSerializer(Long.TYPE, new LongToStringSerializer());
        objectMapper.registerModule(module);
        return objectMapper;
    }

    /**
     * Long 序列化：ID 等字段输出字符串防止前端精度丢失，分页元数据保持数字类型
     */
    public static class LongToStringSerializer extends JsonSerializer<Long> {

        @Override
        public void serialize(Long value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
            JsonStreamContext context = gen.getOutputContext();
            String fieldName = context == null ? null : context.getCurrentName();
            if (fieldName != null && PAGE_NUMERIC_FIELDS.contains(fieldName)) {
                gen.writeNumber(value);
            } else {
                gen.writeString(String.valueOf(value));
            }
        }
    }
}
