package org.lexagent.service.impl;

import cn.hutool.core.date.DateTime;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.extern.slf4j.Slf4j;
import org.lexagent.constants.RagConstant;
import org.lexagent.exception.BusinessException;
import org.lexagent.exception.BusinessNotFoundException;
import org.lexagent.mapper.DatasetFileMapper;
import org.lexagent.mapper.DatasetMapper;
import org.lexagent.model.dto.DatasetFileQueryDTO;
import org.lexagent.model.entity.Dataset;
import org.lexagent.model.entity.DatasetFile;
import org.lexagent.model.vo.DatasetFileVO;
import org.lexagent.result.PageResult;
import org.lexagent.service.DatasetFileService;
import org.lexagent.service.FileProcessTaskService;
import org.lexagent.utils.FileStorageUtil;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 知识库文件服务实现
 *
 * 职责：文件 CRUD（上传存储 / 查询 / 删除）+ 触发解析向量化
 *
 * 异步改造：
 *   uploadFile 存储文件后调用 fileProcessTaskService.processAsync() 异步触发解析，
 *   立即返回 WAITING 状态，前端通过 GET /file/{id} 轮询状态变化。
 *   解析向量化实际逻辑在 FileProcessTaskServiceImpl。
 */
@Slf4j
@Service
public class DatasetFileServiceImpl implements DatasetFileService {

    @Autowired
    private DatasetFileMapper datasetFileMapper;

    @Autowired
    private DatasetMapper datasetMapper;

    @Autowired
    private FileStorageUtil fileStorageUtil;

    @Autowired
    private FileProcessTaskService fileProcessTaskService;

    @Autowired
    private org.lexagent.service.VectorStoreService vectorStoreService;

    /**
     * 上传法律文件：存储到本地并生成文件记录，异步触发解析向量化链路
     *
     * 改造说明：解析向量化改为异步执行，上传接口立即返回 WAITING 状态。
     * 前端通过 GET /file/{id} 轮询状态：WAITING → PROCESSING → SUCCESS/FAILED。
     *
     * 注意：不使用 @Transactional。文件记录 insert 需独立提交，
     * 否则异步线程在事务未提交时查不到记录会跳过处理。
     */
    @Override
    public DatasetFileVO uploadFile(Long datasetId, MultipartFile file) {
        // 1. 校验知识库存在
        Dataset dataset = datasetMapper.selectById(datasetId);
        if (dataset == null) {
            throw new BusinessNotFoundException(RagConstant.DATASET_NOT_EXIST);
        }
        // 2. 校验文件非空与类型
        if (file == null || file.isEmpty()) {
            throw new BusinessException(RagConstant.FILE_UPLOAD_EMPTY);
        }
        String originalName = file.getOriginalFilename();
        fileStorageUtil.checkSupported(originalName);
        String fileType = fileStorageUtil.resolveFileType(originalName);

        // 3. 存储文件到本地
        String relativePath;
        try {
            relativePath = fileStorageUtil.store(file);
        } catch (Exception e) {
            log.error("文件存储失败", e);
            throw new BusinessException("文件存储失败: " + e.getMessage());
        }

        // 4. 生成文件记录（WAITING 状态）
        DatasetFile record = DatasetFile.builder()
                .datasetId(datasetId)
                .fileName(originalName)
                .fileType(fileType)
                .filePath(relativePath)
                .status(RagConstant.FILE_STATUS_WAITING)
                .uploadTime(DateTime.now())
                .build();
        datasetFileMapper.insert(record);

        // 5. 异步触发解析向量化链路（立即返回，不等待）
        //    注意：必须在 insert 提交后调用，否则异步线程查不到记录
        log.info("文件[{}]上传成功，状态=WAITING，异步触发解析向量化", record.getId());
        fileProcessTaskService.processAsync(record.getId());

        return toVO(record);
    }

    @Override
    public PageResult<DatasetFileVO> queryFiles(Integer pageNum, Integer pageSize, DatasetFileQueryDTO queryDTO) {
        Page<DatasetFile> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<DatasetFile> wrapper = new LambdaQueryWrapper<>();
        if (queryDTO != null) {
            if (queryDTO.getDatasetId() != null) {
                wrapper.eq(DatasetFile::getDatasetId, queryDTO.getDatasetId());
            }
            if (queryDTO.getStatus() != null && !queryDTO.getStatus().trim().isEmpty()) {
                wrapper.eq(DatasetFile::getStatus, queryDTO.getStatus().trim());
            }
            if (queryDTO.getFileName() != null && !queryDTO.getFileName().trim().isEmpty()) {
                wrapper.like(DatasetFile::getFileName, queryDTO.getFileName().trim());
            }
        }
        wrapper.orderByDesc(DatasetFile::getUploadTime);
        Page<DatasetFile> result = datasetFileMapper.selectPage(page, wrapper);

        List<DatasetFileVO> voList = result.getRecords().stream()
                .map(this::toVO)
                .collect(Collectors.toList());
        return new PageResult<>(result.getTotal(), result.getPages(), pageNum, pageSize, voList);
    }

