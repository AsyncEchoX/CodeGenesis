# CodeGenesis AI 应用生成平台 - 前端

基于 Vue 3 + TypeScript + Vite + Ant Design Vue 构建的 AI 应用生成平台前端。用户输入一句话描述，即可由后端 AI 生成完整网页应用，并支持实时预览、部署与代码下载。

## 功能特性

### 用户端

- 首页输入提示词创建应用，提供博客、官网、商城、作品集等快捷模板
- 应用对话页通过 SSE 实时接收 AI 生成内容，右侧同步预览生成结果
- 支持继续对话迭代应用、可视化编辑元素、部署、下载代码
- 个人应用分页列表与平台精选案例
- 登录 / 注册 / 退出登录，基于 Session Cookie 鉴权

### 管理端

- 用户管理：按账号、用户名检索，查看用户信息并删除
- 应用管理：按名称、创建者、生成类型检索，编辑、设置精选、删除
- 对话管理：查看全平台对话记录，按内容、类型、应用、用户筛选

## 页面结构

| 路由 | 页面 | 说明 |
| --- | --- | --- |
| `/` | 首页 | 创建应用、我的应用、精选案例 |
| `/user/login` | 登录 | 账号密码登录 |
| `/user/register` | 注册 | 注册新账号 |
| `/app/chat/:id` | 应用对话 | AI 流式对话 + 实时预览 + 部署下载 |
| `/app/edit/:id` | 编辑应用 | 修改应用名称，管理员可改封面与优先级 |
| `/admin/userManage` | 用户管理 | 管理员专属 |
| `/admin/appManage` | 应用管理 | 管理员专属 |
| `/admin/chatManage` | 对话管理 | 管理员专属 |

## 后端接口对接

接口统一前缀为 `/api`（开发环境由 Vite 代理到 `http://localhost:8123`），主要接口如下：

- 用户：`/user/register`、`/user/login`、`/user/get/login`、`/user/logout`、`/user/list/page/vo`、`/user/delete`
- 应用：`/app/add`、`/app/update`、`/app/delete`、`/app/get/vo`、`/app/my/list/page/vo`、`/app/good/list/page/vo`
- 生成与部署：`/app/chat/gen/code`（SSE）、`/app/deploy`、`/app/download/{appId}`
- 管理员应用：`/app/admin/list/page/vo`、`/app/admin/update`、`/app/admin/delete`
- 对话历史：`/chatHistory/app/{appId}`、`/chatHistory/admin/list/page/vo`
- 静态预览：`/static/{codeGenType}_{appId}/`

响应统一为 `{ code, data, message }`，`code === 0` 表示成功。SSE 数据体为 `{"d": "增量文本"}`，结束时发送 `done` 事件。

## 技术栈

- Vue 3 + TypeScript
- Vite 7
- Ant Design Vue 4
- Vue Router 4 + Pinia
- Axios + EventSource
- markdown-it + highlight.js

## 项目结构

```
src/
├── api/            # 由后端 OpenAPI 生成的接口封装
├── components/     # 全局头部、底部、应用卡片、弹窗、Markdown 渲染
├── layouts/        # 基础布局
├── pages/          # 首页、用户、应用、管理员页面
├── router/         # 路由配置
├── stores/         # 登录用户状态
├── utils/          # 生成类型、时间格式化、可视化编辑
├── config/         # 环境变量与地址拼接
├── access.ts       # 全局登录与权限校验
├── request.ts      # Axios 实例与响应拦截
└── main.ts         # 应用入口
```

## 本地运行

```bash
npm install
npm run dev
```

默认访问 `http://localhost:5173`，请先启动后端服务（`http://localhost:8123/api`）。

## 构建

```bash
npm run build
```

## 环境变量

开发环境使用 `.env.development`：

```
VITE_API_BASE_URL=/api
VITE_DEPLOY_DOMAIN=http://localhost
```

生产环境使用 `.env.production`，按实际部署域名调整。

## 说明

- AI 生成能力依赖后端模型配置
- 部署能力依赖后端部署服务
- 管理员页面仅对 `userRole === 'admin'` 的用户可见
