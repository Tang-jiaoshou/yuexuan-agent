package com.yuexuan.agent.rag;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 政策问答的检索服务：向量 + 关键词双路召回，RRF 融合
 *
 * 为什么不直接加权求和：
 * 向量分是 0~1 的余弦相似度，关键词分是命中次数，两者量纲完全不同，
 * 归一化方式稍微一变，排序结果就变了。RRF 只看排名，稳定，不用调参。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PolicyQaService {

    private final VectorStore vectorStore;
    private final KeywordSearcher keywordSearcher;

    @Value("${app.rag.vector-top-k:20}")
    private int vectorTopK;

    @Value("${app.rag.keyword-top-k:20}")
    private int keywordTopK;

    @Value("${app.rag.final-top-n:8}")
    private int finalTopN;

    @Value("${app.rag.rrf-k:60}")
    private int rrfK;

    @Value("${app.rag.min-similarity:0.45}")
    private double minSimilarity;

    /**
     * 检索并拼装上下文
     */
    public RagResult retrieve(String question) {
        // ---------- 第一路：向量召回 ----------
        List<Document> vectorHits = new ArrayList<>();
        double topScore = 0;
        try {
            vectorHits = vectorStore.similaritySearch(SearchRequest.builder()
                    .query(question)
                    .topK(vectorTopK)
                    .similarityThreshold(0.0)
                    .build());
            if (!vectorHits.isEmpty() && vectorHits.get(0).getScore() != null) {
                topScore = vectorHits.get(0).getScore();
            }
        } catch (Exception e) {
            log.warn("[RAG] 向量召回失败: {}", e.getMessage());
        }

        // ---------- 第二路：关键词召回 ----------
        List<Document> keywordHits = keywordSearcher.search(question, keywordTopK);

        // ---------- 融合 ----------
        List<Document> fused = rrfFuse(vectorHits, keywordHits);

        // ---------- 置信度不够就拒答，不把垃圾喂给模型 ----------
        if (fused.isEmpty() || topScore < minSimilarity) {
            log.info("[RAG] 召回不足，拒答。topScore={}, hits={}", topScore, fused.size());
            return new RagResult(false, "", List.of(), topScore);
        }

        // ---------- 拼上下文，带引用编号 ----------
        StringBuilder ctx = new StringBuilder();
        List<Citation> citations = new ArrayList<>();
        for (int i = 0; i < fused.size(); i++) {
            Document doc = fused.get(i);
            int no = i + 1;
            ctx.append("[").append(no).append("] ").append(doc.getText()).append("\n\n");
            citations.add(new Citation(no,
                    String.valueOf(doc.getMetadata().getOrDefault("docTitle", "售后政策")),
                    doc.getText()));
        }
        return new RagResult(true, ctx.toString(), citations, topScore);
    }

    /**
     * RRF：score = Σ 1 / (k + rank)
     * k 一般取 60，作用是压低头部排名的影响，让小众结果不至于被完全淹没
     */
    private List<Document> rrfFuse(List<Document> vectorHits, List<Document> keywordHits) {
        Map<String, Double> scoreMap = new HashMap<>();
        Map<String, Document> docMap = new LinkedHashMap<>();

        for (int i = 0; i < vectorHits.size(); i++) {
            Document d = vectorHits.get(i);
            scoreMap.merge(d.getId(), 1.0 / (rrfK + i + 1), Double::sum);
            docMap.putIfAbsent(d.getId(), d);
        }
        for (int i = 0; i < keywordHits.size(); i++) {
            Document d = keywordHits.get(i);
            scoreMap.merge(d.getId(), 1.0 / (rrfK + i + 1), Double::sum);
            docMap.putIfAbsent(d.getId(), d);
        }

        return scoreMap.entrySet().stream()
                .sorted((a, b) -> Double.compare(b.getValue(), a.getValue()))
                .limit(finalTopN)
                .map(e -> docMap.get(e.getKey()))
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    public record Citation(int no, String title, String snippet) {
    }

    public record RagResult(boolean hit, String context, List<Citation> citations, double topScore) {
    }
}
