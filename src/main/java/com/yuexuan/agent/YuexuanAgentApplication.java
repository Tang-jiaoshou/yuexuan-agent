package com.yuexuan.agent;

import org.springframework.ai.autoconfigure.vectorstore.pgvector.PgVectorStoreAutoConfiguration;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * 悦选商城 AI 智能客服 Agent 平台 —— 启动类
 *
 * exclude PgVectorStoreAutoConfiguration：
 * Spring AI 的自动配置默认会用主数据源（MySQL）去建向量表，
 * 而我们的向量库是另一个 PostgreSQL 实例，所以必须在 VectorStoreConfig 里手动装配。
 */
@SpringBootApplication(exclude = PgVectorStoreAutoConfiguration.class)
@MapperScan("com.yuexuan.agent.mapper")
@EnableAsync
public class YuexuanAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(YuexuanAgentApplication.class, args);
    }
}
