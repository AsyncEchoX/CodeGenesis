<template>
  <div id="chatManagePage" class="saas-page">
    <!-- 页面标题区 -->
    <div class="saas-page-header">
      <div class="saas-page-header-left">
        <div class="saas-page-title-row">
          <h1 class="saas-page-title">对话管理</h1>
          <span v-if="!failed" class="saas-count-pill">共 {{ total }} 条消息</span>
        </div>
        <p class="saas-page-subtitle">按消息内容、类型、应用或用户查找对话</p>
      </div>
      <a-button :loading="loading" @click="fetchData">
        <template #icon>
          <ReloadOutlined />
        </template>
        刷新
      </a-button>
    </div>

    <!-- 搜索筛选栏 -->
    <div class="saas-filter-card">
      <a-form layout="vertical" :model="searchParams" class="saas-filter-form" @finish="doSearch">
        <a-form-item label="消息内容">
          <a-input v-model:value="searchParams.message" placeholder="输入消息内容" allow-clear />
        </a-form-item>
        <a-form-item label="消息类型">
          <a-select v-model:value="searchParams.messageType" placeholder="全部类型" allow-clear>
            <a-select-option value="user">用户消息</a-select-option>
            <a-select-option value="ai">AI消息</a-select-option>
          </a-select>
        </a-form-item>
        <a-form-item label="应用ID">
          <a-input v-model:value="searchParams.appId" placeholder="输入应用ID" allow-clear />
        </a-form-item>
        <a-form-item label="用户ID">
          <a-input v-model:value="searchParams.userId" placeholder="输入用户ID" allow-clear />
        </a-form-item>
        <a-form-item>
          <a-space>
            <a-button type="primary" html-type="submit" :loading="loading">
              <template #icon>
                <SearchOutlined />
              </template>
              搜索
            </a-button>
            <a-button @click="resetSearch">重置</a-button>
          </a-space>
        </a-form-item>
      </a-form>
    </div>

    <!-- 表格 -->
    <div class="saas-table-card">
      <a-table
        :columns="displayColumns"
        :data-source="data"
        :loading="loading"
        :pagination="pagination"
        :scroll="{ x: 1200 }"
        row-key="id"
        :locale="{ emptyText: failed ? '加载失败，请点击刷新重试' : '暂无符合条件的记录' }"
        @change="doTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.dataIndex === 'id'">
            <span class="saas-mono" :title="String(record.id)">{{ record.id }}</span>
          </template>
          <template v-else-if="column.dataIndex === 'message'">
            <a-tooltip :title="record.message">
              <div class="message-text">{{ record.message }}</div>
            </a-tooltip>
          </template>
          <template v-else-if="column.dataIndex === 'messageType'">
            <a-tag :color="record.messageType === 'user' ? 'blue' : 'green'">
              {{ record.messageType === 'user' ? '用户消息' : 'AI 消息' }}
            </a-tag>
          </template>
          <template v-else-if="column.dataIndex === 'appId'">
            <span class="saas-mono">{{ record.appId }}</span>
          </template>
          <template v-else-if="column.dataIndex === 'userId'">
            <span class="saas-mono">{{ record.userId }}</span>
          </template>
          <template v-else-if="column.dataIndex === 'createTime'">
            {{ formatTime(record.createTime) || '-' }}
          </template>
          <template v-else-if="column.key === 'action'">
            <a-space :size="6">
              <a-button type="link" size="small" @click="viewAppChat(record.appId)">
                查看对话
              </a-button>
              <a-popconfirm
                title="确定要删除这条消息吗？"
                ok-text="确定"
                cancel-text="取消"
                @confirm="deleteMessage(record.id)"
              >
                <a-button type="link" danger size="small">删除</a-button>
              </a-popconfirm>
            </a-space>
          </template>
        </template>
      </a-table>
    </div>
  </div>
</template>

<script lang="ts" setup>
import { withCellLabels } from '@/utils/table'
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue'
import { listAllChatHistoryByPageForAdmin } from '@/api/chatHistoryController'
import { formatTime } from '@/utils/time'

const router = useRouter()

const columns = [
  {
    title: 'ID',
    dataIndex: 'id',
    width: 112,
    fixed: 'left' as const,
  },
  {
    title: '消息内容',
    dataIndex: 'message',
    width: 320,
  },
  {
    title: '消息类型',
    dataIndex: 'messageType',
    width: 110,
  },
  {
    title: '应用ID',
    dataIndex: 'appId',
    width: 100,
  },
  {
    title: '用户ID',
    dataIndex: 'userId',
    width: 100,
  },
  {
    title: '创建时间',
    dataIndex: 'createTime',
    width: 170,
  },
  {
    title: '操作',
    key: 'action',
    width: 180,
    fixed: 'right' as const,
  },
]

const displayColumns = withCellLabels(columns)

const failed = ref(false)
const data = ref<API.ChatHistory[]>([])
const total = ref(0)
const loading = ref(false)

// 搜索条件
const searchParams = reactive<API.ChatHistoryQueryRequest>({
  pageNum: 1,
  pageSize: 10,
})

// 获取数据
const fetchData = async () => {
  const trimmedAppId = searchParams.appId?.trim()
  const trimmedUserId = searchParams.userId?.trim()
  if (trimmedAppId && !/^\d+$/.test(trimmedAppId)) {
    message.warning('应用ID需为纯数字')
    return
  }
  if (trimmedUserId && !/^\d+$/.test(trimmedUserId)) {
    message.warning('用户ID需为纯数字')
    return
  }
  loading.value = true
  failed.value = false
  try {
    const res = await listAllChatHistoryByPageForAdmin({
      ...searchParams,
      message: searchParams.message?.trim() || undefined,
      messageType: searchParams.messageType || undefined,
      appId: trimmedAppId || undefined,
      userId: trimmedUserId || undefined,
    })
    if (res.data.code === 0 && res.data.data) {
      data.value = res.data.data.records ?? []
      total.value = res.data.data.totalRow ?? 0
    } else {
      failed.value = true
      data.value = []
      total.value = 0
      message.error('获取数据失败，' + (res.data.message || '请稍后重试'))
    }
  } catch (error) {
    failed.value = true
    data.value = []
    total.value = 0
    console.error('获取数据失败：', error)
    message.error('获取数据失败')
  } finally {
    loading.value = false
  }
}

// 页面加载时请求一次
onMounted(() => {
  fetchData()
})

// 分页参数
const pagination = computed(() => {
  return {
    current: searchParams.pageNum ?? 1,
    pageSize: searchParams.pageSize ?? 10,
    total: total.value,
    showSizeChanger: true,
    showLessItems: true,
    responsive: true,
    showTotal: (total: number) => `共 ${total} 条`,
  }
})

// 表格变化处理
const doTableChange = (page: { current: number; pageSize: number }) => {
  searchParams.pageNum = page.current
  searchParams.pageSize = page.pageSize
  fetchData()
}

// 搜索
const doSearch = () => {
  // 重置页码
  searchParams.pageNum = 1
  fetchData()
}

// 重置搜索
const resetSearch = () => {
  searchParams.message = undefined
  searchParams.messageType = undefined
  searchParams.appId = undefined
  searchParams.userId = undefined
  searchParams.pageNum = 1
  fetchData()
}

// 查看应用对话
const viewAppChat = (appId: string | undefined) => {
  if (appId) {
    router.push(`/app/chat/${appId}`)
  }
}

// 删除消息
const deleteMessage = (id: string | undefined) => {
  if (!id) return
  message.warning('当前服务暂不支持删除对话记录，消息仍保留。')
}
</script>

<style scoped>
.message-text {
  max-width: 300px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
