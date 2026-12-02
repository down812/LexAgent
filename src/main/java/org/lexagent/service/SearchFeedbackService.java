package org.lexagent.service;

import org.lexagent.model.dto.SearchFeedbackDTO;
import org.lexagent.model.entity.SearchFeedback;
import org.lexagent.model.vo.SearchFeedbackStatisticsVO;

/**
 * 检索相关性评价服务（V2.0 KB-004）
 * 检索测试结果的人工评价与命中情况统计
 */
public interface SearchFeedbackService {

    /** 提交检索结果相关性评价（1相关/0不相关） */
    SearchFeedback submit(Long userId, SearchFeedbackDTO dto);

    /** 评价命中情况统计：总数/相关数/不相关数/相关率 */
    SearchFeedbackStatisticsVO getStatistics();
}
