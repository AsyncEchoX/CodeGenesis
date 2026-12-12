<template>
  <div class="cg-page">
    <div class="cg-page-header">
      <div>
        <h1 class="cg-page-title">应用管理</h1>
        <p class="cg-page-subtitle">管理平台全部应用，支持检索、精选设置、编辑与删除</p>
      </div>
    </div>

    <section class="cg-card filter-card">
      <a-form layout="inline" :model="searchParams" class="cg-filter-form" @finish="doSearch">
        <a-form-item label="应用名称">
          <a-input v-model:value="searchParams.appName" placeholder="输入应用名称" allow-clear />
        </a-form-item>
        <a-form-item label="创建者 ID">
          <a-input v-model:value="searchParams.userId" placeholder="用户 ID" allow-clear />
        </a-form-item>
        <a-form-item label="生成类型">
          <a-select
            v-model:value="searchParams.codeGenType"
            placeholder="全部类型"
            style="width: 160px"
            allow-clear
          >
            <a-select-option v-for="item in CODE_GEN_TYPE_OPTIONS" :key="item.value" :value="item.value">
              {{ item.label }}
            </a-select-option>
          </a-select>
        </a-form-item>
        <a-form-item>
          <a-space>
            <a-button type="primary" html-type="submit">搜索</a-button>
            <a-button @click="resetSearch">重置</a-button>
          </a-space>
        </a-form-item>
      </a-form>
    </section>

    <section class="cg-table-card">
      <a-table
        row-key="id"
        :columns="columns"
        :data-source="data"
        :loading="loading"
        :pagination="pagination"
        :scroll="{ x: 1180 }"
        @change="onTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.dataIndex === 'cover'">
            <span class="cover-thumb">
              <img v-if="record.cover" :src="record.cover" alt="cover" />
              <span v-else>{{ (record.appName || 'C').charAt(0) }}</span>
            </span>
          </template>
          <template v-else-if="column.dataIndex === 'initPrompt'">
            <span class="prompt-cell" :title="record.initPrompt">{{ record.initPrompt || '-' }}</span>
          </template>
          <template v-else-if="column.dataIndex === 'codeGenType'">
            <a-tag :bordered="false" color="purple">{{ formatCodeGenType(record.codeGenType) }}</a-tag>
          </template>
          <template v-else-if="column.dataIndex === 'priority'">
            <a-tag v-if="record.priority === 99" color="gold" :bordered="false">精选</a-tag>
            <span v-else>{{ record.priority ?? 0 }}</span>
          </template>
          <template v-else-if="column.dataIndex === 'user'">
            <UserInfo :user="record.user" :size="24" />
          </template>
          <template v-else-if="column.dataIndex === 'deployedTime'">
            {{ record.deployedTime ? formatTime(record.deployedTime) : '未部署' }}
          </template>
          <template v-else-if="column.dataIndex === 'createTime'">
            {{ formatTime(record.createTime) || '-' }}
          </template>
          <template v-else-if="column.key === 'action'">
            <a-space size="small">
              <a-button type="link" size="small" @click="editApp(record)">编辑</a-button>
              <a-button type="link" size="small" @click="toggleFeatured(record)">
                {{ record.priority === 99 ? '取消精选' : '设为精选' }}
              </a-button>
              <a-popconfirm
                title="确定删除该应用吗？删除后不可恢复。"
                ok-text="删除"
                cancel-text="取消"
                @confirm="removeApp(record.id)"
              >
                <a-button type="link" danger size="small">删除</a-button>
              </a-popconfirm>
            </a-space>
          </template>
        </template>
      </a-table>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import UserInfo from '@/components/UserInfo.vue'
import { deleteAppByAdmin, listAppVoByPageByAdmin, updateAppByAdmin } from '@/api/appController'
import { CODE_GEN_TYPE_OPTIONS, formatCodeGenType } from '@/utils/codeGenTypes'
import { formatTime } from '@/utils/time'

const router = useRouter()

const columns = [
  { title: 'ID', dataIndex: 'id', width: 76, fixed: 'left' as const },
  { title: '封面', dataIndex: 'cover', width: 88 },
  { title: '应用名称', dataIndex: 'appName', width: 150 },
  { title: '初始提示词', dataIndex: 'initPrompt', width: 220 },
  { title: '生成类型', dataIndex: 'codeGenType', width: 130 },
  { title: '优先级', dataIndex: 'priority', width: 90 },
  { title: '创建者', dataIndex: 'user', width: 150 },
  { title: '部署时间', dataIndex: 'deployedTime', width: 170 },
  { title: '创建时间', dataIndex: 'createTime', width: 170 },
  { title: '操作', key: 'action', width: 210, fixed: 'right' as const },
]

const data = ref<API.AppVO[]>([])
const total = ref(0)
const loading = ref(false)

const searchParams = reactive<API.AppQueryRequest>({
  pageNum: 1,
  pageSize: 10,
  appName: '',
  codeGenType: undefined,
  userId: undefined,
})

const pagination = computed(() => ({
  current: searchParams.pageNum ?? 1,
  pageSize: searchParams.pageSize ?? 10,
  total: total.value,
  showSizeChanger: true,
  showTotal: (value: number) => `共 ${value} 条`,
}))

const fetchData = async () => {
  loading.value = true
  try {
    const res = await listAppVoByPageByAdmin({ ...searchParams })
    if (res.data.code === 0 && res.data.data) {
      data.value = res.data.data.records ?? []
      total.value = res.data.data.totalRow ?? 0
    } else {
      message.error(res.data.message || '获取应用列表失败')
    }
  } catch (error) {
    console.error('获取应用列表失败：', error)
    message.error('获取应用列表失败')
  } finally {
    loading.value = false
  }
}

const onTableChange = (page: { current?: number; pageSize?: number }) => {
  searchParams.pageNum = page.current ?? 1
  searchParams.pageSize = page.pageSize ?? 10
  fetchData()
}

const doSearch = () => {
  searchParams.pageNum = 1
  fetchData()
}

const resetSearch = () => {
  searchParams.appName = ''
  searchParams.codeGenType = undefined
  searchParams.userId = undefined
  searchParams.pageNum = 1
  fetchData()
}

const editApp = (app: API.AppVO) => {
  if (app.id) router.push(`/app/edit/${app.id}`)
}

const toggleFeatured = async (app: API.AppVO) => {
  if (!app.id) return
  const priority = app.priority === 99 ? 0 : 99
  try {
    const res = await updateAppByAdmin({ id: app.id, priority })
    if (res.data.code === 0) {
      message.success(priority === 99 ? '已设为精选' : '已取消精选')
      fetchData()
    } else {
      message.error(res.data.message || '操作失败')
    }
  } catch (error) {
    console.error('设置精选失败：', error)
    message.error('操作失败')
  }
}

const removeApp = async (id?: string) => {
  if (!id) return
  try {
    const res = await deleteAppByAdmin({ id })
    if (res.data.code === 0) {
      message.success('删除成功')
      fetchData()
    } else {
      message.error(res.data.message || '删除失败')
    }
  } catch (error) {
    console.error('删除应用失败：', error)
    message.error('删除失败')
  }
}

onMounted(fetchData)
</script>

<style scoped>
.filter-card {
  padding: 18px 20px 2px;
  margin-bottom: 18px;
}

.cover-thumb {
  width: 56px;
  height: 40px;
  border-radius: 8px;
  overflow: hidden;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--cg-gradient);
  color: #fff;
  font-size: 16px;
  font-weight: 700;
}

.cover-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.prompt-cell {
  display: block;
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--cg-text-secondary);
}
</style>