    @Override
    public DatasetFileVO getFile(Long id) {
        DatasetFile file = datasetFileMapper.selectById(id);
        if (file == null) {
            throw new BusinessNotFoundException(RagConstant.FILE_NOT_EXIST);
        }
        return toVO(file);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long deleteFile(Long id) {
        DatasetFile file = datasetFileMapper.selectById(id);
        if (file == null) {
            throw new BusinessNotFoundException(RagConstant.FILE_NOT_EXIST);
        }
        // V2.0：先删除 ES 中该文件的向量数据与 MySQL 条款记录
        // （ES 删除失败仅告警不阻断；ES 未就绪时删除的残留向量无法再被检索到对应文件，可接受）
        try {
            vectorStoreService.deleteByFile(id);
        } catch (Exception e) {
            log.warn("删除文件[{}]时清理向量数据失败: {}", id, e.getMessage());
        }
        // 删除本地文件
        try {
            String abs = fileStorageUtil.absolutePath(file.getFilePath());
            File f = new File(abs);
            if (f.exists()) {
                f.delete();
            }
        } catch (Exception e) {
            log.warn("删除本地文件失败: {}", e.getMessage());
        }
        datasetFileMapper.deleteById(id);
        return id;
    }

    /**
     * 触发文件解析向量化链路（同步版，供手动重处理/测试用）
     *
     * 上传流程已改为异步（uploadFile 内调 processAsync），
     * 此方法保留为同步执行，用于：
     *   - 失败文件重新处理（管理员手动触发）
     *   - 单元测试同步验证
     *   - 外部任务调度调用
     */
    @Override
    public void triggerProcess(Long fileId) {
        log.info("手动触发文件处理（同步）：fileId={}", fileId);
        fileProcessTaskService.process(fileId);
    }

    // ===================== V2.0 第十章 KB-001/KB-002 =====================

    @Override
    public DatasetFileVO retryFile(Long fileId) {
        DatasetFile file = datasetFileMapper.selectById(fileId);
        if (file == null) {
            throw new BusinessNotFoundException(RagConstant.FILE_NOT_EXIST);
        }
        // 10.2：仅 FAILED 状态允许重试
        if (!RagConstant.FILE_STATUS_FAILED.equals(file.getStatus())) {
            throw new BusinessException("仅处理失败的文件允许重试，当前状态: " + file.getStatus());
        }
        // 10.2：重新处理前检查本地文件是否存在
        String absPath = fileStorageUtil.absolutePath(file.getFilePath());
        java.io.File localFile = new java.io.File(absPath);
        if (!localFile.exists()) {
            throw new BusinessException("本地文件不存在（" + file.getFilePath() + "），无法重试，请重新上传");
        }
        // 10.2：记录重试次数
        file.setRetryCount((file.getRetryCount() == null ? 0 : file.getRetryCount()) + 1);
        file.setErrorMsg(null);
        datasetFileMapper.updateById(file);
        log.info("文件[{}]第 {} 次重试，清除旧向量后重新处理", fileId, file.getRetryCount());

        // 异步重跑处理链路（store 前会清理旧向量与旧条款，防止重复生成相同向量数据）
        fileProcessTaskService.processAsync(fileId);
        return toVO(file);
    }

    @Override
    public org.lexagent.model.vo.KnowledgeFileDetailVO getDetail(Long fileId) {
        DatasetFile file = datasetFileMapper.selectById(fileId);
        if (file == null) {
            throw new BusinessNotFoundException(RagConstant.FILE_NOT_EXIST);
        }
        org.lexagent.model.vo.KnowledgeFileDetailVO vo = new org.lexagent.model.vo.KnowledgeFileDetailVO();
        vo.setId(file.getId());
        vo.setDatasetId(file.getDatasetId());
        vo.setFileName(file.getFileName());
        vo.setFileType(file.getFileType());
        vo.setFilePath(file.getFilePath());
        vo.setStatus(file.getStatus());
        vo.setOcrStatus(file.getOcrStatus());
        vo.setParseStatus(file.getParseStatus());
        vo.setStructureStatus(file.getStructureStatus());
        vo.setVectorStatus(file.getVectorStatus());
        vo.setChunkCount(file.getChunkCount());
        vo.setDurationMs(file.getDurationMs());
        vo.setRetryCount(file.getRetryCount() == null ? 0 : file.getRetryCount());
        vo.setErrorMsg(file.getErrorMsg());
        vo.setUploadTime(file.getUploadTime());
        vo.setProcessTime(file.getProcessTime());
        // 所属知识库名称
        org.lexagent.model.entity.Dataset dataset = datasetMapper.selectById(file.getDatasetId());
        vo.setDatasetName(dataset == null ? null : dataset.getName());
        return vo;
    }

    private DatasetFileVO toVO(DatasetFile file) {
        DatasetFileVO vo = new DatasetFileVO();
        BeanUtils.copyProperties(file, vo);
        return vo;
    }
}
