<template>
  <div class="streaming-answer">
    <!-- 可信度元信息（核验完成后出现） -->
    <div class="answer-meta" v-if="answer.confidenceScore != null">
      <span class="meta-badge" :class="answer.reviewPassed ? 'pass' : 'warn'">
        <el-icon><CircleCheck v-if="answer.reviewPassed" /><WarningFilled v-else /></el-icon>
        {{ answer.reviewPassed ? '审核通过' : '需人工复核' }}
      </span>
      <span class="meta-score-label">可信度</span>
      <el-progress :percentage="answer.confidenceScore" :color="confidenceColor" :stroke-width="6" class="meta-score-bar" :show-text="false" />
      <span class="meta-score-value">{{ answer.confidenceScore }}</span>
    </div>

    <!-- 初步判断：串行打字（轮到本模块才出现标题） -->
    <section v-if="typed.preliminaryJudgment">
      <h3><span class="section-icon"><el-icon><Document /></el-icon></span>初步判断</h3>
      <p class="judgment-text pre-wrap">{{ typed.preliminaryJudgment }}<span v-if="isTyping('preliminaryJudgment')" class="cursor">▌</span></p>
    </section>

    <!-- 法律依据：卡片即时淡入（不参与打字链） -->
    <section v-if="answer.legalBasis?.length">
      <h3><span class="section-icon"><el-icon><Reading /></el-icon></span>法律依据</h3>
      <div v-for="(item, i) in answer.legalBasis" :key="i" class="basis-card slide-in" :style="{ animationDelay: i * 0.12 + 's' }">
        <div class="basis-head">
          <span class="basis-law">{{ item.lawName }}</span>
          <el-tag type="info" effect="plain" size="small">{{ item.articleNo }}</el-tag>
        </div>
        <p class="basis-content">{{ item.content }}</p>
      </div>
    </section>

    <!-- 结合你的情况：串行打字 + 实时 markdown -->
    <section v-if="typed.caseAnalysis">
      <h3><span class="section-icon"><el-icon><View /></el-icon></span>结合你的情况</h3>
      <div class="markdown-body" v-html="caseAnalysisHtml"></div>
      <span v-if="isTyping('caseAnalysis')" class="cursor">▌</span>
    </section>

    <!-- 处理建议：串行逐条打字 -->
    <section v-if="typedLists.suggestions.length">
      <h3><span class="section-icon"><el-icon><Promotion /></el-icon></span>处理建议</h3>
      <ol class="suggestion-list">
        <li v-for="(s, i) in answer.suggestions" :key="i">
          {{ typedLists.suggestions[i] || '' }}<span v-if="listTyping('suggestions', i)" class="cursor">▌</span>
        </li>
      </ol>
    </section>

    <!-- 证据引用：串行逐条打字 -->
    <section v-if="typedLists.evidenceReferences.length">
      <h3><span class="section-icon"><el-icon><FolderChecked /></el-icon></span>证据引用</h3>
      <div v-for="(ev, i) in answer.evidenceReferences" :key="i" class="evidence-ref-item">
        <el-icon><Link /></el-icon>
        <span>{{ typedLists.evidenceReferences[i] || '' }}<span v-if="listTyping('evidenceReferences', i)" class="cursor">▌</span></span>
      </div>
    </section>

    <!-- 需要补充的信息：串行逐条打字（补充交互在最终回答里） -->
    <section v-if="typedLists.missingInfo.length">
      <h3><span class="section-icon"><el-icon><QuestionFilled /></el-icon></span>需要您补充的信息</h3>
      <div v-for="(m, i) in answer.missingInfo" :key="i" class="missing-item">
        <span class="missing-text">{{ typedLists.missingInfo[i] || '' }}<span v-if="listTyping('missingInfo', i)" class="cursor">▌</span></span>
      </div>
    </section>

    <!-- 风险提示：串行打字 -->
    <section v-if="typed.riskWarning" class="risk-section">
      <h3><span class="section-icon warning"><el-icon><WarningFilled /></el-icon></span>风险提示</h3>
      <el-alert type="warning" :closable="false" show-icon>
        {{ typed.riskWarning }}<span v-if="isTyping('riskWarning')" class="cursor">▌</span>
      </el-alert>
    </section>
  </div>
</template>

<script setup>
import { marked } from 'marked'
import DOMPurify from 'dompurify'

