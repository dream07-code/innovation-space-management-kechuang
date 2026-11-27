package io.github.dream07code.innovationspace.service;

import io.github.dream07code.innovationspace.dto.AiCancelRequest;
import io.github.dream07code.innovationspace.dto.AiGenerateRequest;
import io.github.dream07code.innovationspace.security.SessionPrincipal;
import io.github.dream07code.innovationspace.vo.AiCancelVO;
import io.github.dream07code.innovationspace.vo.AiGeneratedProblemVO;

/**
 * AI 出题：学生按知识点 / 难度 / 题型生成一道专属题目。
 *
 * <p>生成结果必须先用参考解法跑通全部测试点才会落库；两次都不过就返回错误，
 * 不保存半成品题目。
 */
public interface AiProblemGenerationService {

    AiGeneratedProblemVO generate(AiGenerateRequest request, SessionPrincipal actor);

    /** 取消一次正在进行的生成：命中标记就不落库，不会在题库里留下题目。 */
    AiCancelVO cancel(AiCancelRequest request, SessionPrincipal actor);
}
