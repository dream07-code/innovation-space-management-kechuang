package io.github.dream07code.innovationspace.judge.adapter;

import io.github.dream07code.innovationspace.judge.OjJudgeResult;
import io.github.dream07code.innovationspace.judge.OjSubmission;

public interface OjAdapter {
    OjJudgeResult judge(OjSubmission submission);
}
