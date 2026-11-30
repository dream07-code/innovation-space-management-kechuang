package io.github.dream07code.innovationspace.judge.adapter;

import io.github.dream07code.innovationspace.judge.OjJudgeResult;
import io.github.dream07code.innovationspace.judge.OjSubmission;

public class OpenSourceOjAdapter implements OjAdapter {
    @Override
    public OjJudgeResult judge(OjSubmission submission) {
        throw new UnsupportedOperationException("Open-source OJ adapter selected during implementation");
    }
}
