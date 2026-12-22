-- V22：AI 助教消息支持引用本对话历史消息。
-- 记录被引用消息 id（外键 ON DELETE SET NULL）与引用时的角色、内容摘要快照，
-- 避免消息超出加载窗口或原消息变更后丢失展示信息，同时不阻断历史消息撤回或会话删除。
ALTER TABLE tutor_message
  ADD COLUMN quoted_message_id BIGINT NULL AFTER content,
  ADD COLUMN quoted_role VARCHAR(16) NULL AFTER quoted_message_id,
  ADD COLUMN quoted_content VARCHAR(500) NULL AFTER quoted_role,
  ADD KEY idx_tutor_message_quoted (quoted_message_id),
  ADD CONSTRAINT fk_tutor_message_quoted FOREIGN KEY (quoted_message_id)
    REFERENCES tutor_message (id) ON DELETE SET NULL,
  ADD CONSTRAINT ck_tutor_message_quoted_role CHECK (
    quoted_role IS NULL OR quoted_role IN ('user', 'assistant')
  );
