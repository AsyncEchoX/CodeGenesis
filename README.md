# CodeGenesis

CodeGenesis 是一个用自然语言创建网页应用的平台。输入需求后，可以边生成边预览，选中页面元素继续修改，最后部署应用或下载源码。

**Spring Boot 3 · Java 21 · LangChain4j · Vue 3 · TypeScript · MySQL · Redis**

[快速启动](#本地启动) · [功能与技术](#功能与技术) · [项目结构](#项目结构) · [验证](#验证)

## 界面预览

以下截图来自 [工作台前端](CodeGenesis-backend/CodeGenesis-frontend/)。账号、应用列表、对话和预览网页均为演示数据。

### 从一句话开始

> 做一个每日习惯追踪页面，包含今日清单、完成率和每周进度柱状图。

![输入需求并选择快捷模板](docs/screenshots/home.png)

### 在对话中修改页面

左侧保留需求和修改记录，右侧预览同一个应用。示例把每周进度改成了柱状图，用深绿色标记今天。

![工作台左侧为需求对话，右侧是每日习惯追踪应用](docs/screenshots/workspace.png)

| 登录 | 应用管理 |
| --- | --- |
| [![账号登录页面](docs/screenshots/login.png)](docs/screenshots/login.png) | [![检索应用和管理精选案例](docs/screenshots/admin.png)](docs/screenshots/admin.png) |

## 功能与技术

| 功能 | 实现 |
| --- | --- |
| 应用生成 | LangChain4j 根据需求选择单页 HTML、多文件网页或 Vue 工程 |
| 对话与预览 | 通过 SSE 接收生成内容，在预览区查看页面，选中元素后继续提出修改要求 |
| 作品管理 | 保存应用与对话历史，提供源码下载、部署和精选案例展示 |
| 管理后台 | 管理用户、应用和对话，配置精选应用 |
| 存储与监控 | MyBatis-Flex 访问 MySQL，Redis 保存会话，Prometheus 与 Grafana 展示模型调用指标 |

## 本地启动

以下步骤使用单体后端和截图中的工作台前端。需要 JDK 21、Maven 3.9、Node.js 22.12 或更新版本、MySQL 8 和 Redis。

1. 在新环境中执行 [建表脚本](CodeGenesis-backend/sql/create_table.sql)，创建 `codegenesis` 库及表结构。已有数据库请先核对表结构。
2. 已有 Redis 可直接使用，也可在项目根目录运行 `docker compose -f docker/docker-compose.yml up -d`。
3. 在启动后端的进程中设置下表中的环境变量。请勿把真实凭据写入仓库或前端环境文件。
4. 启动后端，在另一个终端启动前端。

| 环境变量 | 用途 |
| --- | --- |
| `MYSQL_USERNAME`、`MYSQL_PASSWORD` | 必填。连接本机 MySQL，可用 `MYSQL_URL` 指定其他 JDBC 地址 |
| `CODEGENESIS_PASSWORD_SALT` | 必填。新环境使用随机值并妥善保存。复用已有用户时须与原值一致，单体和用户服务使用相同值 |
| `DASHSCOPE_API_KEY` | 单体应用生成和模型路由需要 |
| `REDIS_HOST`、`REDIS_PORT`、`REDIS_PASSWORD` | 默认连接本机 6379 端口，无密码 |
| `CODEGENESIS_INITIAL_PASSWORD` | 管理员创建用户时需要，至少 8 位。未配置时仍可自行注册 |
| `PEXELS_API_KEY` | 图片搜索功能需要 |
| `COS_HOST`、`COS_REGION`、`COS_BUCKET`、`COS_SECRET_ID`、`COS_SECRET_KEY` | 对象存储和截图上传需要 |

后端在项目根目录执行以下命令。

```sh
cd CodeGenesis-backend
mvn spring-boot:run
```

前端在另一个终端从项目根目录启动。

```sh
cd CodeGenesis-backend/CodeGenesis-frontend
npm ci
npm run dev
```

访问 [前端首页](http://localhost:5173/) 和 [后端健康检查](http://localhost:8123/api/health/)。两套前端共用默认端口，建议一次运行一套。

## 项目结构

- [单体后端](CodeGenesis-backend/src/) 包含应用生成、用户管理、对话历史和部署等主要逻辑。
- [工作台前端](CodeGenesis-backend/CodeGenesis-frontend/) 与 [独立前端](CodeGenesis-frontend/) 使用同一个后端。两者都可以通过上面的 npm 命令启动。
- [基础服务](docker/docker-compose.yml) 提供本地 Redis。[数据库脚本](CodeGenesis-backend/sql/create_table.sql) 只包含表结构。
- [微服务](CodeGenesis-backend/CodeGenesis-microservice/) 包含用户、应用、截图等模块。运行时需要 Nacos，可用 `NACOS_ADDRESS` 设置注册地址，模型服务还需要 `DEEPSEEK_API_KEY`。
- [生产配置示例](CodeGenesis-backend/src/main/resources/application-prod-sample.yml) 中的接口文档账号使用 `DOCS_USERNAME` 和 `DOCS_PASSWORD`。部署前请按实际域名调整跨域配置。

## 验证

后端目录下执行 `mvn "-Dtest=CodeParserTest,CodeGenesisApplicationTests,WebScreenshotUtilsTest" test`。截图测试需要 Chrome。微服务目录下执行 `mvn package`，前端目录下执行 `npm run build`。
