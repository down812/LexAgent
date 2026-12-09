<template>
  <div class="consult-page" :class="{ 'doc-mode': isDocMode, 'preview-only': isPreviewMode }">
    <aside class="conv-sidebar">
      <div class="conv-header">
        <div class="conv-header-title">
          <el-icon><ChatLineSquare /></el-icon>
          <span>会话记录</span>
          <span class="conv-count" v-if="conversations.length">{{ conversations.length }}</span>
        </div>
        <el-button type="primary" size="small" round @click="newConversation">
          <el-icon><Plus /></el-icon>
          <span>新问诊</span>
        </el-button>
      </div>

      <div class="conv-list">
        <div
          v-for="conv in conversations"
          :key="conv.id"
          class="conv-item"
          :class="{ active: conv.id === currentConversationId }"
          @click="selectConversation(conv.id)"
        >
          <div class="conv-info">
            <div class="conv-title">{{ conv.title }}</div>
            <div class="conv-time">{{ formatShortTime(conv.updatedAt || conv.createdAt) }}</div>
          </div>
          <el-icon class="conv-del" @click.stop="removeConversation(conv.id)"><Delete /></el-icon>
        </div>
        <div v-if="!conversations.length" class="conv-empty">
          <el-icon :size="32"><ChatDotRound /></el-icon>
          <p>暂无会话记录</p>
          <span>点击「新问诊」开始第一次咨询</span>
        </div>
      </div>
    </aside>

    <main class="chat-area">
      <!-- V2.0 案件上下文条（CHAT-001/11.6）：案件模式展示上下文，普通模式可选案件 -->
      <div class="case-context-bar">
        <template v-if="caseInfo">
          <el-icon><Folder /></el-icon>
          <span class="cc-name">{{ caseInfo.caseName }}</span>
          <el-tag size="small" effect="plain" type="info">{{ caseInfo.caseType }}</el-tag>
          <span class="cc-no">{{ caseInfo.caseNo }}</span>
          <span class="cc-stats">
            事实 {{ caseInfo.factCount || 0 }} 条 · 证据 {{ caseInfo.evidenceCount || 0 }} 份 · 问诊 {{ caseInfo.conversationCount || 0 }} 次
          </span>
          <span class="cc-hint">案件上下文已注入：事实、证据与问诊记录将自动参与本次分析</span>
          <el-button link size="small" @click="clearCaseContext">退出案件模式</el-button>
        </template>
        <template v-else>
          <el-icon><Folder /></el-icon>
          <span class="cc-hint">普通问诊（不关联案件）；选择案件后，系统将自动带上案件事实与证据上下文：</span>
          <el-select
            v-model="selectedCaseId"
            placeholder="选择案件进入案件问诊"
            size="small"
            style="width: 240px"
            filterable
            @change="onCaseSelect"
          >
            <el-option
              v-for="c in myCases"
              :key="c.id"
              :label="`${c.caseName}（${c.caseNo}）`"
              :value="c.id"
            />
          </el-select>
        </template>
      </div>

      <div class="chat-messages" ref="messagesRef">
        <!-- 欢迎空状态 -->
        <div v-if="!messages.length && !streaming" class="chat-welcome">
          <div class="welcome-badge">
            <svg viewBox="0 0 32 32" width="44" height="44">
              <rect width="32" height="32" rx="8" fill="#d4a857" />
              <path d="M9 22V10h3.2v9.2h5.4V22H9zm9.8 0V10H22v12h-3.2z" fill="#16324f" />
            </svg>
          </div>
          <h2>您好，我是 LexAgent</h2>
          <p class="welcome-sub">多智能体协作的法律援助助手，为您解答法律问题、提供真实法条依据</p>
          <div class="welcome-examples">
            <div class="example-label">您可以这样提问</div>
            <div class="example-chip">我在公司工作两年，公司突然辞退我，没有提前通知，也没有补偿</div>
            <div class="example-chip">租房合同没到期，房东要涨租金赶我走，合法吗？</div>
            <div class="example-chip">借给朋友五万元没有借条，只有转账记录，能要回来吗？</div>
          </div>
        </div>

        <div v-for="msg in messages" :key="msg.id" class="msg-row" :class="msg.role">
          <!-- 用户消息：右侧浅色气泡（DeepSeek 风格） -->
          <template v-if="msg.role === 'user'">
            <div class="msg-avatar"><el-avatar :size="34">我</el-avatar></div>
            <div class="msg-content">
              <div v-if="msg.attachments?.length" class="msg-attachments">
                <div v-for="(a, i) in msg.attachments" :key="i" class="attachment-chip">
                  <el-icon><Document /></el-icon>
                  <span class="att-name">{{ a }}</span>
                </div>
              </div>
              <div class="msg-body"><div class="user-text">{{ msg.content }}</div></div>
            </div>
          </template>
          <!-- AI 消息：头像+名字独立一行，内容全宽无卡片排版 -->
          <template v-else>
            <div class="msg-avatar"><el-avatar :size="34">AI</el-avatar></div>
            <div class="msg-content">
              <div class="msg-role">LexAgent</div>
              <!-- V3.0 文书卡片（历史消息恢复：DocumentGenerateResult JSON） -->
              <DocumentCard
                v-if="msg.docResult"
                :result="msg.docResult"
                @open-editor="openDocumentEditor"
                @skip-missing="skipMissingRetry"
              />
              <LegalAnswer v-else-if="msg.parsedAnswer" :answer="msg.parsedAnswer" :case-id="caseId" :message-id="msg.id" />
              <div v-else class="markdown-body fallback-md" v-html="renderMarkdown(msg.content)" />
            </div>
          </template>
        </div>

        <div v-if="streaming" class="msg-row assistant">
          <div class="msg-avatar"><el-avatar :size="34">AI</el-avatar></div>
          <div class="msg-content">
            <div class="msg-role">LexAgent</div>
            <AgentProgress :events="sseEvents" :finished="streamFinished" />
            <!-- V3.0 文书流式：意图识别/待补充/审核结果实时渲染 -->
            <DocumentCard
              v-if="docLiveResult"
              :result="docLiveResult"
              class="streaming-card"
              @open-editor="openDocumentEditor"
              @skip-missing="skipMissingRetry"
            />
            <!-- V2.0 字段级流式：已就绪字段渐进渲染 + 打字机（串行链） -->
            <StreamingAnswer
              v-if="streamingAnswer"
              :answer="streamingAnswer"
              :all-received="answerReceived"
              @typing-finished="finishStreaming"
              class="streaming-block"
            />
            <div v-if="citations.length" class="citation-preview">
              <div class="cit-title">
                <el-icon><Reading /></el-icon> 检索到的法律依据
              </div>
              <el-tag v-for="(c, i) in citations" :key="i" type="info" effect="plain">
                {{ c.lawName }} {{ c.articleNo }}
              </el-tag>
            </div>
          </div>
        </div>
      </div>

      <div class="chat-input">
        <!-- V3.0 待补充状态提示条：引导用户回复补充信息，回复将续走文书链路 -->
        <div v-if="pendingDocIntent && !streaming" class="doc-pending-bar">
          <el-icon><EditPen /></el-icon>
          <span class="pending-text">
            正在补充「{{ pendingDocName }}」所需信息：请直接在下方回复补充内容（如姓名、身份证号、单位名称、仲裁请求、金额依据等），回复将自动提交给文书生成
          </span>
          <el-button link size="small" type="danger" @click="cancelPendingDoc()">取消生成</el-button>
        </div>
        <div class="ocr-zone" v-if="ocrVisible">
          <el-upload
            :auto-upload="true"
            :http-request="handleOcrUpload"
            :show-file-list="false"
            accept=".jpg,.jpeg,.png,.bmp,.webp,.pdf"
            multiple
          >
            <el-button size="small" :loading="ocrLoading">
              <el-icon><Upload /></el-icon> 上传图片/PDF
            </el-button>
          </el-upload>

          <div v-if="ocrResults.length" class="ocr-results">
            <div v-for="(r, i) in ocrResults" :key="i" class="ocr-item">
              <div class="ocr-head">
                <el-icon><Document /></el-icon>
                <span class="ocr-name">{{ r.fileName }}</span>
                <el-tag size="small" :type="r.success ? 'success' : 'danger'">
                  {{ r.success ? `${r.charCount} 字` : '失败' }}
                </el-tag>
                <el-button text size="small" @click="appendOcrText(r)">填入</el-button>
              </div>
              <el-input v-if="r.success" v-model="r.text" type="textarea" :rows="3" readonly />
              <div v-else class="ocr-error">{{ r.errorMsg }}</div>
            </div>
          </div>
          <el-button text size="small" @click="ocrVisible = false">收起</el-button>
        </div>

        <div class="input-box">
          <!-- 问诊附件（V2.0）：随问诊一起发送，图片走多模态、文档提取文本 -->
          <div v-if="selectedFiles.length" class="attachment-bar">
            <div v-for="(f, i) in selectedFiles" :key="i" class="attachment-chip">
              <el-icon><Document /></el-icon>
              <span class="att-name">{{ f.name }}</span>
              <el-icon class="att-remove" @click="removeSelectedFile(i)"><CircleCloseFilled /></el-icon>
            </div>
          </div>
          <el-input
            v-model="inputText"
            type="textarea"
            :rows="3"
            :placeholder="pendingDocIntent ? '请回复补充信息（如：申请人张三，身份证xxx，某公司，请求支付拖欠工资xx元…）' : '请描述您的法律问题…（Ctrl + Enter 发送）'"
            resize="none"
            :disabled="streaming"
            @keydown.ctrl.enter="sendQuery"
          />
          <div class="input-bottom">
            <input ref="fileInputRef" type="file" multiple accept=".pdf,.docx,.txt,.md,.jpg,.jpeg,.png,.bmp" style="display: none" @change="onPickFiles">
            <el-tooltip content="附带文件提问：图片由 AI 直接识别（多模态），文档提取文本（≤15MB，最多 5 个）" placement="top">
              <el-button text class="ocr-toggle" :disabled="streaming" @click="fileInputRef?.click()">
                <el-icon><Paperclip /></el-icon>
                <span>添加附件</span>
              </el-button>
            </el-tooltip>
            <el-tooltip content="上传图片/PDF识别文字提问" placement="top">
              <el-button text class="ocr-toggle" @click="ocrVisible = !ocrVisible">
                <el-icon><Picture /></el-icon>
                <span>文档识别</span>
              </el-button>
            </el-tooltip>
            <el-button
              type="primary"
              :loading="streaming"
              :disabled="!inputText.trim()"
              @click="sendQuery"
              class="send-btn"
            >
              {{ streaming ? '协作处理中' : '发送' }}
            </el-button>
          </div>
        </div>
      </div>
    </main>

    <!-- V3.0 动态工作台：文书编辑/预览面板（左右分栏右侧 / 预览模式独占） -->
    <section v-if="isDocMode" class="doc-panel">
      <div class="doc-panel-header">
        <div class="doc-panel-title">
          <el-icon><EditPen /></el-icon>
          <span>{{ isPreviewMode ? '文书预览' : '文书编辑' }}</span>
          <span v-if="documentStore.currentDocument" class="doc-panel-name">
            {{ documentStore.currentDocument.title }}
          </span>
        </div>
        <el-button link size="small" @click="backToChat">
          <el-icon><Back /></el-icon>
          返回咨询
        </el-button>
      </div>
      <div v-if="documentStore.loading" class="doc-panel-loading" v-loading="true" />
      <DocumentEditor
        v-else-if="documentStore.currentDocument"
        ref="editorRef"
        :document="documentStore.currentDocument"
        @saved="onDocumentSaved"
        @confirmed="onDocumentSaved"
      />
    </section>
  </div>
