package org.lexagent.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.extern.slf4j.Slf4j;
import org.lexagent.context.LoginContext;
import org.lexagent.Enum.DocumentChangeTypeEnum;
import org.lexagent.Enum.DocumentStatusEnum;
import org.lexagent.exception.BusinessException;
import org.lexagent.exception.BusinessNotFoundException;
import org.lexagent.mapper.DocumentTemplateMapper;
import org.lexagent.mapper.DocumentVersionMapper;
import org.lexagent.mapper.LegalDocumentMapper;
import org.lexagent.model.dto.DocumentQueryDTO;
import org.lexagent.model.dto.DocumentSaveDTO;
import org.lexagent.model.entity.DocumentTemplate;
import org.lexagent.model.entity.DocumentVersion;
import org.lexagent.model.entity.LegalDocument;
import org.lexagent.model.vo.DocumentTemplateVO;
import org.lexagent.model.vo.DocumentVO;
import org.lexagent.model.vo.MissingFieldVO;
import org.lexagent.result.PageResult;
import org.lexagent.service.DocumentService;
import org.lexagent.service.DocumentTypeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 法律文书服务实现（V3.0）
 * <p>
 * 数据隔离：page 按 user_id 过滤；detail/saveContent/confirm/archive 做属主校验，
 * 超级管理员（type 0）可查看任意文书。
 * 并发控制：saveContent 携带 expectedVersion，与服务端 current_version 比对，不一致拒绝保存。
 * 版本策略（需求 13.2.5）：自动保存只更新主表；手动保存/确认创建版本记录。
 */
@Slf4j
@Service
public class DocumentServiceImpl implements DocumentService {

    @Autowired
    private LegalDocumentMapper legalDocumentMapper;

    @Autowired
    private DocumentTypeService documentTypeService;

    @Autowired
    private DocumentVersionMapper documentVersionMapper;

    @Autowired
    private DocumentTemplateMapper documentTemplateMapper;

    // ==================== 查询 ====================

    @Override
    public PageResult<DocumentVO> page(Integer pageNum, Integer pageSize, DocumentQueryDTO queryDTO) {
        Long userId = LoginContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        if (queryDTO == null) {
            queryDTO = new DocumentQueryDTO();
        }

        LambdaQueryWrapper<LegalDocument> wrapper = new LambdaQueryWrapper<LegalDocument>()
                .eq(LegalDocument::getUserId, userId)
                .like(StrUtil.isNotBlank(queryDTO.getKeyword()), LegalDocument::getTitle, queryDTO.getKeyword())
                .eq(StrUtil.isNotBlank(queryDTO.getDocumentType()), LegalDocument::getDocumentType,
                        queryDTO.getDocumentType())
                .eq(StrUtil.isNotBlank(queryDTO.getStatus()), LegalDocument::getStatus, queryDTO.getStatus())
                .eq(queryDTO.getCaseId() != null, LegalDocument::getCaseId, queryDTO.getCaseId())
                .orderByDesc(LegalDocument::getUpdatedAt);

        Page<LegalDocument> page = legalDocumentMapper.selectPage(
                new Page<>(pageNum == null ? 1 : pageNum, pageSize == null ? 10 : pageSize), wrapper);

        List<DocumentVO> rows = page.getRecords().stream().map(this::toVO).toList();
        return new PageResult<>(page.getTotal(), page.getPages(),
                (int) page.getCurrent(), (int) page.getSize(), rows);
    }

    @Override
    public DocumentVO detail(Long id) {
        LegalDocument document = checkPermission(id);
        return toVO(document);
    }

    // ==================== 编辑 ====================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DocumentVO saveContent(Long id, DocumentSaveDTO dto) {
        Long userId = LoginContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        if (dto == null || StrUtil.isBlank(dto.getContentJson())) {
            throw new BusinessException("文书内容不能为空");
        }
        LegalDocument document = checkPermission(id);
        checkEditable(document);

        // 并发冲突检测：客户端版本与服务端版本不一致时拒绝（防覆盖）
        if (dto.getExpectedVersion() != null
                && !dto.getExpectedVersion().equals(document.getCurrentVersion())) {
            throw new BusinessException("文书已在其他窗口被修改（当前版本 v"
                    + document.getCurrentVersion() + "），请刷新后重新编辑");
        }

