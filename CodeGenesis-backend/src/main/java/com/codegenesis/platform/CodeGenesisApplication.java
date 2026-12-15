package com.codegenesis.platform;

import dev.langchain4j.community.store.embedding.redis.spring.RedisEmbeddingStoreAutoConfiguration;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.batch.BatchAutoConfiguration;
import org.springframework.cache.annotation.EnableCaching;

@org.springframework.scheduling.annotation.EnableScheduling
@EnableCaching
@SpringBootApplication(exclude = {RedisEmbeddingStoreAutoConfiguration.class, BatchAutoConfiguration.class})
@MapperScan("com.codegenesis.platform.mapper")
public class CodeGenesisApplication {

    public static void main(String[] args) {
        SpringApplication.run(CodeGenesisApplication.class, args);
    }

}
