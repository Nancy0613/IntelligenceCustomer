package com.example.aikb.service;

import com.example.aikb.exception.BusinessException;
import com.example.aikb.exception.ErrorCode;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class KnowledgeBaseService {

    private final List<KnowledgeItem> knowledgeItems = new ArrayList<>();

    @PostConstruct
    public void init() {
        knowledgeItems.add(new KnowledgeItem(
                "公司报销流程",
                List.of("报销", "费用", "发票", "审批", "打款"),
                """
                公司报销流程：
                1. 员工提交报销申请
                2. 部门负责人审批
                3. 财务审核
                4. 打款到员工账户
                """
        ));
        knowledgeItems.add(new KnowledgeItem(
                "请假制度",
                List.of("请假", "休假", "年假", "病假", "调休", "hr"),
                """
                请假制度：
                1. 员工需要提前在系统中提交请假申请
                2. 直属领导审批
                3. HR 备案
                """
        ));
    }

    /**
     * Match local knowledge snippets by simple keyword scoring.
     */
    public String searchRelevantContent(String question) {
        if (!StringUtils.hasText(question)) {
            throw new BusinessException(ErrorCode.QUESTION_EMPTY);
        }

        String normalizedQuestion = question.trim().toLowerCase();
        List<ScoredKnowledge> matches = knowledgeItems.stream()
                .map(item -> new ScoredKnowledge(item, calculateScore(item, normalizedQuestion)))
                .filter(scored -> scored.score() > 0)
                .sorted(Comparator.comparingInt(ScoredKnowledge::score).reversed())
                .toList();

        if (matches.isEmpty()) {
            throw new BusinessException(ErrorCode.KNOWLEDGE_NOT_FOUND);
        }

        return matches.stream()
                .limit(2)
                .map(scored -> scored.item().content())
                .reduce((left, right) -> left + "\n" + right)
                .orElseThrow(() -> new BusinessException(ErrorCode.KNOWLEDGE_NOT_FOUND));
    }

    private int calculateScore(KnowledgeItem item, String normalizedQuestion) {
        int score = 0;
        for (String keyword : item.keywords()) {
            if (normalizedQuestion.contains(keyword.toLowerCase())) {
                score++;
            }
        }
        if (normalizedQuestion.contains(item.title().replace("公司", "").replace("制度", "").replace("流程", ""))) {
            score += 2;
        }
        return score;
    }

    private record KnowledgeItem(String title, List<String> keywords, String content) {
    }

    private record ScoredKnowledge(KnowledgeItem item, int score) {
    }
}