</template>

<script setup>
import {
  Plus,
  Delete,
  ChatLineSquare,
  ChatDotRound,
  Reading,
  Upload,
  Picture,
  Document,
  Folder,
  Paperclip,
  CircleCloseFilled,
  EditPen,
  Back
} from '@element-plus/icons-vue'
import {
  listConversations,
  listMessages,
  deleteConversation,
  ocrRecognize
} from '@/api/chat'
import { getCase, queryCases, getCaseConversations } from '@/api/case'
import { generateDocumentSSE, modifyDocumentSSE, listDocumentTypes } from '@/api/document'
import { fetchSSE } from '@/utils/sse'
import { marked } from 'marked'
import DOMPurify from 'dompurify'
import LegalAnswer from '@/components/LegalAnswer.vue'
import AgentProgress from '@/components/AgentProgress.vue'
import StreamingAnswer from '@/components/StreamingAnswer.vue'
import DocumentCard from '@/components/DocumentCard.vue'
import DocumentEditor from '@/components/DocumentEditor.vue'
import { DOC_RESULT_STATUS } from '@/constants'

const conversations = ref([])
const currentConversationId = ref(null) // null=未选择/全新会话；新会话由前端生成 UUID
const messages = ref([])
const inputText = ref('')
const streaming = ref(false)
const streamFinished = ref(false)
const sseEvents = ref([])
const citations = ref([])
const sseController = ref(null)
const messagesRef = ref(null)
// V2.0 字段级流式：answer_partial 事件合并出的渐进回答（StreamingAnswer 打字机渲染）
const streamingAnswer = ref(null)
// 全部字段已推送（CONTENT 已到达）；等打字队列打完后再切换最终回答
const answerReceived = ref(false)
let pendingFinal = null // CONTENT 暂存的完整回答
let pendingRealId = null // DONE 携带的 assistant 真实消息ID
let typingGuardTimer = null // 防呆：打字链卡死时强制切换

