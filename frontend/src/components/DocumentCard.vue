<template>
  <div class="document-card">
    <!-- 已生成文书卡片（status=DRAFT） -->
    <div v-if="isDraft" class="card-body draft">
      <div class="card-head">
        <span class="card-icon"><el-icon><Document /></el-icon></span>
        <div class="card-title-wrap">
          <div class="card-title">{{ result.title || result.documentName }}</div>
          <div class="card-sub">
            <el-tag size="small" type="primary">{{ documentName }}</el-tag>
            <el-tag v-if="reviewTagType" size="small" :type="reviewTagType">
              {{ reviewTagText }}
            </el-tag>
            <el-tag v-if="result.missingFields && result.missingFields.length" size="small" type="warning">
              含 {{ result.missingFields.length }} 处待补充
            </el-tag>
          </div>
        </div>
        <span v-if="confidenceText" class="confidence" :class="result.reviewPassed ? 'ok' : 'warn'">
          可信度 {{ confidenceText }}
        </span>
      </div>
      <div class="card-review" v-if="result.reviewComment">
        {{ result.reviewComment }}
      </div>
      <div class="card-hint" v-if="placeholderHint">
        {{ placeholderHint }}
      </div>
      <div class="card-actions">
        <el-button type="primary" size="small" @click="$emit('open-editor', result.documentId)">
          <el-icon><EditPen /></el-icon>
          在线编辑
        </el-button>
        <el-button size="small" :loading="exporting === 'DOCX'" @click="handleExport('DOCX')">
          导出 Word
        </el-button>
        <el-button size="small" :loading="exporting === 'PDF'" @click="handleExport('PDF')">
          导出 PDF
        </el-button>
      </div>
    </div>

    <!-- 待补充信息卡片（status=NEEDS_INFO） -->
    <div v-else-if="isNeedsInfo" class="card-body needs-info">
      <div class="card-head">
        <span class="card-icon warn"><el-icon><WarningFilled /></el-icon></span>
        <div class="card-title-wrap">
          <div class="card-title">生成{{ documentName }}还需要补充信息</div>
          <div class="card-sub">
            系统不会编造身份证号、金额、日期等信息，请补充后重试，或跳过以【待补充】占位
          </div>
        </div>
      </div>
      <ul class="missing-list">
        <li v-for="field in result.missingFields" :key="field.key">
          <el-tag size="small" :type="field.requiredLevel === 'REQUIRED' ? 'danger' : 'info'">
            {{ field.requiredLevel === 'REQUIRED' ? '必须' : '建议' }}
          </el-tag>
          <span class="missing-label">{{ field.label }}</span>
          <span class="missing-question">{{ field.question }}</span>
        </li>
      </ul>
      <div class="card-actions">
        <el-button size="small" @click="$emit('skip-missing')">跳过缺失项，占位生成</el-button>
        <span class="missing-tip">也可直接在下方输入框回复补充信息后重试</span>
      </div>
    </div>

    <!-- 生成失败卡片 -->
    <div v-else-if="isFailed" class="card-body failed">
      <div class="card-head">
        <span class="card-icon danger"><el-icon><CircleCloseFilled /></el-icon></span>
        <div class="card-title-wrap">
          <div class="card-title">文书生成失败</div>
          <div class="card-sub">{{ result.message || '请稍后重试' }}</div>
        </div>
      </div>
    </div>

    <!-- 普通咨询（status=NOT_DOCUMENT，仅占位展示） -->
    <div v-else class="card-body plain">
      <div class="card-sub">{{ result.message || '该请求不是文书生成需求' }}</div>
    </div>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { exportDocument, downloadExport, saveBlob } from '@/api/document'
import {
  DOCUMENT_TYPE_LABELS,
  DOC_RESULT_STATUS
} from '@/constants'

const props = defineProps({
  /** DocumentGenerateResult（document_card / done 事件 data 或历史消息解析结果） */
  result: { type: Object, required: true }
})

defineEmits(['open-editor', 'skip-missing'])

const exporting = ref('')

