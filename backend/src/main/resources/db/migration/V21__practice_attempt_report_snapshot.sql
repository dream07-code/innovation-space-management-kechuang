-- V21：练习留痕补齐批改报告所需的判题快照。
--
-- 练习判题不写 oj_test_case_result，而 AI 批改报告需要失败用例才能解释错在哪：
-- 判完那一刻手里就有逐用例结果，取最多 3 条失败用例（字段截断）存成 JSON 快照，
-- 不事后重跑补算——学生代码和测试点都可能已经变了。
-- 另存 safe_error 与耗时/内存，让练习报告与考核提交报告的信息量一致。
--
-- 这些都是判题事实，不是分数：练习仍然不写成绩、不写积分、不产生提交号。
ALTER TABLE problem_practice_attempt
  ADD COLUMN safe_error VARCHAR(500) NULL AFTER verdict,
  ADD COLUMN failed_cases JSON NULL AFTER total_test_cases,
  ADD COLUMN time_ms INT NOT NULL DEFAULT 0 AFTER failed_cases,
  ADD COLUMN memory_kb INT NOT NULL DEFAULT 0 AFTER time_ms;