const ocrVisible = ref(false)
const ocrLoading = ref(false)
const ocrResults = ref([])

// ===== V3.0 动态智能工作台 + 文书生成流 =====
const documentStore = useDocumentStore()
const editorRef = ref(null)
/** 文书流式过程中的实时结果（document_missing/document_card 事件渲染） */
const docLiveResult = ref(null)
/** 文书流是否处于活跃状态（区分 /chat/consult 与 /document/generate 两条 SSE 链） */
const docFlow = ref(false)
/** 当前文书流触发的原始 query（跳过缺失项重试时复用） */
const docFlowQuery = ref('')

// ===== 待补充状态（NEEDS_INFO 后的会话续接） =====
// 为 true 时，用户下一条消息自动作为 supplementaryInfo 续走文书生成链路，
// 避免补充信息被关键词路由误送进普通问答
const pendingDocIntent = ref(false)
const pendingDocQuery = ref('')
const pendingDocName = ref('')
const DOC_CANCEL_WORDS = ['取消', '不生成', '不用了', '算了', '不弄了']

function cancelPendingDoc(notify = true) {
  pendingDocIntent.value = false
  pendingDocQuery.value = ''
  pendingDocName.value = ''
  if (notify) ElMessage.info('已取消文书生成，回到普通咨询')
}

/** 从会话历史恢复待补充状态（刷新页面/切换回会话后仍可续接补充） */
function restorePendingDocState() {
  pendingDocIntent.value = false
  pendingDocQuery.value = ''
  pendingDocName.value = ''
  const list = messages.value
  for (let i = list.length - 1; i >= 0; i--) {
    const m = list[i]
    if (m.role !== 'assistant') continue
    if (m.docResult && m.docResult.status === DOC_RESULT_STATUS.NEEDS_INFO) {
      // 向前找最近的用户消息作为原始文书 query
      for (let j = i - 1; j >= 0; j--) {
        if (list[j].role === 'user') {
          pendingDocIntent.value = true
          pendingDocQuery.value = list[j].content
          pendingDocName.value = m.docResult.documentName || '法律文书'
          break
        }
      }
    }
    return // 只看最后一条 assistant 消息
  }
}
/** 文书意图关键词路由（与后端 DocumentIntentService 规则同源，保守匹配避免误触发） */
// 内置兜底关键词：类型字典接口加载失败时仍可路由内置三种类型
const BUILTIN_DOC_KEYWORDS = ['仲裁申请书', '劳动仲裁申请', '起诉状', '起诉书', '答辩状']
const DOC_GENERATION_VERBS = ['写', '起草', '生成', '帮我', '准备', '拟', '我要申请', '我要起诉', '我要答辩', '申请仲裁', '提起诉讼']
// 动态关键词：从类型字典接口加载（管理员新增类型后立即生效），合并内置兜底
const docTypeKeywords = ref([...BUILTIN_DOC_KEYWORDS])

async function loadDocTypeKeywords() {
  try {
    const res = await listDocumentTypes()
    if (res.code === 1 && Array.isArray(res.data)) {
      const dynamic = res.data
        .flatMap((t) => String(t.intentKeywords || '').split(','))
        .map((k) => k.trim())
        .filter(Boolean)
      if (dynamic.length) {
        docTypeKeywords.value = [...new Set([...BUILTIN_DOC_KEYWORDS, ...dynamic])]
      }
    }
  } catch {
    // 字典加载失败：沿用内置兜底关键词，不影响内置类型路由
  }
}

function isDocumentIntentText(text) {
  if (!text) return false
  const hasType = docTypeKeywords.value.some((k) => text.includes(k))
  if (!hasType) return false
  if (['什么是', '是什么', '介绍', '区别', '含义'].some((n) => text.includes(n))) return false
  return DOC_GENERATION_VERBS.some((v) => text.includes(v))
}

const isDocMode = computed(() => documentStore.mode !== 'CHAT')
const isPreviewMode = computed(() => documentStore.mode === 'DOCUMENT_PREVIEW')

/** 打开文书编辑器（卡片按钮 / 流式卡片） */
async function openDocumentEditor(documentId) {
  if (!documentId || documentId < 0) return
  try {
    await documentStore.openEditor(documentId)
  } catch {
    // 拦截器已提示
  }
}

/** 返回普通咨询布局（有未保存修改时先询问） */
async function backToChat() {
  const editor = editorRef.value
  if (editor?.hasUnsavedChanges()) {
    try {
      await ElMessageBox.confirm(
        '编辑器有未保存的修改，返回前是否保存？',
        '未保存修改',
        { confirmButtonText: '保存并返回', cancelButtonText: '不保存直接返回', type: 'warning' }
      )
      await editor.saveNow()
    } catch {
      // 不保存直接返回
    }
  }
  documentStore.backToChat()
}

/** 保存/确认成功回调 */
function onDocumentSaved(vo) {
  if (vo) docLiveResult.value = null
}

/** 页面路由离开保护（验收 21.3.8：切换页面不无提示丢失未保存内容） */
onBeforeRouteLeave(async () => {
  const editor = editorRef.value
  if (documentStore.mode === 'DOCUMENT' && editor?.hasUnsavedChanges()) {
    try {
      await ElMessageBox.confirm(
        '文书编辑器有未保存的修改，离开页面前是否保存？',
        '未保存修改',
        { confirmButtonText: '保存并离开', cancelButtonText: '不保存离开', type: 'warning' }
      )
      await editor.saveNow()
    } catch {
      // 不保存离开
    }
  }
  return true
})

/** 卡片「跳过缺失项，占位生成」重试 */
function skipMissingRetry() {
  if (streaming.value || !docFlowQuery.value) return
  const query = docFlowQuery.value
  messages.value.push({ id: Date.now(), role: 'user', content: '（已选择跳过缺失项，使用【待补充】占位符生成文书）' })
  pendingDocIntent.value = false
  startDocumentGenerate(query, true)
}

// ===== V2.0 案件上下文（CHAT-001/11.6 当前案件选择）=====
const route = useRoute()
const caseId = ref(null)
const caseInfo = ref(null)
const selectedCaseId = ref(null)
const myCases = ref([])