const props = defineProps({
  answer: { type: Object, required: true },
  /** 后端已推送全部字段（CONTENT 已到达）——用于判断何时通知父组件切换最终回答 */
  allReceived: { type: Boolean, default: false }
})

const emit = defineEmits(['typing-finished'])

// ===== 串行打字机引擎 =====
// 除法律依据（即时淡入卡片）外的所有模块进入同一条全局串行队列：
//   顺序：初步判断 → 结合你的情况 → 处理建议 → 证据引用 → 需要补充的信息 → 风险提示
//   前一个模块打完字后才轮到下一个模块，整页形成一条连续的流式输出
// 队列任务带 moduleIndex：后推送的前序模块内容能按模板顺序插入队列正确位置
const MODULE_ORDER = [
  { kind: 'text', field: 'preliminaryJudgment' },
  { kind: 'text', field: 'caseAnalysis' },
  { kind: 'list', field: 'suggestions' },
  { kind: 'list', field: 'evidenceReferences' },
  { kind: 'list', field: 'missingInfo' },
  { kind: 'text', field: 'riskWarning' }
]
const MODULE_INDEX = Object.fromEntries(MODULE_ORDER.map((m, i) => [m.field, i]))

const typed = reactive({ preliminaryJudgment: '', caseAnalysis: '', riskWarning: '' })
const typedLists = reactive({ suggestions: [], evidenceReferences: [], missingInfo: [] })
// 已入队的完整内容（避免同一模块重复入队）
const queuedText = reactive({ preliminaryJudgment: '', caseAnalysis: '', riskWarning: '' })
const queuedLists = reactive({ suggestions: [], evidenceReferences: [], missingInfo: [] })
const typingField = ref('') // 当前正在打字的文本字段

// ===== 全局串行队列 worker =====
const queue = []
const workerActive = ref(false) // 响应式：队列是否在打字中
let worker = null

function enqueue(text, apply, moduleIndex, field) {
  const task = { text, i: 0, apply, moduleIndex, field }
  // 按模块序号插入：保证队列顺序 = 模板顺序
  let insertAt = queue.length
  for (let k = 0; k < queue.length; k++) {
    if (queue[k].moduleIndex > moduleIndex) {
      insertAt = k
      break
    }
  }
  queue.splice(insertAt, 0, task)
  if (!worker) {
    worker = setInterval(workerStep, 16)
    workerActive.value = true
  }
}

function workerStep() {
  if (!queue.length) {
    clearInterval(worker)
    worker = null
    workerActive.value = false
    return
  }
  const task = queue[0]
  const kind = MODULE_ORDER[task.moduleIndex]?.kind || 'text'
  // 文本约 1.5 秒打完（/150）；列表条目约 0.8 秒（/80），最小步长 2 字符
  const step = Math.max(2, Math.ceil(task.text.length / (kind === 'list' ? 80 : 150)))
  task.i = Math.min(task.i + step, task.text.length)
  task.apply(task.text.slice(0, task.i))
  if (task.i >= task.text.length) {
    queue.shift()
    if (task.field === typingField.value) typingField.value = ''
  }
}

// 打字全部完成（队列空 + worker 停止）时通知父组件
const isIdle = computed(() => queue.length === 0 && !workerActive.value)

watch(
  () => [props.allReceived, isIdle.value],
  ([allReceived, idle]) => {
    if (allReceived && idle) emit('typing-finished')
  },
  { immediate: true }
)

watch(
  () => props.answer,
  (val) => {
    for (const mod of MODULE_ORDER) {
      const field = mod.field
      if (mod.kind === 'text') {
        const full = val?.[field] || ''
        if (full && queuedText[field] !== full) {
          const isNew = !queuedText[field]
          queuedText[field] = full
          enqueue(full, (chunk) => {
            typed[field] = chunk
          }, MODULE_INDEX[field], field)
          if (isNew && !typingField.value) typingField.value = field
        }
      } else {
        const fullList = val?.[field] || []
        // 占位长度对齐，保证 v-for（遍历 full 列表）有对应显示位
        while (typedLists[field].length < fullList.length) typedLists[field].push('')
        while (queuedLists[field].length < fullList.length) queuedLists[field].push('')
        for (let i = 0; i < fullList.length; i++) {
          const full = fullList[i]
          if (full && queuedLists[field][i] !== full) {
            queuedLists[field][i] = full
            enqueue(full, (chunk) => {
              typedLists[field][i] = chunk
            }, MODULE_INDEX[field], field)
          }
        }
      }
    }
  },
  { deep: true, immediate: true }
)

