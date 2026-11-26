package io.github.dream07code.innovationspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.dream07code.innovationspace.entity.QuizQuestion;
import org.apache.ibatis.annotations.Mapper;

/** quiz_question 表的 MyBatis-Plus 通用 Mapper。 */
@Mapper
public interface QuizQuestionMapper extends BaseMapper<QuizQuestion> {}