onMounted(() => {
  // 从案件详情"发起案件问诊"跳转进入时，注入案件上下文
  const qc = Number(route.query.caseId)
  if (qc > 0) {
    caseId.value = qc
    selectedCaseId.value = qc
    loadCaseContext(qc)
  }
  // 从案件详情"查看会话"跳转进入时，直达该会话历史（UUID，后端已兼容双 ID 查询）
  const qConv = route.query.conversationId
  if (qConv) preferredConversationId.value = String(qConv)
  // V3.0：从文书管理中心"编辑"跳转进入时，直接打开文书编辑器
  const qDoc = Number(route.query.documentId)
  if (qDoc > 0) openDocumentEditor(qDoc)
  loadConversations()
  loadMyCases()
  // 加载文书类型字典关键词（意图路由动态化：管理员新增类型后立即生效）
  loadDocTypeKeywords()
})

// 优先打开的会话（历史直达）
const preferredConversationId = ref(null)

async function loadCaseContext(id) {
  try {
    const res = await getCase(id)
    if (res.code === 1) caseInfo.value = res.data
  } catch {
    // 无权访问或不存在时静默退出案件模式
    caseId.value = null
    caseInfo.value = null
    selectedCaseId.value = null
  }
}

async function loadMyCases() {
  try {
    const res = await queryCases({ pageNum: 1, pageSize: 100 }, { status: 'ACTIVE' })
    if (res.code === 1) myCases.value = res.data?.rows || []
  } catch {
    // 忽略
  }
}

function onCaseSelect(id) {
  if (id) {
    caseId.value = id
    loadCaseContext(id)
    // 切换案件模式后刷新侧栏（案件模式下仅显示该案件关联的会话）
    currentConversationId.value = null
    messages.value = []
    loadConversations()
  }
}

function clearCaseContext() {
  caseId.value = null
  caseInfo.value = null
  selectedCaseId.value = null
  // 退出案件模式后恢复全量会话列表
  currentConversationId.value = null
  messages.value = []
  loadConversations()
}

async function loadConversations() {
  try {
    let list
    if (caseId.value) {
      // 案件模式：仅显示该案件关联的会话（含问诊时自动关联的新会话）
      const res = await getCaseConversations(caseId.value)
      list = (res.data || [])
        .map((c) => ({
          id: c.conversationUuid, // 统一用业务 UUID 作为会话选择键（消息接口已兼容双 ID）
          title: c.title || '未命名会话',
          createdAt: c.createdAt,
          updatedAt: c.linkedAt || c.createdAt
        }))
        .filter((c) => c.id)
    } else {
      const res = await listConversations()
      // 统一用业务 UUID（conversationId）作为会话选择键。
      // 不能用 VO.id（自增主键）：发送时后端 getOrCreate 按 conversation_id 字段
      // （存的是 UUID）查询，传主键数字查不到 → 每次发送都会创建新会话
      list = (res.data || []).map((c) => ({
        id: c.conversationId,
        title: c.title,
        createdAt: c.createdAt,
        updatedAt: c.updatedAt
      }))
    }
    conversations.value = list

    const preferred = preferredConversationId.value
    const target = preferred ? list.find((c) => c.id === preferred) : null
    if (target) {
      preferredConversationId.value = null
      currentConversationId.value = target.id
      await selectConversation(target.id)
    } else if (list.length && !currentConversationId.value) {
      selectConversation(list[0].id)
    }
  } catch {
    // 忽略
  }
}

/**
 * 生成会话 ID（后端契约：ChatRequestDTO.conversationId 由前端生成，@NotBlank 必填）
 * crypto.randomUUID 需安全上下文（localhost/https 满足），否则用降级实现
 */
function generateConversationId() {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) return crypto.randomUUID()
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0
    return (c === 'x' ? r : (r & 0x3) | 0x8).toString(16)
  })
}

function newConversation() {
  // 文书模式下开新问诊前，先确认未保存修改
  if (documentStore.mode === 'DOCUMENT') {
    const editor = editorRef.value
    if (editor?.hasUnsavedChanges()) {
      ElMessageBox.confirm(
        '文书编辑器有未保存的修改，开启新问诊前是否保存？',
        '未保存修改',
        { confirmButtonText: '保存并继续', cancelButtonText: '取消', type: 'warning' }
      )
        .then(() => editor.saveNow())
        .then(() => documentStore.backToChat())
        .catch(() => {})
        .finally(() => {
          if (documentStore.mode === 'CHAT') {
            currentConversationId.value = generateConversationId()
            messages.value = []
            inputText.value = ''
          }
        })
      return
    }
    documentStore.backToChat()
  }
  // 新会话立即生成 UUID，避免首条消息发送时 conversationId 为空被后端 @NotBlank 拦截
  currentConversationId.value = generateConversationId()
  messages.value = []
  inputText.value = ''
}

async function selectConversation(id) {
  // 文书模式下切换会话前，先确认未保存修改
  if (documentStore.mode === 'DOCUMENT') {
    const editor = editorRef.value
    if (editor?.hasUnsavedChanges()) {
      try {
        await ElMessageBox.confirm(
          '文书编辑器有未保存的修改，切换会话前是否保存？',
          '未保存修改',
          { confirmButtonText: '保存并切换', cancelButtonText: '取消', type: 'warning' }
        )
        await editor.saveNow()
      } catch {
        return // 用户取消切换
      }
    }
  }
  currentConversationId.value = id
  try {
    const res = await listMessages(id)
    if (res.code === 1) {
      messages.value = (res.data || []).map((m) => {
        const msg = { ...m }
        if (m.role === 'assistant') {
          // V3.0：文书流程的 assistant 消息是 DocumentGenerateResult（文书卡片/追问清单）
          const docResult = normalizeDocResult(m.content)
          if (docResult) {
            msg.docResult = docResult
          } else {
            // 后端契约：ChatMessageVO.content 为 Object——assistant 消息已被
            // MessageServiceImpl 解析为 FinalLegalAnswer 结构化对象（无需 JSON.parse）；
            // 仅降级场景（后端解析失败）content 才是字符串
            msg.parsedAnswer = normalizeAnswer(m.content)
          }
        }
        return msg
      })
      // 从历史恢复待补充状态（刷新/切回会话后仍可续接补充信息）
      restorePendingDocState()
      scrollToBottom()
    }
  } catch {
    // 忽略
  }
}

/**
 * 归一化文书结果（V3.0）：识别 DocumentGenerateResult 结构的 assistant 消息
 * 判定特征：status ∈ {NOT_DOCUMENT, NEEDS_INFO, DRAFT, FAILED} 且带 documentType/message 字段
 */
