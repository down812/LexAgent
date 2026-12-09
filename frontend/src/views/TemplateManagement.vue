<template>
  <div class="page">
    <div class="toolbar">
      <span class="toolbar-tip">文书类型由本页管理：新增后意图识别、生成、审核、导出全链路立即生效，无需发版</span>
      <div class="toolbar-spacer" />
      <el-button @click="openStats">
        <el-icon><DataAnalysis /></el-icon>使用统计
      </el-button>
      <el-button type="primary" @click="openCreate">
        <el-icon><Plus /></el-icon>新增文书模板
      </el-button>
    </div>

    <div class="card">
      <el-table :data="templates" v-loading="loading" stripe>
        <el-table-column prop="documentType" label="类型编码" width="230" show-overflow-tooltip />
        <el-table-column prop="typeName" label="类型名称" width="150" />
        <el-table-column prop="intentKeywords" label="意图关键词" min-width="220" show-overflow-tooltip />
        <el-table-column prop="sort" label="排序" width="70" align="center" />
        <el-table-column label="模板版本" width="90" align="center">
          <template #default="{ row }">{{ row.templateVersion ? `v${row.templateVersion}` : '未配置' }}</template>
        </el-table-column>
        <el-table-column label="来源" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.builtin ? 'info' : 'success'" effect="plain">
              {{ row.builtin ? '内置' : '自定义' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.enabled ? 'success' : 'danger'" effect="plain">
              {{ row.enabled ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="190" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" @click="openPreview(row)">预览</el-button>
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button
              link
              type="warning"
              :disabled="!row.enabled"
              @click="doDisable(row)"
            >
              停用
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无文书类型" />
        </template>
      </el-table>
    </div>

    <!-- 模板编辑对话框（可视化章节编辑器） -->
    <el-dialog
      v-model="dialogVisible"
      :title="isNew ? '新增文书模板' : `编辑模板：${form.typeName}`"
      width="900px"
      :close-on-click-modal="false"
      top="4vh"
    >
      <!-- 基本信息 -->
      <el-form label-width="92px" size="default">
        <div class="form-grid">
          <el-form-item label="类型编码" required>
            <el-input
              v-model="form.documentType"
              placeholder="如 CIVIL_RECONSIDERATION"
              :disabled="!isNew"
              maxlength="100"
            />
          </el-form-item>
          <el-form-item label="类型名称" required>
            <el-input v-model="form.typeName" placeholder="如 行政复议申请书" maxlength="50" />
          </el-form-item>
        </div>
        <el-form-item label="意图关键词">
          <el-select
            v-model="form.intentKeywords"
            multiple
            filterable
            allow-create
            default-first-option
            placeholder="输入关键词后回车，命中即触发文书意图"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="类型说明">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="2"
            placeholder="一句话说明该文书的使用场景（会注入意图识别提示词，帮助 AI 准确分类）"
            maxlength="500"
            show-word-limit
          />
        </el-form-item>
        <el-form-item label="文书标题">
          <el-input v-model="form.title" placeholder="如 行政复议申请书" maxlength="100" />
        </el-form-item>
      </el-form>

      <!-- 章节编辑器（可视化） -->
      <div class="section-editor">
        <div class="section-editor-head">
          <span class="section-editor-title">章节结构</span>
          <span class="section-editor-tip">三种内容类型：字段型 = 逐项填写的信息区；列表型 = 条目（如诉讼请求）；段落型 = 叙述（如事实与理由）</span>
          <el-button size="small" type="primary" plain @click="addSection">
            <el-icon><Plus /></el-icon>添加章节
          </el-button>
        </div>

        <div v-if="!form.sections.length" class="sections-empty">
          还没有章节，点击右上角「添加章节」开始搭建文书结构
        </div>

        <transition-group name="sec" tag="div">
          <div
            v-for="(sec, idx) in form.sections"
            :key="sec.uid"
            class="section-card"
          >
            <div class="section-card-head">
              <span class="section-order">{{ idx + 1 }}</span>
              <el-input v-model="sec.title" class="sec-title-input" placeholder="章节标题，如 原告信息" />
              <el-select v-model="sec.contentType" class="sec-type-select" size="default">
                <el-option v-for="t in DOC_SECTION_CONTENT_TYPES" :key="t.value" :label="t.label" :value="t.value" />
              </el-select>
              <el-button-group class="section-ops">
                <el-button size="small" :disabled="idx === 0" @click="moveSection(idx, -1)">
                  <el-icon><ArrowUp /></el-icon>
                </el-button>
                <el-button size="small" :disabled="idx === form.sections.length - 1" @click="moveSection(idx, 1)">
                  <el-icon><ArrowDown /></el-icon>
                </el-button>
                <el-button size="small" type="danger" plain @click="removeSection(idx)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </el-button-group>
            </div>

            <div class="section-meta">
              <span class="sec-key-label">章节编码</span>
              <el-input v-model="sec.key" class="sec-key-input" placeholder="如 PLAINTIFF_INFO（大写+下划线）" :disabled="false" />
            </div>

            <!-- 字段型：字段行编辑 -->
            <div v-if="sec.contentType === 'FIELDS'" class="field-table">
              <div v-if="!sec.fields.length" class="field-empty">该章节暂无字段，点击下方按钮添加（如：姓名、身份证号）</div>
              <div v-for="(f, fi) in sec.fields" :key="f.uid" class="field-row">
                <el-input v-model="f.key" class="f-key" placeholder="字段key，如 plaintiff.name">
                  <template #prepend>key</template>
                </el-input>
                <el-input v-model="f.label" class="f-label" placeholder="字段中文名，如 原告姓名" />
                <el-select v-model="f.requiredLevel" class="f-level">
                  <el-option v-for="o in DOC_REQUIRED_LEVEL_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
                </el-select>
                <el-select v-model="f.source" class="f-source" clearable placeholder="信息来源">
                  <el-option v-for="o in DOC_FIELD_SOURCE_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
                </el-select>
                <el-button link type="danger" @click="removeField(sec, fi)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </div>
              <el-button size="small" plain type="primary" @click="addField(sec)">
                <el-icon><Plus /></el-icon>添加字段
              </el-button>
            </div>
            <div v-else class="section-desc">
              {{ sec.contentType === 'LIST' ? '生成时输出条目列表（如逐项诉讼请求）' : '生成时输出叙述段落' }}
            </div>
          </div>
        </transition-group>
      </div>

      <!-- 生成 JSON 预览（高级用户检查用） -->
      <el-collapse class="json-preview">
        <el-collapse-item title="查看生成的模板 JSON（保存内容预览）">
          <pre class="json-block">{{ previewJson }}</pre>
        </el-collapse-item>
      </el-collapse>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="doSave">保存模板</el-button>
      </template>
    </el-dialog>

    <!-- 文书效果预览对话框：模板结构 → 仿真文书排版 + 真实渲染器样例下载 -->
    <el-dialog
      v-model="previewVisible"
      :title="`文书效果预览：${previewRow?.typeName || ''}`"
      width="760px"
      top="4vh"
    >
      <div class="doc-preview-wrap">
        <div class="doc-paper">
          <div class="doc-paper-title">{{ previewDoc.title }}</div>
          <template v-for="sec in previewDoc.sections" :key="sec.type">
            <div class="doc-paper-heading">{{ sec.title }}</div>
            <template v-if="sec.contentType === 'FIELDS'">
              <div v-for="f in sec.fields" :key="f.key" class="doc-paper-field">
                <span class="doc-field-label">{{ f.label }}：</span>
                <span class="doc-field-blank" />
                <el-tag size="small" :type="levelTag(f.requiredLevel)" effect="plain" class="doc-field-tag">
                  {{ levelLabel(f.requiredLevel) }}
                </el-tag>
              </div>
            </template>
            <template v-else-if="sec.contentType === 'LIST'">
              <div class="doc-paper-line">1. ＿＿＿＿＿＿＿＿＿＿＿＿＿＿＿＿＿＿＿＿</div>
              <div class="doc-paper-line">2. ＿＿＿＿＿＿＿＿＿＿＿＿＿＿＿＿＿＿＿＿</div>
              <div class="doc-paper-note">（条目由 AI 结合案件事实与用户要求逐项生成）</div>
            </template>
            <template v-else>
              <div class="doc-paper-para">
                该部分由 AI 结合案件事实、证据与用户要求生成叙述性内容；缺失的具体信息以【待补充】占位，不会编造。
              </div>
            </template>
          </template>
          <div class="doc-paper-closing">此致</div>
          <div class="doc-paper-closing">＿＿＿＿人民法院</div>
        </div>
      </div>
      <template #footer>
        <el-button @click="previewVisible = false">关闭</el-button>
        <el-button :loading="exportingPreview === 'DOCX'" @click="doSampleExport('DOCX')">
          导出样例 Word
        </el-button>
        <el-button type="primary" :loading="exportingPreview === 'PDF'" @click="doSampleExport('PDF')">
          导出样例 PDF
        </el-button>
      </template>
    </el-dialog>

    <!-- 使用统计对话框 -->
    <el-dialog v-model="statsVisible" title="模板使用统计" width="760px">
      <div class="stats-cards">
        <div class="stats-card">
          <div class="stats-label">文书类型数</div>
          <div class="stats-value">{{ stats.length }}</div>
        </div>
        <div class="stats-card">
          <div class="stats-label">文书生成总量</div>
          <div class="stats-value">{{ statsTotal }}</div>
        </div>
        <div class="stats-card">
          <div class="stats-label">近 30 天新增</div>
          <div class="stats-value">{{ statsLast30 }}</div>
        </div>
        <div class="stats-card">
          <div class="stats-label">已确认文书</div>
          <div class="stats-value">{{ statsConfirmed }}</div>
        </div>
      </div>
      <el-table :data="stats" v-loading="statsLoading" size="small" max-height="380">
        <el-table-column prop="typeName" label="文书类型" min-width="150" />
        <el-table-column prop="docCount" label="文书总数" width="90" align="center" />
        <el-table-column prop="last30Count" label="近30天" width="80" align="center" />
        <el-table-column prop="confirmedCount" label="已确认" width="80" align="center" />
        <el-table-column label="审核通过率" min-width="160">
          <template #default="{ row }">
            <el-progress
              v-if="row.reviewPassRate != null && row.docCount > 0"
              :percentage="row.reviewPassRate"
              :stroke-width="10"
              :status="row.reviewPassRate >= 80 ? 'success' : row.reviewPassRate >= 50 ? '' : 'exception'"
            />
            <span v-else class="stats-none">暂无数据</span>
          </template>
        </el-table-column>
        <el-table-column prop="lastGeneratedAt" label="最近生成" width="160" />
        <template #empty>
          <el-empty description="暂无统计数据" />
        </template>
      </el-table>
      <template #footer>
        <el-button @click="statsVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed } from 'vue'
import { Plus, Delete, ArrowUp, ArrowDown, DataAnalysis } from '@element-plus/icons-vue'
import {
  adminListTemplates,
  createDocumentTemplate,
  updateDocumentTemplate,
  disableDocumentTemplate,
  templateUsageStats,
  sampleExport,
  saveBlob
} from '@/api/document'
import {
  DOC_REQUIRED_LEVEL_OPTIONS,
  DOC_FIELD_SOURCE_OPTIONS,
  DOC_SECTION_CONTENT_TYPES
} from '@/constants'

// ===== 列表 =====
const templates = ref([])
const loading = ref(false)

async function loadList() {
  loading.value = true
  try {
    const res = await adminListTemplates()
    templates.value = res.data || []
  } catch {
    // 拦截器已提示
  } finally {
    loading.value = false
  }
}
loadList()

// ===== 编辑器模型 =====
const dialogVisible = ref(false)
const isNew = ref(true)
const saving = ref(false)
let uidSeed = 1
const uid = () => `u${uidSeed++}`

const defaultRules = {
  missingFieldPolicy: 'REQUIRED缺失时向用户追问；用户选择跳过则使用【待补充】占位符标记，不得编造',
  placeholder: '【待补充：{fieldLabel}】'
}

const form = ref(newForm())

function newForm() {
  return {
    documentType: '',
    typeName: '',
    intentKeywords: [],
    description: '',
    sort: 99,
    title: '',
    sections: [],
    // 保留被编辑模板原有的 rules 扩展（如 closingTemplate），保存时原样带回
    rulesRaw: null
  }
}

// ===== 可视化操作 =====
function addSection() {
  form.value.sections.push({
    uid: uid(),
    key: '',
    title: '',
    contentType: 'PARAGRAPH',
    fields: []
  })
}

function removeSection(idx) {
  form.value.sections.splice(idx, 1)
}

function moveSection(idx, dir) {
  const target = idx + dir
  const arr = form.value.sections
  if (target < 0 || target >= arr.length) return
  ;[arr[idx], arr[target]] = [arr[target], arr[idx]]
}

function addField(sec) {
  sec.fields.push({ uid: uid(), key: '', label: '', requiredLevel: 'RECOMMENDED', source: '' })
}

function removeField(sec, fi) {
  sec.fields.splice(fi, 1)
}

// ===== 模型 → JSON（可视化结构自动转换） =====
function buildTemplateJson() {
  return JSON.stringify(
    {
      title: form.value.title || form.value.typeName || '法律文书',
      sections: form.value.sections.map((s) => ({
        type: s.key,
        title: s.title,
        contentType: s.contentType,
        ...(s.contentType === 'FIELDS'
          ? { fields: s.fields.map((f) => f.key) }
          : {})
      }))
    },
    null,
    2
  )
}

function buildFieldSchema() {
  const fields = []
  for (const s of form.value.sections) {
    if (s.contentType !== 'FIELDS') continue
    for (const f of s.fields) {
      fields.push({
        key: f.key,
        label: f.label,
        requiredLevel: f.requiredLevel,
        ...(f.source ? { source: f.source } : {}),
        section: s.key
      })
    }
  }
  return JSON.stringify(
    {
      fields,
      rules: form.value.rulesRaw || defaultRules
    },
    null,
    2
  )
}

const previewJson = computed(() => {
  try {
    return `template_json:\n${buildTemplateJson()}\n\nfield_schema:\n${buildFieldSchema()}`
  } catch {
    return ''
  }
})

// ===== JSON → 模型（编辑内置模板时反向解析） =====
function loadIntoEditor(row) {
  const f = newForm()
  f.documentType = row.documentType || ''
  f.typeName = row.typeName || ''
  f.intentKeywords = (row.intentKeywords || '')
    .split(/[,，]/)
    .map((k) => k.trim())
    .filter(Boolean)
  f.description = row.description || ''
  f.sort = row.sort ?? 99

  if (row.templateJson) {
    try {
      const tj = JSON.parse(row.templateJson)
      f.title = tj.title || ''
      const fsRaw = row.fieldSchema ? safeParse(row.fieldSchema) : null
      f.rulesRaw = fsRaw?.rules && typeof fsRaw.rules === 'object' ? fsRaw.rules : null
      const schemaFields = fsRaw?.fields || []
      const sections = Array.isArray(tj.sections) ? tj.sections : []
      f.sections = sections.map((s, i) => {
        const contentType = s.contentType || 'PARAGRAPH'
        const sec = {
          uid: uid(),
          key: s.type || `SECTION_${i + 1}`,
          title: s.title || '',
          contentType,
          fields: []
        }
        if (contentType === 'FIELDS') {
          // 优先按 section 匹配字段清单；模板内 fields 数组兜底补齐
          const matched = schemaFields.filter((sf) => sf.section === s.type)
          const keys = Array.isArray(s.fields) ? s.fields : []
          const matchedKeys = new Set(matched.map((m) => m.key))
          for (const m of matched) {
            sec.fields.push({
              uid: uid(),
              key: m.key,
              label: m.label,
              requiredLevel: m.requiredLevel || 'RECOMMENDED',
              source: m.source || ''
            })
          }
          for (const k of keys) {
            if (!matchedKeys.has(k)) {
              sec.fields.push({ uid: uid(), key: k, label: k, requiredLevel: 'RECOMMENDED', source: '' })
            }
          }
        }
        return sec
      })
    } catch {
      ElMessage.warning('模板 JSON 解析失败，已打开空白编辑器')
    }
  }
  form.value = f
}

function safeParse(text) {
  try {
    return JSON.parse(text)
  } catch {
    return null
  }
}

// ===== 打开对话框 =====
function openCreate() {
  isNew.value = true
  form.value = newForm()
  dialogVisible.value = true
}

function openEdit(row) {
  isNew.value = false
  loadIntoEditor(row)
  dialogVisible.value = true
}

// ===== 保存（前端先校验，后端二次结构校验兜底） =====
function validate() {
  if (!form.value.documentType.trim()) return '类型编码不能为空'
  if (!form.value.typeName.trim()) return '类型中文名不能为空'
  if (!form.value.sections.length) return '至少需要一个章节'
  const secKeys = new Set()
  const fieldKeys = new Set()
  for (let i = 0; i < form.value.sections.length; i++) {
    const s = form.value.sections[i]
    if (!s.key.trim()) return `第 ${i + 1} 个章节缺少章节编码`
    if (!/^[A-Za-z][A-Za-z0-9_]*$/.test(s.key.trim())) {
      return `章节编码「${s.key}」只能是字母/数字/下划线`
    }
    if (secKeys.has(s.key.trim().toUpperCase())) {
      return `章节编码重复：${s.key}`
    }
    secKeys.add(s.key.trim().toUpperCase())
    if (!s.title.trim()) return `章节「${s.key}」缺少标题`
    if (s.contentType === 'FIELDS') {
      for (let j = 0; j < s.fields.length; j++) {
        const f = s.fields[j]
        if (!f.key.trim()) return `章节「${s.key}」第 ${j + 1} 个字段缺少 key`
        if (!f.label.trim()) return `字段「${f.key}」缺少中文名`
        if (fieldKeys.has(f.key.trim())) {
          return `字段 key 重复：${f.key}`
        }
        fieldKeys.add(f.key.trim())
      }
    }
  }
  return ''
}

async function doSave() {
  const err = validate()
  if (err) {
    ElMessage.warning(err)
    return
  }
  saving.value = true
  try {
    const payload = {
      documentType: form.value.documentType.trim(),
      typeName: form.value.typeName.trim(),
      intentKeywords: form.value.intentKeywords.join(','),
      description: form.value.description,
      sort: form.value.sort,
      templateJson: buildTemplateJson(),
      fieldSchema: buildFieldSchema()
    }
    const res = isNew.value
      ? await createDocumentTemplate(payload)
      : await updateDocumentTemplate(payload)
    ElMessage.success(`模板已保存（v${res.data.templateVersion}），全链路立即生效`)
    dialogVisible.value = false
    loadList()
  } catch {
    // 拦截器已提示（含后端结构校验错误）
  } finally {
    saving.value = false
  }
}

// ===== 停用 =====
async function doDisable(row) {  try {
    await ElMessageBox.confirm(
      `确定停用「${row.typeName}」？停用后不能再生成该类型文书，已有文书仍可编辑与导出。`,
      '停用确认',
      { confirmButtonText: '停用', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await disableDocumentTemplate(row.documentType)
    ElMessage.success('类型已停用')
    loadList()
  } catch {
    // 拦截器已提示
  }
}

// ===== 文书效果预览 =====
const previewVisible = ref(false)
const previewRow = ref(null)
const exportingPreview = ref('')

/** 模板结构 → 仿真文书预览数据 */
const previewDoc = computed(() => {
  const row = previewRow.value || {}
  let title = row.typeName || '法律文书'
  let sections = []
  if (row.templateJson) {
    try {
      const tj = JSON.parse(row.templateJson)
      title = tj.title || title
      const fsRaw = row.fieldSchema ? safeParse(row.fieldSchema) : null
      const schemaFields = fsRaw?.fields || []
      sections = (Array.isArray(tj.sections) ? tj.sections : []).map((s) => ({
        type: s.type,
        title: s.title,
        contentType: s.contentType || 'PARAGRAPH',
        fields:
          s.contentType === 'FIELDS'
            ? schemaFields
                .filter((f) => f.section === s.type)
                .map((f) => ({ key: f.key, label: f.label, requiredLevel: f.requiredLevel }))
            : []
      }))
    } catch {
      // 解析失败时展示类型名
    }
  }
  return { title, sections }
})

function openPreview(row) {
  previewRow.value = row
  previewVisible.value = true
}

function levelLabel(level) {
  const opt = DOC_REQUIRED_LEVEL_OPTIONS.find((o) => o.value === level)
  return opt ? level : level || 'RECOMMENDED'
}

function levelTag(level) {
  if (level === 'REQUIRED') return 'danger'
  if (level === 'OPTIONAL') return 'info'
  return 'warning'
}

/** 样例导出：真实 DOCX/PDF 渲染器渲染模板骨架（纯占位符） */
async function doSampleExport(type) {
  const row = previewRow.value
  if (!row || exportingPreview.value) return
  exportingPreview.value = type
  try {
    const blob = await sampleExport(row.documentType, type)
    // 文件名从 Content-Disposition 解析（filename*=UTF-8''xxx）
    const fileName = `样例-${row.typeName || row.documentType}.${type.toLowerCase()}`
    saveBlob(blob, fileName)
    ElMessage.success(`${type === 'PDF' ? 'PDF' : 'Word'} 样例导出成功`)
  } catch (err) {
    if (err?.fromBlob) {
      ElMessage.error(err.message)
    }
    // 其余错误拦截器已提示
  } finally {
    exportingPreview.value = ''
  }
}

// ===== 使用统计 =====
const statsVisible = ref(false)
const statsLoading = ref(false)
const stats = ref([])

const statsTotal = computed(() => stats.value.reduce((sum, s) => sum + (s.docCount || 0), 0))
const statsLast30 = computed(() => stats.value.reduce((sum, s) => sum + (s.last30Count || 0), 0))
const statsConfirmed = computed(() => stats.value.reduce((sum, s) => sum + (s.confirmedCount || 0), 0))

async function openStats() {
  statsVisible.value = true
  statsLoading.value = true
  try {
    const res = await templateUsageStats()
    stats.value = res.data || []
  } catch {
    // 拦截器已提示
  } finally {
    statsLoading.value = false
  }
}
</script>

<style scoped>
.toolbar-tip {
  font-size: 12px;
  color: var(--color-text-secondary);
}

.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 20px;
}

/* 章节编辑器 */
.section-editor {
  margin-top: 8px;
  padding: 12px;
  background: var(--color-bg);
  border-radius: 10px;
}

.section-editor-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}

.section-editor-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-primary);
  flex-shrink: 0;
}

.section-editor-tip {
  flex: 1;
  font-size: 11px;
  color: var(--color-text-muted);
  line-height: 1.5;
}

.sections-empty {
  padding: 24px;
  text-align: center;
  font-size: 12px;
  color: var(--color-text-muted);
  border: 1px dashed var(--color-border);
  border-radius: 8px;
}

.section-card {
  background: #fff;
  border: 1px solid var(--color-border-light);
  border-radius: 10px;
  padding: 10px 12px;
  margin-bottom: 8px;
}

.section-card-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.section-order {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: var(--color-primary-bg);
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.sec-title-input {
  flex: 1;
}

.sec-type-select {
  width: 240px;
  flex-shrink: 0;
}

.section-ops {
  flex-shrink: 0;
}

.section-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}

.sec-key-label {
  font-size: 11px;
  color: var(--color-text-muted);
  flex-shrink: 0;
}

.sec-key-input {
  width: 320px;
}

.field-table {
  margin-top: 10px;
  padding: 10px;
  background: var(--color-bg);
  border-radius: 8px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.field-empty {
  font-size: 12px;
  color: var(--color-text-muted);
  text-align: center;
  padding: 6px;
}

.field-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.f-key {
  width: 220px;
  flex-shrink: 0;
}

.f-label {
  flex: 1;
}

.f-level {
  width: 200px;
  flex-shrink: 0;
}

.f-source {
  width: 150px;
  flex-shrink: 0;
}

.section-desc {
  margin-top: 8px;
  font-size: 12px;
  color: var(--color-text-muted);
}

.json-preview {
  margin-top: 12px;
}

.json-block {
  font-family: var(--font-mono, monospace);
  font-size: 11px;
  line-height: 1.7;
  max-height: 280px;
  overflow: auto;
  margin: 0;
  white-space: pre-wrap;
}

/* 章节增删动画 */
.sec-enter-active,
.sec-leave-active {
  transition: all 0.2s ease;
}

.sec-enter-from,
.sec-leave-to {
  opacity: 0;
  transform: translateY(-6px);
}

/* ===== 文书效果预览（仿真纸张排版） ===== */
.doc-preview-wrap {
  display: flex;
  /* 关键：阻止纸张被 stretch 到容器限高（62vh），否则内容溢出纸张白底 */
  align-items: flex-start;
  justify-content: center;
  max-height: 62vh;
  overflow-y: auto;
  padding: 12px;
  background: var(--color-bg);
  border-radius: 10px;
}

.doc-paper {
  width: 100%;
  max-width: 560px;
  background: #fff;
  border: 1px solid var(--color-border-light);
  border-radius: 6px;
  padding: 32px 40px;
  font-size: 13px;
  line-height: 1.9;
  color: var(--color-text);
}

.doc-paper-title {
  text-align: center;
  font-size: 18px;
  font-weight: 600;
  margin-bottom: 20px;
}

.doc-paper-heading {
  font-size: 14px;
  font-weight: 600;
  margin: 14px 0 8px;
}

.doc-paper-field {
  display: flex;
  align-items: baseline;
  gap: 8px;
  padding: 2px 0 2px 2em;
}

.doc-field-label {
  flex-shrink: 0;
  color: var(--color-text);
}

.doc-field-blank {
  flex: 1;
  max-width: 220px;
  border-bottom: 1px solid var(--color-border);
  height: 1em;
}

.doc-field-tag {
  flex-shrink: 0;
}

.doc-paper-line {
  padding: 2px 0 2px 2em;
  color: var(--color-text-secondary);
}

.doc-paper-note {
  padding: 2px 0 2px 2em;
  font-size: 11px;
  color: var(--color-text-muted);
}

.doc-paper-para {
  margin: 4px 0 4px 2em;
  padding: 10px 12px;
  background: var(--color-bg);
  border-radius: 6px;
  font-size: 12px;
  color: var(--color-text-secondary);
}

.doc-paper-closing {
  text-align: left;
  margin-top: 8px;
}

/* ===== 使用统计 ===== */
.stats-cards {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
  margin-bottom: 14px;
}

.stats-card {
  background: var(--color-bg);
  border-radius: 10px;
  padding: 14px 16px;
}

.stats-label {
  font-size: 12px;
  color: var(--color-text-muted);
}

.stats-value {
  font-size: 24px;
  font-weight: 600;
  color: var(--color-primary);
  margin-top: 4px;
}

.stats-none {
  font-size: 12px;
  color: var(--color-text-muted);
}
</style>