        boolean createVersion = Boolean.TRUE.equals(dto.getCreateVersion());
        Date now = new Date();
        LegalDocument update = new LegalDocument();
        update.setId(document.getId());
        update.setContentJson(dto.getContentJson());
        update.setUpdatedAt(now);
        if (createVersion) {
            // 手动保存：版本号+1 并创建版本记录
            update.setCurrentVersion(document.getCurrentVersion() + 1);
        }
        // 标题仅手动保存时可修改
        if (createVersion && StrUtil.isNotBlank(dto.getTitle())
                && !dto.getTitle().equals(document.getTitle())) {
            update.setTitle(dto.getTitle());
        }
        legalDocumentMapper.updateById(update);

        if (createVersion) {
            insertVersion(document.getId(), document.getCurrentVersion() + 1,
                    DocumentChangeTypeEnum.USER_EDIT, "用户手动保存", dto.getContentJson(),
                    userId, now);
            log.info("[Document] 手动保存：documentId={}, version={}->{}",
                    id, document.getCurrentVersion(), document.getCurrentVersion() + 1);
        } else {
            log.info("[Document] 自动保存：documentId={}, 保持版本 v{}", id, document.getCurrentVersion());
        }
        return detail(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DocumentVO confirm(Long id) {
        Long userId = LoginContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        LegalDocument document = checkPermission(id);
        checkEditable(document);

        Date now = new Date();
        int newVersion = document.getCurrentVersion() + 1;
        LegalDocument update = new LegalDocument();
        update.setId(document.getId());
        update.setStatus(DocumentStatusEnum.CONFIRMED.getCode());
        update.setCurrentVersion(newVersion);
        update.setUpdatedAt(now);
        legalDocumentMapper.updateById(update);

        insertVersion(document.getId(), newVersion, DocumentChangeTypeEnum.USER_CONFIRM,
                "用户确认文书", document.getContentJson(), userId, now);
        log.info("[Document] 文书已确认：documentId={}, version={}", id, newVersion);
        return detail(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void archive(Long id) {
        Long userId = LoginContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        LegalDocument document = checkPermission(id);
        if (DocumentStatusEnum.ARCHIVED.getCode().equals(document.getStatus())) {
            return;
        }
        LegalDocument update = new LegalDocument();
        update.setId(document.getId());
        update.setStatus(DocumentStatusEnum.ARCHIVED.getCode());
        update.setUpdatedAt(new Date());
        legalDocumentMapper.updateById(update);
        log.info("[Document] 文书已归档：documentId={}", id);
    }

    // ==================== 模板 ====================

    @Override
    public List<DocumentTemplateVO> listEnabledTemplates() {
        List<DocumentTemplate> templates = documentTemplateMapper.selectList(
                new LambdaQueryWrapper<DocumentTemplate>()
                        .eq(DocumentTemplate::getEnabled, 1)
                        .orderByAsc(DocumentTemplate::getId));
        List<DocumentTemplateVO> result = new ArrayList<>();
        for (DocumentTemplate t : templates) {
            result.add(DocumentTemplateVO.builder()
                    .documentType(t.getDocumentType())
                    .documentName(documentTypeService.resolveTypeName(t.getDocumentType()))
                    .templateName(t.getTemplateName())
                    .templateVersion(t.getTemplateVersion())
                    .build());
        }
        return result;
    }

    // ==================== 版本管理（V3.0 阶段六） ====================

    @Override
    public List<org.lexagent.model.vo.DocumentVersionVO> listVersions(Long id) {
        checkPermission(id);
        List<DocumentVersion> versions = documentVersionMapper.selectList(
                new LambdaQueryWrapper<DocumentVersion>()
                        .eq(DocumentVersion::getDocumentId, id)
                        .orderByDesc(DocumentVersion::getVersionNo));
        return versions.stream()
                .map(v -> toVersionVO(v, false))
                .toList();
    }

    @Override
    public org.lexagent.model.vo.DocumentVersionVO getVersion(Long id, Integer versionNo) {
        checkPermission(id);
        DocumentVersion version = documentVersionMapper.selectOne(
                new LambdaQueryWrapper<DocumentVersion>()
                        .eq(DocumentVersion::getDocumentId, id)
                        .eq(DocumentVersion::getVersionNo, versionNo));
        if (version == null) {
            throw new BusinessNotFoundException("版本不存在");
        }
        return toVersionVO(version, true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DocumentVO restoreVersion(Long id, Integer versionNo) {
        Long userId = LoginContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        LegalDocument document = checkPermission(id);
        checkEditable(document);

        DocumentVersion version = documentVersionMapper.selectOne(
                new LambdaQueryWrapper<DocumentVersion>()
                        .eq(DocumentVersion::getDocumentId, id)
                        .eq(DocumentVersion::getVersionNo, versionNo));
        if (version == null) {
            throw new BusinessNotFoundException("版本不存在");
        }

        Date now = new Date();
        int newVersionNo = document.getCurrentVersion() + 1;
        LegalDocument update = new LegalDocument();
        update.setId(document.getId());
        update.setContentJson(version.getContentJson());
        update.setCurrentVersion(newVersionNo);
        update.setUpdatedAt(now);
        legalDocumentMapper.updateById(update);

        insertVersion(document.getId(), newVersionNo, DocumentChangeTypeEnum.RESTORE,
                "恢复至 v" + versionNo, version.getContentJson(), userId, now);
        log.info("[Document] 版本恢复：documentId={}, v{} -> v{}", id, versionNo, newVersionNo);
        return detail(id);
    }

    private org.lexagent.model.vo.DocumentVersionVO toVersionVO(DocumentVersion v, boolean withContent) {
        org.lexagent.model.vo.DocumentVersionVO vo = org.lexagent.model.vo.DocumentVersionVO.builder()
                .versionNo(v.getVersionNo())
                .changeType(v.getChangeType())
                .changeSummary(v.getChangeSummary())
                .createdAt(v.getCreatedAt())
                .build();
        if (withContent) {
            vo.setContentJson(v.getContentJson());
            vo.setReviewResult(v.getReviewResult());
        }
        return vo;
    }

    // ==================== 内部方法 ====================

    /**
     * 属主校验：仅文书属主与超级管理员可访问（验收 21.5.8 未授权用户不能访问他人文书）
     */
    private LegalDocument checkPermission(Long id) {
        Long userId = LoginContext.getUserId();
        Integer userType = LoginContext.getUserType();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        LegalDocument document = legalDocumentMapper.selectById(id);
        if (document == null) {
            throw new BusinessNotFoundException("文书不存在");
        }
        boolean isSuperAdmin = userType != null && userType == 0;
        if (!document.getUserId().equals(userId) && !isSuperAdmin) {
            throw new BusinessException("无权访问该文书");
        }
        return document;
    }

    /** 编辑状态校验：归档/失败状态不允许编辑 */
    private void checkEditable(LegalDocument document) {
        if (!DocumentStatusEnum.editableStatuses().contains(document.getStatus())) {
            throw new BusinessException("当前状态（"
                    + StrUtil.blankToDefault(document.getStatus(), "?") + "）不允许编辑该文书");
        }
    }

    private void insertVersion(Long documentId, int versionNo, DocumentChangeTypeEnum changeType,
                               String summary, String contentJson, Long userId, Date now) {
        DocumentVersion version = DocumentVersion.builder()
                .documentId(documentId)
                .versionNo(versionNo)
                .contentJson(contentJson)
                .changeType(changeType.getCode())
                .changeSummary(summary)
                .createdBy(userId)
                .createdAt(now)
                .build();
        documentVersionMapper.insert(version);
    }

    /** 实体 → VO（解析 missingFields JSON，失败时降级为 null） */
    private DocumentVO toVO(LegalDocument document) {
        List<MissingFieldVO> missingFields = null;
        if (StrUtil.isNotBlank(document.getMissingFields())) {
            try {
                missingFields = JSONUtil.toList(document.getMissingFields(), MissingFieldVO.class);
            } catch (Exception e) {
                log.warn("[Document] missingFields 解析失败：{}", e.getMessage());
            }
        }
        return DocumentVO.builder()
                .id(document.getId())
                .title(document.getTitle())
                .documentType(document.getDocumentType())
                .documentName(documentTypeService.resolveTypeName(document.getDocumentType()))
                .status(document.getStatus())
                .reviewStatus(document.getReviewStatus())
                .currentVersion(document.getCurrentVersion())
                .contentJson(document.getContentJson())
                .missingFields(missingFields)
                .sourceInfo(document.getSourceInfo())
                .caseId(document.getCaseId())
                .conversationId(document.getConversationId())
                .createdAt(document.getCreatedAt())
                .updatedAt(document.getUpdatedAt())
                .build();
    }
}