function normalizeDocResult(content) {
  let obj = content
  if (typeof content === 'string') {
    try {
      obj = JSON.parse(content)
    } catch {
      return null
    }
  }
  if (!obj || typeof obj !== 'object') return null
  const valid = ['NOT_DOCUMENT', 'NEEDS_INFO', 'DRAFT', 'FAILED']
  if (valid.includes(obj.status) && (obj.documentType || obj.documentName || obj.missingFields)) {
    return obj
  }
  return null
}

/** 归一化 assistant content：对象直接用，字符串走容错解析 */
function normalizeAnswer(content) {
  if (content && typeof content === 'object') {
    return isAnswerLike(content) ? content : null
  }
  return tryParseAnswer(content)
}

/** 宽松校验：命中任一已知字段即视为结构化回答 */
function isAnswerLike(obj) {
  const KNOWN = ['preliminaryJudgment', 'legalBasis', 'caseAnalysis', 'suggestions', 'riskWarning', 'confidenceScore', 'reviewPassed']
  return KNOWN.some((k) => obj[k] != null && obj[k] !== '')
}

/**
 * 容错解析 assistant 消息中的 FinalLegalAnswer JSON
 * 兼容：```json 代码围栏、双重转义、JSON 前后夹杂文本、字段部分缺失
 */
function tryParseAnswer(content) {
  if (!content || typeof content !== 'string') return null
  let text = content.trim()

  // 1. 去掉 markdown 代码围栏（```json ... ``` / ``` ... ```）
  const fenceMatch = text.match(/```(?:json)?\s*([\s\S]*?)```/)
  if (fenceMatch) text = fenceMatch[1].trim()

  // 2. 尝试直接解析；失败则截取第一个 { 到最后一个 } 的 JSON 子串再解析
  let obj = tryJsonParse(text)
  if (obj == null) {
    const start = text.indexOf('{')
    const end = text.lastIndexOf('}')
    if (start !== -1 && end > start) obj = tryJsonParse(text.slice(start, end + 1))
  }

  // 3. 双重转义：解析结果是字符串则再解析一次
  if (typeof obj === 'string') obj = tryJsonParse(obj)

  // 4. 宽松校验
  if (obj && typeof obj === 'object' && isAnswerLike(obj)) return obj
  return null
}

function tryJsonParse(text) {
  try {
    return JSON.parse(text)
  } catch {
    return null
  }
}

/** 兜底渲染：非结构化内容按 Markdown 渲染，绝不裸露 JSON 原文 */
function renderMarkdown(content) {
  if (!content) return ''
  return DOMPurify.sanitize(marked.parse(String(content)))
}

