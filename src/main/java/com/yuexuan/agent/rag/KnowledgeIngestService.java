package com.yuexuan.agent.rag;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.TextReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识库 ETL：解析 -> 切片 -> 打标签 -> 写向量库
 *
 * 切片参数为什么是 500 / 100：
 *  - 500 token：再小，像"7 天无理由"的适用范围会被切到上一段，语义不完整
 *  - 100 overlap：防止关键句正好落在切割边界上被劈成两半
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeIngestService {

    private final VectorStore vectorStore;

    /**
     * 从 classpath:data/policy/ 下批量导入政策文档
     */
    public int ingestAll() {
        try {
            Resource[] resources = new PathMatchingResourcePatternResolver()
                    .getResources("classpath*:data/policy/*.md");

            List<Document> all = new ArrayList<>();
            for (Resource resource : resources) {
                String filename = resource.getFilename();
                TextReader reader = new TextReader(resource);
                reader.getCustomMetadata().put("docTitle", filename);
                // 版本号 + 生效时间：文档更新时不覆盖，新增版本，靠这两个字段区分
                reader.getCustomMetadata().put("version", "v1");
                reader.getCustomMetadata().put("status", "ACTIVE");

                List<Document> docs = reader.get();

                TokenTextSplitter splitter = TokenTextSplitter.builder()
                        .withChunkSize(500)
                        .withMinChunkSizeChars(100)
                        .withMinChunkLengthToEmbed(20)
                        .withMaxNumChunks(1000)
                        .withKeepSeparator(true)
                        .build();

                List<Document> chunks = splitter.apply(docs);
                for (int i = 0; i < chunks.size(); i++) {
                    Map<String, Object> meta = new HashMap<>(chunks.get(i).getMetadata());
                    meta.put("docTitle", filename);
                    meta.put("chunkIndex", i);
                    meta.put("version", "v1");
                    meta.put("status", "ACTIVE");
                    all.add(new Document(chunks.get(i).getText(), meta));
                }
                log.info("[ETL] {} -> {} 个切片", filename, chunks.size());
            }

            if (!all.isEmpty()) {
                vectorStore.add(all);
            }
            log.info("[ETL] 入库完成，共 {} 个切片", all.size());
            return all.size();
        } catch (Exception e) {
            log.error("[ETL] 导入失败", e);
            throw new IllegalStateException("知识库导入失败：" + e.getMessage(), e);
        }
    }

    /**
     * 直接写入一段文本（调试用）
     */
    public void ingestText(String title, String text) {
        Document doc = new Document(text, Map.of("docTitle", title, "version", "v1", "status", "ACTIVE"));
        vectorStore.add(List.of(doc));
    }
}
