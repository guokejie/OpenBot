<p align="center">
  <img src="docs/images/openbot-mark.png" width="88" alt="OpenBot logo" />
</p>

<h1 align="center">OpenBot</h1>

<p align="center">
  把 AI Agent 变成一群有角色、有记忆、有工作目录的长期协作者。
</p>

<p align="center">
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-5c7143?style=flat-square" />
  <img alt="Spring Boot" src="https://img.shields.io/badge/Spring_Boot-3.5-5c7143?style=flat-square" />
  <img alt="React" src="https://img.shields.io/badge/React-19-5c7143?style=flat-square" />
  <img alt="SQLite" src="https://img.shields.io/badge/SQLite-local-5c7143?style=flat-square" />
  <img alt="Codex" src="https://img.shields.io/badge/Agent-Codex-5c7143?style=flat-square" />
</p>

<p align="center">
  <a href="docs/images/openbot-workspace.png">
    <img src="docs/images/openbot-workspace.png" alt="OpenBot 工作区：多个 Bot、流式任务过程、Markdown 回复和文件交付" />
  </a>
</p>

OpenBot 是一个 **本地优先的 AI Agent 工作区**。你可以为产品、研发、研究、运营等不同工作创建专用 Bot，让它们在独立会话和本地目录里接任务、调用工具、过程中追问，最后把结果和文件交还给你。

它不是把所有任务塞进同一个对话框。每个 Bot 都有自己的角色、长期记忆和模型；每条会话都有自己的上下文与工作目录。

## 你能用它做什么

| 能力 | 说明 |
| --- | --- |
| **多个专职 Bot** | 为不同工作设置不同角色指令、头像、模型和应用权限，支持搜索、置顶、编辑和删除。 |
| **独立任务空间** | 同一个 Bot 可创建多条会话，每条会话可绑定不同本地目录，并可改名、归档或删除。 |
| **实时执行过程** | 流式展示回复、工具调用、执行摘要和等待状态；可以随时停止当前回合。 |
| **回合工作回执** | 每次任务结束后记录原始任务、耗时、工具成功与失败数量、Token 用量、交付文件和具体文件变更。 |
| **文件变更审阅** | 直接查看新增、修改、删除的文件和 Unified Diff，并从回执打开当前会话的只读工作区浏览文件。 |
| **失败恢复与诊断** | 失败回合可从原任务和原工作目录重试，不会重复插入用户消息；也可以展开完整事件、工具输入和输出。 |
| **全局搜索** | 搜索历史消息、附件文件名、回合工具事件和 Bot 长期记忆，并直接跳回对应会话。 |
| **人在回路中** | Agent 遇到关键选择时弹出问题卡；涉及受保护操作时展示审批卡，处理完继续原任务。 |
| **文件进、文件出** | 支持拖入或上传 `.txt`、`.md`、`.csv`，Agent 生成的文件会作为下载卡片附着在会话中。 |
| **Bot 长期记忆** | 每个 Bot 单独维护一份 `MEMORY.md`，可在设置中查看、编辑、清空或关闭，也可在对话中明确让它记住偏好。 |
| **连接真实工作工具** | 通过 Composio 管理连接器；当前提供 GitHub、Gmail 授权、读写范围设置和 GitHub 仓库浏览。 |
| **本地数据存储** | Bot、会话、消息、附件和记忆默认保存在本机 SQLite 与文件目录中。 |

### 一次完整任务如何发生

1. 选择一个 Bot，或为当前任务新建会话与工作目录。
2. 描述目标，必要时附上文本、Markdown 或 CSV。
3. Agent 读取上下文并开始执行，界面实时显示工具和阶段状态。
4. 遇到需要你决定的事项，Agent 在原会话中追问；回答后任务继续。
5. 回合结束后查看工作回执、Token 用量、文件 Diff 和交付文件。
6. 失败时直接重试或打开诊断视图；结果和过程记录在刷新后仍然保留。
7. 重要的长期偏好可以写入 Bot 记忆，从下一轮对话开始生效。

## 产品界面

<p align="center">
  <a href="docs/images/openbot-turn-receipt.png">
    <img src="docs/images/openbot-turn-receipt.png" width="82%" alt="OpenBot 回合工作回执与文件 Diff" />
  </a>
</p>

回合回执把 Agent 做过的实际工作留在会话中：原始任务、耗时、工具统计、Token、文件 Diff 和交付文件都可以回看。按 `⌘K` 或 `Ctrl+K` 可以搜索历史消息、文件事件与 Bot 记忆。

<p align="center">
  <a href="docs/images/openbot-connectors.png">
    <img src="docs/images/openbot-connectors.png" width="49%" alt="OpenBot 连接器中心" />
  </a>
  <a href="docs/images/openbot-bot-settings.png">
    <img src="docs/images/openbot-bot-settings.png" width="49%" alt="OpenBot Bot 指令与记忆设置" />
  </a>
</p>

左侧是连接器中心，可按工作场景接入代码、邮件、文档和任务工具。右侧是 Bot 设置，可以集中管理长期指令、Bot 记忆、AI 模型和应用权限。