/** 导出并触发下载（验收 21.5.7：待补充字段在导出前提示） */
async function handleExport(type) {
  const docId = props.result?.documentId
  if (!docId || docId < 0 || exporting.value) return

  const placeholderCount = props.result?.missingFields?.length || 0
  if (placeholderCount > 0) {
    try {
      await ElMessageBox.confirm(
        `文书含 ${placeholderCount} 处待补充字段，导出文件中对应位置将保留【待补充】占位符。是否继续导出？`,
        '导出提示',
        { confirmButtonText: '继续导出', cancelButtonText: '取消', type: 'warning' }
      )
    } catch {
      return
    }
  }

  exporting.value = type
  try {
    const res = await exportDocument(docId, type)
    const blob = await downloadExport(res.data.exportId)
    saveBlob(blob, res.data.fileName)
    ElMessage.success(`${type === 'PDF' ? 'PDF' : 'Word'} 文件导出成功`)
  } catch (err) {
    if (err?.fromBlob) {
      // blob 下载错误未经过拦截器提示
      ElMessage.error(err.message)
    }
    // 其余错误拦截器已提示
  } finally {
    exporting.value = ''
  }
}

const status = computed(() => props.result?.status)
const isDraft = computed(() => status.value === DOC_RESULT_STATUS.DRAFT)
const isNeedsInfo = computed(() => status.value === DOC_RESULT_STATUS.NEEDS_INFO)
const isFailed = computed(() => status.value === DOC_RESULT_STATUS.FAILED)

const documentName = computed(
  () => props.result?.documentName || DOCUMENT_TYPE_LABELS[props.result?.documentType] || '法律文书'
)

const reviewTagText = computed(() => {
  if (props.result?.reviewPassed === true) return '审核通过'
  if (props.result?.reviewPassed === false) return '审核存在风险'
  return ''
})
const reviewTagType = computed(() => {
  if (props.result?.reviewPassed === true) return 'success'
  if (props.result?.reviewPassed === false) return 'warning'
  return ''
})

const confidenceText = computed(() =>
  props.result?.confidenceScore != null ? String(props.result.confidenceScore) : ''
)

/** 占位符提示：有缺失字段且已生成时提醒用户编辑器中补齐 */
const placeholderHint = computed(() => {
  const list = props.result?.missingFields
  if (isDraft.value && list && list.length) {
    return `存在待补充字段（${list.map((f) => f.label).join('、')}），编辑器中以【待补充】标注`
  }
  return ''
})
</script>

<style scoped>
.document-card {
  max-width: 560px;
}

.card-body {
  border: 1px solid var(--el-border-color-light);
  border-radius: 10px;
  padding: 14px 16px;
  background: var(--el-bg-color);
}

.card-body.draft {
  border-left: 3px solid var(--el-color-primary);
}

.card-body.needs-info {
  border-left: 3px solid var(--el-color-warning);
}

.card-body.failed {
  border-left: 3px solid var(--el-color-danger);
}

.card-head {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.card-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 8px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-size: 18px;
  flex-shrink: 0;
}

.card-icon.warn {
  background: var(--el-color-warning-light-9);
  color: var(--el-color-warning);
}

.card-icon.danger {
  background: var(--el-color-danger-light-9);
  color: var(--el-color-danger);
}

.card-title-wrap {
  flex: 1;
  min-width: 0;
}

.card-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  line-height: 1.4;
}

.card-sub {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-top: 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.5;
}

.confidence {
  font-size: 12px;
  flex-shrink: 0;
  padding: 2px 8px;
  border-radius: 10px;
}

.confidence.ok {
  color: var(--el-color-success);
  background: var(--el-color-success-light-9);
}

.confidence.warn {
  color: var(--el-color-warning);
  background: var(--el-color-warning-light-9);
}

.card-review {
  margin-top: 10px;
  padding: 8px 10px;
  background: var(--el-fill-color-light);
  border-radius: 6px;
  font-size: 12px;
  color: var(--el-text-color-regular);
  line-height: 1.6;
}

.card-hint {
  margin-top: 8px;
  font-size: 12px;
  color: var(--el-color-warning);
}

.card-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 12px;
}

.missing-list {
  margin: 12px 0 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.missing-list li {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 12px;
  line-height: 1.5;
}

.missing-label {
  color: var(--el-text-color-primary);
  font-weight: 500;
  flex-shrink: 0;
}

.missing-question {
  color: var(--el-text-color-secondary);
}

.missing-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.card-body.plain {
  border-style: dashed;
}
</style>