async function removeConversation(id) {
  try {
    await ElMessageBox.confirm('确定删除此会话？', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteConversation(id)
    ElMessage.success('已删除')
    if (id === currentConversationId.value) newConversation()
    loadConversations()
  } catch {
    // 忽略
  }
}

// ===== 问诊附件（V2.0）：随问诊一起发送，统一走 /chat/consult multipart 接口 =====
const fileInputRef = ref(null)
const selectedFiles = ref([])
const MAX_FILES = 5
const MAX_FILE_SIZE = 15 * 1024 * 1024

function onPickFiles(e) {
  const picked = Array.from(e.target.files || [])
  e.target.value = '' // 允许重复选择同一文件
  for (const f of picked) {
    if (selectedFiles.value.length >= MAX_FILES) {
      ElMessage.warning(`附件数量超过限制（最多 ${MAX_FILES} 个）`)
      break
    }
    if (f.size > MAX_FILE_SIZE) {
      ElMessage.warning(`附件「${f.name}」超过 15MB 大小限制`)
      continue
    }
    selectedFiles.value.push(f)
  }
}

function removeSelectedFile(i) {
  selectedFiles.value.splice(i, 1)
}

async function sendQuery() {
  const query = inputText.value.trim()
  if (!query || streaming.value) return

  // 发送前确保有会话 ID：覆盖"初始空态直接提问"的入口（未点过「新问诊」）
  if (!currentConversationId.value) {
    currentConversationId.value = generateConversationId()
  }

  const attachments = selectedFiles.value.map((f) => f.name)
  messages.value.push({ id: Date.now(), role: 'user', content: query, attachments })
  inputText.value = ''

  streaming.value = true
  streamFinished.value = false
  sseEvents.value = []
  citations.value = []
  streamingAnswer.value = null // V2.0 重置渐进回答
  answerReceived.value = false
  pendingFinal = null
  pendingRealId = null
  docFlow.value = false
  docLiveResult.value = null
  if (typingGuardTimer) {
    clearTimeout(typingGuardTimer)
    typingGuardTimer = null
  }

  await scrollToBottom()

  // V3.0 意图路由：
  // 0) DOCUMENT 工作模式 → 一律作为对话式修改请求（模式隔离，普通咨询不误触发修改）
  // 1) 待补充状态下用户回复 → 作为补充信息续走文书链路（多轮追问闭环）
  // 2) 用户明确取消 → 回到普通咨询
  // 3) 命中文书关键词 → 发起文书生成
  // 4) 其余 → 普通咨询
  if (documentStore.mode === 'DOCUMENT' && documentStore.currentDocument) {
    selectedFiles.value = []
    startDocumentModify(documentStore.currentDocument.id, query)
  } else if (pendingDocIntent.value && DOC_CANCEL_WORDS.some((w) => query.includes(w))) {
    cancelPendingDoc(false)
    startConsultSSE(query, selectedFiles.value)
    selectedFiles.value = []
  } else if (pendingDocIntent.value) {
    selectedFiles.value = []
    startDocumentGenerate(pendingDocQuery.value, false, query)
  } else if (isDocumentIntentText(query)) {
    selectedFiles.value = []
    startDocumentGenerate(query, false)
  } else {
    startConsultSSE(query, selectedFiles.value)
    selectedFiles.value = []
  }
}

/**
 * 普通咨询链路（V1.0/V2.0 /chat/consult）
 * @param {string} query 用户问题
 * @param {Array} files 附件文件列表
 */
function startConsultSSE(query, files = []) {
  const formData = new FormData()
  formData.append('conversationId', currentConversationId.value)
  formData.append('query', query)
  if (caseId.value) formData.append('caseId', String(caseId.value))
  for (const f of files) {
    formData.append('files', f)
  }

  sseController.value = fetchSSE(
    '/chat/consult',
    formData,
    {
      onEvent(obj, raw) {
        handleSSEEvent(obj, raw)
      },
      onError(err) {
        finishStreaming() // 幂等：无 pendingFinal 时仅清理状态
        streaming.value = false
        ElMessage.error('请求失败：' + (err.message || '网络异常'))
      },
      onClose() {
        // SSE 连接关闭在 done 之后：此时打字链可能还没打完，
        // 若已有完整回答暂存则等 typing-finished 再关闭流式行
        if (!answerReceived.value && !docFlow.value) {
          streaming.value = false
        }
      }
    }
  )
}

/**
 * 文书生成链路（V3.0 /document/generate）
 * @param {string} query 触发文书生成的用户输入（首轮）或原始 query（续接轮）
 * @param {boolean} skipMissing 是否跳过缺失项追问
 * @param {string} [supplementaryInfo] 补充信息（待补充状态下用户回复内容）
 */
function startDocumentGenerate(query, skipMissing, supplementaryInfo) {
  docFlow.value = true
  docFlowQuery.value = query
  sseController.value = generateDocumentSSE(
    {
      conversationId: currentConversationId.value,
      query,
      caseId: caseId.value,
      supplementaryInfo: supplementaryInfo || '',
      skipMissing
    },
    {
      onEvent(obj, raw) {
        handleDocumentEvent(obj, raw)
      },
      onError(err) {
        streaming.value = false
        docFlow.value = false
        docLiveResult.value = null
        ElMessage.error('文书生成请求失败：' + (err.message || '网络异常'))
      },
      onClose() {
        // done 事件里已收尾，这里兜底清理
      }
    }
  )
}

/**
 * 文书流 SSE 事件处理（V3.0）
 * 事件序列：agent_start → agent_result → document_intent /
 * document_missing / document_review / document_card → done
 */
function handleDocumentEvent(obj, raw) {
  const { event } = raw

  // Agent 执行过程复用 AgentProgress 展示（文书 Agent 类型已动态注册）
  if (event === SSE_EVENT.AGENT_START || event === SSE_EVENT.AGENT_RESULT || event === SSE_EVENT.ERROR) {
    sseEvents.value.push(obj)
  }

  if (event === SSE_EVENT.DOCUMENT_INTENT) {
    // 记录意图识别结果（追问清单卡片标题用）；未识别到文书意图时提示
    if (obj.data?.matched) {
      latestIntentName.value = obj.data.documentName || '法律文书'
    } else {
      ElMessage.info(obj.data?.reason || '未识别到文书生成意图')
    }
  }

  if (event === SSE_EVENT.DOCUMENT_MISSING) {
    // 必填缺失：渲染追问清单卡片（未创建文书，用户补充后重试）
    docLiveResult.value = {
      status: DOC_RESULT_STATUS.NEEDS_INFO,
      documentName: latestIntentName.value,
      missingFields: obj.data || [],
      message: obj.message || '请补充以下必要信息'
    }
  }

  if (event === SSE_EVENT.DOCUMENT_REVIEW) {
    // 审核结果随 document_card 一并展示，无需单独处理
  }

  if (event === SSE_EVENT.DOCUMENT_CARD) {
    // 文书已落库：流式行内实时渲染卡片
    docLiveResult.value = obj.data
  }

  if (event === SSE_EVENT.ERROR) {
    streamFinished.value = true
    streaming.value = false
    docFlow.value = false
    ElMessage.error(obj.message || '文书生成失败')
  }

  if (event === SSE_EVENT.DONE) {
    // 根据结果状态维护待补充状态：NEEDS_INFO 时下一条用户消息将作为补充信息续接
    const resultStatus = obj.data?.status
    if (resultStatus === DOC_RESULT_STATUS.NEEDS_INFO) {
      pendingDocIntent.value = true
      pendingDocQuery.value = docFlowQuery.value
      pendingDocName.value = latestIntentName.value || pendingDocName.value || '法律文书'
    } else {
      pendingDocIntent.value = false
    }
    finishDocumentFlow()
  }

  scrollToBottom()
}

/** 最近一次意图识别的文书名（追问清单卡片标题用） */
const latestIntentName = ref('')

/**
 * 文书流收尾：done 已确认结果以 assistant 消息落库，
 * 直接重载会话历史（卡片随历史消息恢复渲染），清空流式行
 */
async function finishDocumentFlow() {
  streamFinished.value = true
  streaming.value = false
  docFlow.value = false
  docLiveResult.value = null
  sseEvents.value = []
  if (currentConversationId.value) {
    await selectConversation(currentConversationId.value)
  }
  loadConversations()
}

/**
 * 文书修改链路（V3.0 阶段六 /document/{id}/modify）
 * 仅 DOCUMENT 工作模式触发：Modify Agent 局部修改 → Review → 新版本落库
 */
function startDocumentModify(documentId, query) {
  docFlow.value = true
  docLiveResult.value = null
  sseController.value = modifyDocumentSSE(
    documentId,
    {
      conversationId: currentConversationId.value,
      query,
      caseId: caseId.value
    },
    {
      onEvent(obj, raw) {
        handleModifyEvent(obj, raw)
      },
      onError(err) {
        streaming.value = false
        docFlow.value = false
        ElMessage.error('修改请求失败：' + (err.message || '网络异常'))
      },
      onClose() {
        // done 事件里已收尾
      }
    }
  )
}

/** 文书修改流事件处理：agent 过程复用 AgentProgress，审核/卡片实时渲染 */
function handleModifyEvent(obj, raw) {
  const { event } = raw

  if (event === SSE_EVENT.AGENT_START || event === SSE_EVENT.AGENT_RESULT || event === SSE_EVENT.ERROR) {
    sseEvents.value.push(obj)
  }

  if (event === SSE_EVENT.DOCUMENT_REVIEW) {
    // 审核结果随 document_card 一并展示
  }

  if (event === SSE_EVENT.DOCUMENT_CARD) {
    docLiveResult.value = obj.data
  }

  if (event === SSE_EVENT.ERROR) {
    streamFinished.value = true
    streaming.value = false
    docFlow.value = false
    ElMessage.error(obj.message || '文书修改失败')
  }

  if (event === SSE_EVENT.DONE) {
    finishModifyFlow(obj.data)
  }

  scrollToBottom()
}

/** 修改流收尾：刷新编辑器（经版本号 watch 自动重载内容）+ 本地卡片消息 */
function finishModifyFlow(result) {
  streamFinished.value = true
  streaming.value = false
  docFlow.value = false
  sseEvents.value = []
  docLiveResult.value = null
  if (result && result.status === DOC_RESULT_STATUS.DRAFT && result.documentId) {
    // 重载当前文书：编辑器监听 currentVersion 变化自动应用新内容
    documentStore.openEditor(result.documentId)
    messages.value.push({ id: Date.now(), role: 'assistant', docResult: result })
    ElMessage.success(`文书已更新至 v${result.currentVersion}`)
  }
  scrollToBottom()
}

function handleSSEEvent(obj, raw) {
  const { event } = raw

  if (event === SSE_EVENT.AGENT_START || event === SSE_EVENT.AGENT_RESULT || event === SSE_EVENT.ERROR) {
    sseEvents.value.push(obj)
  }

  if (event === SSE_EVENT.ANSWER_PARTIAL) {
    // V2.0 字段级流式：合并已就绪字段（后端分批推送，浅合并即可）
    streamingAnswer.value = { ...(streamingAnswer.value || {}), ...(obj.data || {}) }
  }

  if (event === SSE_EVENT.CITATION) {
    citations.value = obj.data || []
  }

  if (event === SSE_EVENT.CONTENT) {
    // 全量回答已就绪：暂存不立即渲染，等 StreamingAnswer 打字链完成再切换
    const answer = obj.data
    if (answer) {
      pendingFinal = answer
      answerReceived.value = true
      // 防呆兜底：打字链异常卡死 20 秒后强制切换
      if (typingGuardTimer) clearTimeout(typingGuardTimer)
      typingGuardTimer = setTimeout(() => finishStreaming(), 20000)
    }
  }

  if (event === SSE_EVENT.DONE) {
    streamFinished.value = true
    // streaming 保持 true：流式行等打字链完成（finishStreaming）后关闭
    // V2.0（11.6 评价入口）：done 事件携带 assistant 真实消息ID，切换最终回答时使用
    pendingRealId = obj.data?.assistantMessageId || null
    loadConversations()
  }

  if (event === SSE_EVENT.ERROR) {
    streamFinished.value = true
    streaming.value = false
    ElMessage.error(obj.message || '处理失败')
  }

  scrollToBottom()
}

/**
 * 打字链完成（或防呆超时）后：渲染最终完整回答，关闭流式行
 */
function finishStreaming() {
  if (typingGuardTimer) {
    clearTimeout(typingGuardTimer)
    typingGuardTimer = null
  }
  if (pendingFinal) {
    messages.value.push({
      id: pendingRealId || Date.now(),
      role: 'assistant',
      content: JSON.stringify(pendingFinal),
      parsedAnswer: pendingFinal
    })
    pendingFinal = null
  }
  citations.value = []
  streamingAnswer.value = null
  answerReceived.value = false
  pendingRealId = null
  streaming.value = false
  scrollToBottom()
}

function scrollToBottom() {
  return nextTick(() => {
    if (messagesRef.value) {
      messagesRef.value.scrollTop = messagesRef.value.scrollHeight
    }
  })
}

async function handleOcrUpload(option) {
  ocrLoading.value = true
  try {
    const res = await ocrRecognize([option.file])
    if (res.code === 1 && res.data) {
      ocrResults.value.push(...res.data)
    }
  } catch {
    // 已处理
  } finally {
    ocrLoading.value = false
  }
}

function appendOcrText(r) {
  if (r.text) {
    inputText.value = inputText.value ? `${inputText.value}\n${r.text}` : r.text
    ElMessage.success('已填入')
  }
}
</script>

<style scoped>
.consult-page {
  display: flex;
  height: 100%;
  overflow: hidden;
}
/* ============ V2.0 案件上下文条 ============ */
.case-context-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 20px;
  background: var(--color-primary-bg);
  border-bottom: 1px solid var(--color-border-light);
  font-size: 13px;
  color: var(--color-text);
  flex-shrink: 0;
}
.case-context-bar .el-icon {
  color: var(--color-accent-dark);
}
.cc-name {
  font-weight: 600;
  color: var(--color-primary);
}
.cc-no {
  font-size: 12px;
  color: var(--color-text-muted);
}
.cc-stats {
  font-size: 12px;
  color: var(--color-primary-light);
  white-space: nowrap;
}
.cc-hint {
  flex: 1;
  font-size: 12px;
  color: var(--color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.streaming-block {
  margin-top: 16px;
}
/* ============ 会话侧栏 ============ */
.conv-sidebar {
  width: 264px;
  background: #fff;
  border-right: 1px solid var(--color-border-light);
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
}
.conv-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 16px 14px;
  border-bottom: 1px solid var(--color-border-light);
}
.conv-header-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  font-weight: 600;
  color: var(--color-primary);
}
.conv-header-title .el-icon {
  color: var(--color-accent-dark);
}
.conv-count {
  background: var(--color-primary-bg);
  color: var(--color-primary);
  font-size: 11px;
  font-weight: 600;
  border-radius: 8px;
  padding: 1px 7px;
  margin-left: 2px;
}
.conv-list {
  flex: 1;
  overflow-y: auto;
  padding: 10px;
}
.conv-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 11px 12px;
  border-radius: 10px;
  cursor: pointer;
  position: relative;
  border: 1px solid transparent;
  transition: background 0.15s, border-color 0.15s;
  margin-bottom: 2px;
}
.conv-item:hover {
  background: var(--color-bg);
}
.conv-item.active {
  background: var(--color-primary-bg);
  border-color: rgba(26, 58, 92, 0.1);
}
.conv-item.active::before {
  content: '';
  position: absolute;
  left: 0;
  top: 12px;
  bottom: 12px;
  width: 3px;
  border-radius: 2px;
  background: var(--color-accent);
}
.conv-info {
  flex: 1;
  overflow: hidden;
}
.conv-title {
  font-size: 13px;
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.conv-item.active .conv-title {
  color: var(--color-primary);
  font-weight: 600;
}
.conv-time {
  font-size: 11px;
  color: var(--color-text-muted);
  margin-top: 3px;
}
.conv-del {
  opacity: 0;
  color: var(--color-danger);
  transition: opacity 0.15s;
  flex-shrink: 0;
}
.conv-item:hover .conv-del {
  opacity: 0.6;
}
.conv-del:hover {
  opacity: 1 !important;
}
.conv-empty {
  text-align: center;
  padding: 48px 16px;
  color: var(--color-text-muted);
}
.conv-empty .el-icon {
  color: #cbd5e1;
  margin-bottom: 10px;
}
.conv-empty p {
  font-size: 13px;
  color: var(--color-text-secondary);
  margin-bottom: 4px;
}
.conv-empty span {
  font-size: 12px;
}

/* ============ 聊天区 ============ */
.chat-area {
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.chat-messages {
  flex: 1;
  overflow-y: auto;
  padding: 24px 28px;
}
/* 欢迎空状态 */
.chat-welcome {
  max-width: 640px;
  margin: 6vh auto 0;
  text-align: center;
}
.welcome-badge {
  display: inline-flex;
  padding: 14px;
  border-radius: 20px;
  background: #fff;
  box-shadow: var(--shadow);
  margin-bottom: 20px;
}
.chat-welcome h2 {
  font-size: 24px;
  font-weight: 700;
  color: var(--color-primary);
}
.welcome-sub {
  margin-top: 10px;
  font-size: 14px;
  color: var(--color-text-secondary);
  line-height: 1.8;
}
.welcome-examples {
  margin-top: 32px;
  text-align: left;
}
.example-label {
  font-size: 12px;
  color: var(--color-text-muted);
  margin-bottom: 10px;
  text-align: center;
  letter-spacing: 0.1em;
}
.example-chip {
  background: #fff;
  border: 1px solid var(--color-border);
  border-radius: 12px;
  padding: 13px 18px;
  font-size: 13px;
  color: var(--color-text-secondary);
  line-height: 1.7;
  margin-bottom: 10px;
  transition: border-color 0.2s, box-shadow 0.2s;
}
.example-chip:hover {
  border-color: var(--color-accent);
  box-shadow: var(--shadow);
}
/* 消息 */
.msg-row {
  display: flex;
  gap: 12px;
  margin-bottom: 26px;
  max-width: 960px;
}
.msg-row.user {
  flex-direction: row-reverse;
  margin-left: auto;
}
.msg-avatar {
  flex-shrink: 0;
}
.msg-row.user .msg-avatar .el-avatar {
  background: linear-gradient(135deg, var(--color-accent) 0%, var(--color-accent-dark) 100%);
  font-size: 13px;
}
.msg-row.assistant .msg-avatar .el-avatar {
  background: linear-gradient(135deg, var(--color-primary) 0%, var(--color-primary-light) 100%);
  color: var(--color-accent-light);
  font-size: 13px;
  font-weight: 600;
}
.msg-content {
  flex: 1;
  min-width: 0;
}
.msg-row.user .msg-content {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  flex: 0 1 auto;
}
.msg-role {
  font-size: 12px;
  color: var(--color-text-muted);
  margin-bottom: 6px;
}
.msg-body {
  background: #eef2f7;
  border-radius: 16px 16px 4px 16px;
  padding: 12px 18px;
  max-width: 640px;
  box-shadow: var(--shadow-sm);
}
.user-text {
  font-size: 14px;
  line-height: 1.8;
  white-space: pre-wrap;
  color: var(--color-text);
}
/* AI 消息内容区：无卡片，全宽排版 */
.msg-row.assistant .msg-content {
  padding-top: 2px;
}
.fallback-md {
  color: var(--color-text);
}
.citation-preview {
  margin-top: 14px;
  border-top: 1px dashed var(--color-border);
  padding-top: 12px;
}
.cit-title {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--color-text-secondary);
  margin-bottom: 8px;
}
.citation-preview .el-tag {
  margin: 2px 4px 2px 0;
}

/* ============ 输入区 ============ */
.chat-input {
  border-top: 1px solid var(--color-border-light);
  background: #fff;
  padding: 14px 24px 16px;
}
.ocr-zone {
  margin-bottom: 10px;
  padding: 12px 14px;
  background: var(--color-bg);
  border-radius: 10px;
}
.ocr-results {
  margin: 10px 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.ocr-item {
  background: #fff;
  border: 1px solid var(--color-border-light);
  border-radius: 8px;
  padding: 10px 12px;
}
.ocr-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 8px;
  font-size: 13px;
}
.ocr-name {
  flex: 1;
  font-weight: 500;
}
.ocr-error {
  color: var(--color-danger);
  font-size: 13px;
}
/* 问诊附件（V2.0） */
.attachment-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}
.attachment-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  background: var(--color-bg);
  border: 1px solid var(--color-border-light);
  border-radius: 16px;
  padding: 4px 10px;
  font-size: 12px;
  color: var(--color-text);
  max-width: 220px;
}
.attachment-chip .att-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.attachment-chip .att-remove {
  cursor: pointer;
  color: var(--color-text-muted);
}
.attachment-chip .att-remove:hover {
  color: var(--color-danger);
}
.msg-attachments {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 6px;
  justify-content: flex-end;
}
.msg-row.assistant .msg-attachments {
  justify-content: flex-start;
}
.input-box {
  border: 1px solid var(--color-border);
  border-radius: 14px;
  padding: 10px 12px 8px;
  transition: border-color 0.2s, box-shadow 0.2s;
  background: #fff;
}
.input-box:focus-within {
  border-color: var(--color-primary);
  box-shadow: 0 0 0 3px rgba(26, 58, 92, 0.06);
}
.input-box :deep(.el-textarea__inner) {
  box-shadow: none !important;
  border: none;
  padding: 4px 6px;
  font-size: 14px;
  line-height: 1.7;
  background: transparent;
}
.input-bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 4px;
}
.ocr-toggle {
  color: var(--color-text-secondary);
  font-size: 13px;
  gap: 4px;
}
.ocr-toggle:hover {
  color: var(--color-primary);
}
.send-btn {
  min-width: 96px;
  height: 38px;
  border-radius: 10px;
  font-size: 14px;
}

