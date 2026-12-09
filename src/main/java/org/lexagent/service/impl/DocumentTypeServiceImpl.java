package org.lexagent.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.extern.slf4j.Slf4j;
import org.lexagent.Enum.DocumentTypeEnum;
import org.lexagent.mapper.DocumentTypeMapper;
import org.lexagent.model.entity.DocumentType;
import org.lexagent.model.vo.DocumentTypeInfoVO;
import org.lexagent.service.DocumentTypeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 文书类型字典服务实现（V3.0）
 * 表数据量小（管理员维护），每次查询直读库，不做缓存——
 * 保证管理员新增/停用类型后意图识别立即生效
 */
@Slf4j
@Service
public class DocumentTypeServiceImpl implements DocumentTypeService {

    @Autowired
    private DocumentTypeMapper documentTypeMapper;

    @Override
    public List<DocumentType> listEnabled() {
        return documentTypeMapper.selectList(
                new LambdaQueryWrapper<DocumentType>()
                        .eq(DocumentType::getEnabled, 1)
                        .orderByAsc(DocumentType::getSort)
                        .orderByAsc(DocumentType::getId));
    }

    @Override
    public List<DocumentTypeInfoVO> listEnabledSummaries() {
        List<DocumentTypeInfoVO> result = new ArrayList<>();
        for (DocumentType t : listEnabled()) {
            result.add(DocumentTypeInfoVO.builder()
                    .typeCode(t.getTypeCode())
                    .typeName(t.getTypeName())
                    .intentKeywords(t.getIntentKeywords())
                    .build());
        }
        return result;
    }

    @Override
    public List<DocumentType> listAll() {
        return documentTypeMapper.selectList(
                new LambdaQueryWrapper<DocumentType>()
                        .orderByAsc(DocumentType::getSort)
                        .orderByAsc(DocumentType::getId));
    }

    @Override
    public DocumentType getByCode(String typeCode) {
        if (typeCode == null || typeCode.isEmpty()) {
            return null;
        }
        return documentTypeMapper.selectOne(
                new LambdaQueryWrapper<DocumentType>()
                        .eq(DocumentType::getTypeCode, typeCode));
    }

    @Override
    public boolean isTypeEnabled(String typeCode) {
        DocumentType type = getByCode(typeCode);
        return type != null && type.getEnabled() != null && type.getEnabled() == 1;
    }

    @Override
    public String resolveTypeName(String typeCode) {
        DocumentType type = getByCode(typeCode);
        if (type != null && type.getTypeName() != null) {
            return type.getTypeName();
        }
        DocumentTypeEnum enumType = DocumentTypeEnum.fromCode(typeCode);
        return enumType != null ? enumType.getName() : typeCode;
    }
}
