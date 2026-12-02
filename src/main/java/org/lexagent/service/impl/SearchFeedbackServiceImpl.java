package org.lexagent.service.impl;

import cn.hutool.core.date.DateTime;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.extern.slf4j.Slf4j;
import org.lexagent.model.dto.SearchFeedbackDTO;
import org.lexagent.model.entity.SearchFeedback;
import org.lexagent.mapper.SearchFeedbackMapper;
import org.lexagent.model.vo.SearchFeedbackStatisticsVO;
import org.lexagent.service.SearchFeedbackService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 检索相关性评价服务实现（V2.0 KB-004）
 * 评价数据用于检索质量分析：相关率越高说明向量/混合检索的命中率越好
 */
@Slf4j
@Service
public class SearchFeedbackServiceImpl implements SearchFeedbackService {

    @Autowired
    private SearchFeedbackMapper searchFeedbackMapper;

    @Override
    public SearchFeedback submit(Long userId, SearchFeedbackDTO dto) {
        SearchFeedback feedback = SearchFeedback.builder()
                .userId(userId)
                .queryText(dto.getQueryText())
                .lawName(dto.getLawName())
                .articleNo(dto.getArticleNo())
                .rating(dto.getRating())
                .createdAt(DateTime.now())
                .build();
        searchFeedbackMapper.insert(feedback);
        log.info("检索评价：userId={}, rating={}, query={}", userId, dto.getRating(), dto.getQueryText());
        return feedback;
    }

    @Override
    public SearchFeedbackStatisticsVO getStatistics() {
        List<SearchFeedback> all = searchFeedbackMapper.selectList(
                new LambdaQueryWrapper<>());
        long total = all.size();
        long relevant = all.stream().filter(f -> f.getRating() != null && f.getRating() == 1).count();
        long irrelevant = total - relevant;
        int rate = total == 0 ? 0 : (int) Math.round(relevant * 100.0 / total);
        return SearchFeedbackStatisticsVO.builder()
                .totalCount(total)
                .relevantCount(relevant)
                .irrelevantCount(irrelevant)
                .relevanceRate(rate)
                .build();
    }
}