/* ============ V3.0 动态智能工作台 ============ */
.streaming-card {
  margin-top: 14px;
}

/* 待补充状态提示条 */
.doc-pending-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
  padding: 10px 14px;
  background: var(--el-color-warning-light-9);
  border: 1px solid var(--el-color-warning-light-5);
  border-radius: 10px;
  font-size: 12px;
  color: var(--el-color-warning-dark-2);
}

.doc-pending-bar .el-icon {
  flex-shrink: 0;
}

.doc-pending-bar .pending-text {
  flex: 1;
  line-height: 1.6;
}

/* DOCUMENT 模式：左右分栏（左聊天 + 右文书编辑器） */
.consult-page.doc-mode .chat-area {
  flex: 0 0 46%;
  min-width: 420px;
  border-right: 1px solid var(--color-border-light);
}

.consult-page.doc-mode.preview-only .chat-area {
  display: none;
}

.doc-panel {
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--color-bg);
}

.doc-panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 16px;
  background: #fff;
  border-bottom: 1px solid var(--color-border-light);
  flex-shrink: 0;
}

.doc-panel-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  font-weight: 600;
  color: var(--color-primary);
  min-width: 0;
}

.doc-panel-title .el-icon {
  color: var(--color-accent-dark);
}

.doc-panel-name {
  font-size: 12px;
  font-weight: 400;
  color: var(--color-text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 320px;
}

.doc-panel-loading {
  flex: 1;
}
</style>
