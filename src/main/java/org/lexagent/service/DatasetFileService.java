package org.lexagent.service;

import org.lexagent.model.dto.DatasetFileQueryDTO;
import org.lexagent.model.vo.DatasetFileVO;
import org.lexagent.result.PageResult;
import org.springframework.web.multipart.MultipartFile;

/**
 * 知识库文件服务：上传 / 查询 / 删除 / 触发解析向量化链路
 */
public interface DatasetFileService {

    /**
     * 上传法律文件：存储到本地并生成 WAITING 状态的文件记录
     */
    DatasetFileVO uploadFile(Long datasetId, MultipartFile file);

    PageResult<DatasetFileVO> queryFiles(Integer pageNum, Integer pageSize, DatasetFileQueryDTO queryDTO);

    DatasetFileVO getFile(Long id);

    Long deleteFile(Long id);

    /**
     * 触发文件解析向量化链路：文档解析 → 法律结构化切片 → 向量化存储
     */
    void triggerProcess(Long fileId);

    /**
     * V2.0 KB-001：失败文件重试（管理员）
     * 仅 FAILED 状态允许；retry_count+1；重试前检查本地文件存在；异步重跑处理链路
     */
    org.lexagent.model.vo.DatasetFileVO retryFile(Long fileId);

    /**
     * V2.0 KB-002：文件处理详情（管理员）
     * 文件基本信息 + 分阶段状态（OCR/解析/结构化/向量化）+ Chunk数 + 耗时 + 重试次数 + 错误信息
     */
    org.lexagent.model.vo.KnowledgeFileDetailVO getDetail(Long fileId);
}