onBeforeUnmount(() => {
  if (worker) clearInterval(worker)
})

function isTyping(field) {
  // 正在打字中：已有部分内容且未打完
  const full = props.answer?.[field] || ''
  return !!typed[field] && typed[field] !== full
}

/** 列表条目正在打字中（用于显示光标） */
function listTyping(field, i) {
  const full = props.answer?.[field]?.[i] || ''
  const shown = typedLists[field][i] || ''
  return !!shown && shown.length < full.length
}

const confidenceColor = computed(() => {
  const s = props.answer.confidenceScore
  if (s >= 80) return '#67c23a'
  if (s >= 60) return '#e6a23c'
  return '#f56c6c'
})

/** 结合你的情况：打字过程中对已显示部分实时 markdown 渲染（块级元素渐进出现） */
const caseAnalysisHtml = computed(() => {
  const text = typed.caseAnalysis || ''
  if (!text) return ''
  return DOMPurify.sanitize(marked.parse(text))
})
</script>

<style scoped>
.streaming-answer {
  display: flex;
  flex-direction: column;
  gap: 20px;
}
.answer-meta {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.meta-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 10px;
  border-radius: 20px;
  font-weight: 500;
}
.meta-badge.pass {
  color: var(--color-success);
  background: rgba(103, 194, 58, 0.1);
}
.meta-badge.warn {
  color: var(--color-warning);
  background: rgba(230, 162, 60, 0.12);
}
.meta-score-bar {
  width: 120px;
}
.meta-score-value {
  font-weight: 600;
  color: var(--color-primary);
}
section h3 {
  font-size: 15px;
  font-weight: 600;
  color: var(--color-primary);
  margin-bottom: 10px;
  display: flex;
  align-items: center;
  gap: 8px;
}
.section-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border-radius: 8px;
  background: var(--color-primary-bg);
  color: var(--color-primary);
  font-size: 14px;
}
.section-icon.warning {
  background: rgba(230, 162, 60, 0.12);
  color: var(--color-warning);
}
.judgment-text {
  font-size: 14px;
  line-height: 1.85;
  color: var(--color-text);
  background: #fafbfc;
  border-radius: 10px;
  padding: 12px 16px;
}
.pre-wrap {
  white-space: pre-wrap;
}
.cursor {
  display: inline-block;
  color: var(--color-accent-dark);
  animation: blink 0.9s step-end infinite;
  margin-left: 2px;
}
@keyframes blink {
  0%, 100% { opacity: 1; }
  50% { opacity: 0; }
}
.basis-card {
  background: #fafbfc;
  border-left: 3px solid var(--color-accent);
  border-radius: 0 10px 10px 0;
  padding: 12px 16px;
  margin-bottom: 8px;
}
.basis-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
  flex-wrap: wrap;
}
.basis-law {
  font-weight: 600;
  font-size: 14px;
  color: var(--color-primary);
}
.basis-content {
  font-size: 13px;
  color: #475569;
  line-height: 1.8;
  margin: 0;
}
.suggestion-list {
  padding-left: 0;
  list-style: none;
  counter-reset: suggestion;
}
.suggestion-list li {
  counter-increment: suggestion;
  position: relative;
  padding-left: 34px;
  font-size: 14px;
  line-height: 1.85;
  margin-bottom: 8px;
}
.suggestion-list li::before {
  content: counter(suggestion);
  position: absolute;
  left: 0;
  top: 3px;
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
}
.evidence-ref-item {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  background: var(--color-primary-bg);
  border-radius: 10px;
  padding: 10px 16px;
  margin-bottom: 8px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--color-text);
}
.evidence-ref-item .el-icon {
  margin-top: 4px;
  flex-shrink: 0;
}
.missing-item {
  background: #fafbfc;
  border-radius: 10px;
  padding: 10px 16px;
  margin-bottom: 8px;
}
.missing-text {
  font-size: 13px;
  line-height: 1.7;
}
/* 渐进出现动画 */
.slide-in {
  animation: slideIn 0.35s ease-out both;
}
@keyframes slideIn {
  from { opacity: 0; transform: translateY(8px); }
  to { opacity: 1; transform: translateY(0); }
}
</style>
