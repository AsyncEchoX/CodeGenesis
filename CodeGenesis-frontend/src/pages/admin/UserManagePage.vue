<template>
  <div id="userManagePage" class="saas-page">
    <!-- 页面标题区 -->
    <div class="saas-page-header">
      <div class="saas-page-header-left">
        <div class="saas-page-title-row">
          <h1 class="saas-page-title">用户管理</h1>
          <span v-if="!failed" class="saas-count-pill">共 {{ total }} 位用户</span>
        </div>
        <p class="saas-page-subtitle">按账号或用户名检索，查看角色和注册时间</p>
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
        <a-form-item label="账号">
          <a-input v-model:value="searchParams.userAccount" placeholder="输入账号" allow-clear />
        </a-form-item>
        <a-form-item label="用户名">
          <a-input v-model:value="searchParams.userName" placeholder="输入用户名" allow-clear />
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

    <!-- 数据表格 -->
    <div class="saas-table-card">
      <a-table
        :columns="displayColumns"
        :data-source="data"
        :loading="loading"
        :pagination="pagination"
        :scroll="{ x: 1000 }"
        row-key="id"
        :locale="{ emptyText: failed ? '加载失败，请点击刷新重试' : '暂无符合条件的记录' }"
        @change="doTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.dataIndex === 'id'">
            <span class="saas-mono" :title="String(record.id)">{{ record.id }}</span>
          </template>
          <template v-else-if="column.dataIndex === 'userAvatar'">
            <a-avatar :src="record.userAvatar" :size="36" class="table-avatar">
              {{ record.userName?.charAt(0) || 'U' }}
            </a-avatar>
          </template>
          <template v-else-if="column.dataIndex === 'userProfile'">
            <span v-if="record.userProfile" class="profile-text" :title="record.userProfile">
              {{ record.userProfile }}
            </span>
            <span v-else class="text-muted">-</span>
          </template>
          <template v-else-if="column.dataIndex === 'userRole'">
            <a-tag v-if="record.userRole === 'admin'" color="green">管理员</a-tag>
            <a-tag v-else color="blue">普通用户</a-tag>
          </template>
          <template v-else-if="column.dataIndex === 'createTime'">
            {{ formatTime(record.createTime) || '-' }}
          </template>
          <template v-else-if="column.key === 'action'">
            <a-tooltip
              v-if="String(record.id) === String(loginUserStore.loginUser.id)"
              title="不能删除当前登录账号"
            >
              <a-button type="link" danger size="small" disabled>删除</a-button>
            </a-tooltip>
            <a-popconfirm
              v-else
              title="确定要删除该用户吗？"
              ok-text="确定"
              cancel-text="取消"
              @confirm="doDelete(record.id)"
            >
              <a-button type="link" danger size="small">删除</a-button>
            </a-popconfirm>
          </template>
        </template>
      </a-table>
    </div>
  </div>
</template>

<script lang="ts" setup>
import { withCellLabels } from '@/utils/table'
import { computed, onMounted, reactive, ref } from 'vue'
import { deleteUser, listUserVoByPage } from '@/api/userController.ts'
import { useLoginUserStore } from '@/stores/loginUser'
import { message } from 'ant-design-vue'
import { ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue'
import { formatTime } from '@/utils/time'

const loginUserStore = useLoginUserStore()

const columns = [
  {
    title: 'ID',
    dataIndex: 'id',
    width: 112,
    fixed: 'left' as const,
  },
  {
    title: '账号',
    dataIndex: 'userAccount',
    width: 140,
  },
  {
    title: '用户名',
    dataIndex: 'userName',
    width: 140,
  },
  {
    title: '头像',
    dataIndex: 'userAvatar',
    width: 80,
  },
  {
    title: '简介',
    dataIndex: 'userProfile',
    width: 220,
  },
  {
    title: '用户角色',
    dataIndex: 'userRole',
    width: 110,
  },
  {
    title: '创建时间',
    dataIndex: 'createTime',
    width: 180,
  },
  {
    title: '操作',
    key: 'action',
    width: 100,
    fixed: 'right' as const,
  },
]

const displayColumns = withCellLabels(columns)

const failed = ref(false)
const data = ref<API.UserVO[]>([])
const total = ref(0)
const loading = ref(false)

// 搜索条件
const searchParams = reactive<API.UserQueryRequest>({
  pageNum: 1,
  pageSize: 10,
})

// 获取数据
const fetchData = async () => {
  loading.value = true
  failed.value = false
  try {
    const res = await listUserVoByPage({
      ...searchParams,
      userAccount: searchParams.userAccount?.trim() || undefined,
      userName: searchParams.userName?.trim() || undefined,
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

// 表格分页变化时的操作
const doTableChange = (page: { current: number; pageSize: number }) => {
  searchParams.pageNum = page.current
  searchParams.pageSize = page.pageSize
  fetchData()
}

// 搜索数据
const doSearch = () => {
  // 重置页码
  searchParams.pageNum = 1
  fetchData()
}

// 重置搜索
const resetSearch = () => {
  searchParams.userAccount = undefined
  searchParams.userName = undefined
  searchParams.pageNum = 1
  fetchData()
}

// 删除数据
const doDelete = async (id: string | undefined) => {
  if (!id) {
    return
  }
  try {
    const res = await deleteUser({ id })
    if (res.data.code === 0) {
      message.success('删除成功')
      if (data.value.length === 1 && (searchParams.pageNum ?? 1) > 1) {
        searchParams.pageNum = (searchParams.pageNum ?? 2) - 1
      }
      // 刷新数据
      fetchData()
    } else {
      message.error('删除失败：' + (res.data.message || '请重试'))
    }
  } catch (error) {
    console.error('删除失败：', error)
    message.error('删除失败')
  }
}

// 页面加载时请求一次
onMounted(() => {
  fetchData()
})
</script>

<style scoped>
.table-avatar {
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-weight: 600;
}

.profile-text {
  display: inline-block;
  max-width: 200px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.text-muted {
  color: var(--color-text-placeholder);
}
</style>