<p align="center">
  <a href="docs/images/openbot-search.png">
    <img src="docs/images/openbot-search.png" width="82%" alt="OpenBot 全局搜索" />
  </a>
</p>

## 系统架构

<p align="center">
  <a href="docs/images/openbot-architecture.svg">
    <img src="docs/images/openbot-architecture.svg" alt="OpenBot 系统架构" />
  </a>
</p>

前端负责对话、任务过程和设置界面；Spring Boot 负责会话编排、事件流、持久化和权限边界；Codex 作为 Agent 运行时执行任务；SQLite、工作目录和 MCP 工具提供任务所需的本地与外部能力。

## 快速开始

### 环境要求

| 依赖 | 版本或说明 |
| --- | --- |
| JDK | 21 或以上 |
| Maven | 3.9 或以上 |
| Node.js | 20.19+ 或 22.12+ |
| AI 运行时 | 已安装并登录的 Codex CLI；当前对话执行依赖 Codex |

### 1. 启动后端

从项目根目录运行：

```bash
cd backend
SERVER_ADDRESS=127.0.0.1 mvn spring-boot:run
```

后端默认监听 `http://127.0.0.1:8080`。

### 2. 启动前端

打开另一个终端：

```bash
cd frontend
npm ci
npm run dev
```

打开 Vite 输出的地址，通常为 `http://localhost:5173`。开发环境会把 `/api` 请求代理到本机 `8080` 端口。

### 3. 创建第一个 Bot

进入产品后：

1. 点击 Bot 列表上方的 `+` 创建 Bot。
2. 在聊天顶部选择 Codex 模型。
3. 进入「设置 → AI」，确认 Codex 已安装并登录。
4. 在 Bot 设置中补充长期指令，必要时打开 Bot 记忆。

## 可选配置

| 环境变量 | 默认值 | 作用 |
| --- | --- | --- |
| `SERVER_ADDRESS` | `0.0.0.0` | 后端监听地址；本地使用建议设为 `127.0.0.1` |
| `OPENBOT_DATABASE_FILE` | `~/.openbot/openbot.db` | SQLite 数据文件 |
| `OPENBOT_MEMORY_ROOT` | `~/.openbot/memory` | Bot 长期记忆目录 |
| `OPENBOT_WORKSPACE_ROOT` | `~/.openbot/workspaces` | Bot 默认工作目录 |
| `OPENBOT_CODEX_CLI` | `codex` | Codex CLI 可执行文件路径 |
| `OPENBOT_CHAT_TIMEOUT_SECONDS` | `180` | 单个 Agent 回合的超时时间 |
| `COMPOSIO_API_KEY` | 空 | 启用 Composio 连接器目录与会话 |
| `COMPOSIO_GITHUB_AUTH_CONFIG_ID` | 空 | GitHub 连接器的 Composio Auth Config |
| `COMPOSIO_GMAIL_AUTH_CONFIG_ID` | 空 | Gmail 连接器的 Composio Auth Config |

需要连接外部应用时，在启动后端之前设置 `COMPOSIO_API_KEY` 和对应应用的 Auth Config ID。之后从「连接器」完成授权，再到 Bot 设置中开启应用和访问范围。

## 数据与安全边界

OpenBot 采用本地优先设计，但它不是完全离线的产品：

- Bot、会话、消息和附件默认保存在 `~/.openbot/openbot.db`。
- Bot 记忆默认保存在 `~/.openbot/memory/<bot-id>/MEMORY.md`。
- Bot 默认工作区位于 `~/.openbot/workspaces/<bot-id>/`；会话也可以使用你明确指定的本地目录。
- 任务上下文会发送给已配置的 AI 引擎；连接外部工具时，相关数据也会提交给对应连接器。
- Codex 按受控工作区和审批策略启动。检测到会话工作区中存在可绕过隔离的命令规则时，当前回合会停用终端工具。
- Bot 的应用访问范围按 `read` 或 `write` 配置，具体可用能力仍取决于对应连接器的授权结果。

## 当前边界

- 当前 Bot 对话执行只支持 Codex；其他 AI 提供方仍处于配置与检测阶段。
- 输入附件当前支持 `.txt`、`.md`、`.csv`，单次最多 10 个，总计不超过 25 MB。
- Bot 记忆单份上限为 24 KB、200 行。
- 当前仓库包含前后端源码，需要分别启动前后端；尚未打包为独立桌面应用。

## 开发与构建

运行后端测试：

```bash
cd backend
mvn test
```

构建后端：

```bash
cd backend
mvn clean package
```

构建前端：

```bash
cd frontend
npm run build
```

## 项目结构

```text
OpenBot/
├── backend/          Spring Boot API、Agent 编排、SQLite 与连接器
├── frontend/         React 工作区、会话、Bot 设置和连接器界面
├── docs/images/      README 产品截图与架构图
└── README.md
```

---

<p align="center">
  本地保存工作上下文，让 AI 持续参与真正的工作。
</p>
