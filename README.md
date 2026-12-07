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
| **主 Bot 委派** | 从侧栏的 Bot 菜单「设为主 Bot」，然后在聊天里明确请它把任务交给另一个 Bot。例如「请后端 Agent 拟三条 API 文档规范，并汇总结果」。最多四个子 Bot 可在独立会话并行工作。主会话可继续聊天，子任务完成后会自动汇总，交付文件也可从委派卡片进入子会话下载。 |
| **项目群聊** | 在侧栏 Bot 右侧「+」选择「新建群聊」，配置成员和默认应答 Bot。未指定共享目录时，每个 Bot 在自己的私有工作区执行；可点名一个或多个 Bot，多人按点名顺序执行并复用群聊前文。回复、追问、回执和交付文件在同一条群聊时间线上查看。 |
| **独立任务空间** | 同一个 Bot 可创建多条会话，每条会话可绑定不同本地目录，并可改名、归档或删除。 |
| **实时执行过程** | 流式展示回复、工具调用、执行摘要和等待状态；可以随时停止当前回合。 |
| **回合工作回执** | 每次任务结束后记录原始任务、耗时、工具成功与失败数量、Token 用量、交付文件和具体文件变更。 |
| **文件变更审阅** | 直接查看新增、修改、删除的文件和 Unified Diff，并从回执打开当前会话的只读工作区浏览文件。 |
| **失败恢复与诊断** | 重试保留原消息、附件和执行目录。服务重启后可在回执里继续中断的任务。有外部操作记录时，先核对再继续。 |
| **花费统计** | 在「设置 → 花费」查看每日趋势，按 Bot、模型、引擎和来源分组，打开回合诊断或导出 CSV。金额标注为估算或引擎上报。 |
| **全局搜索** | 搜索历史消息、附件文件名、回合工具事件、Bot 记忆主题和 Skill，并直接跳到对应内容。 |
| **人在回路中** | Agent 遇到关键选择时弹出问题卡；涉及受保护操作时展示审批卡，处理完继续原任务。 |
| **文件进、文件出** | 支持拖入或上传 `.txt`、`.md`、`.csv`，Agent 生成的文件会作为下载卡片附着在会话中。 |
| **Bot 分层记忆** | 主记忆、主题记忆和变更历史分开保存。Bot 可以记住、修正、忘记、读取或更新主题，每个变更都能手动恢复。 |
| **自动记忆提炼** | 成功对话会先进入缓冲；连续 6 轮或会话安静 2 分钟后，后台模型提取长期偏好、事实和决策，校验证据后自动写入。 |
| **Bot Skills** | 每个 Bot 可维护独立 `SKILL.md`，启用后自动用于匹配任务；Bot 也能提议新 Skill，默认审核后才会启用。 |
| **自动化触发** | 支持每天、每周、Cron、一次性、Webhook 和应用事件，可选择时区、过滤事件、启停、立即运行，并在独立会话中执行、保留运行历史。 |
| **连接真实工作工具** | 通过 Composio 管理连接器；当前提供 GitHub、Gmail 授权、读写范围设置和 GitHub 仓库浏览。 |
| **本地数据存储** | Bot、会话、消息、附件和记忆默认保存在本机 SQLite 与文件目录中。 |

### 一次完整任务如何发生

1. 选择一个 Bot，或为当前任务新建会话与工作目录。
2. 描述目标，必要时附上文本、Markdown 或 CSV。
3. Agent 读取上下文并开始执行，界面实时显示工具和阶段状态。
4. 遇到需要你决定的事项，Agent 在原会话中追问；回答后任务继续。
5. 回合结束后查看工作回执、Token 用量、文件 Diff 和交付文件。
6. 失败或重启中断后，从回执重试或继续。Codex 原会话失效时，OpenBot 会在新会话中带入近期消息。
7. 重要的长期偏好写入 Bot 记忆；重复任务的方法可以保存为 Skill，从下一轮对话开始生效。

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

左侧是连接器中心，可按工作场景接入代码、邮件、文档和任务工具。在侧栏选择「⋯ → 编辑 Bot → 配置」可管理长期指令、AI 模型和应用权限，记忆在「高级」页。

<p align="center">
  <a href="docs/images/openbot-search.png">
    <img src="docs/images/openbot-search.png" width="82%" alt="OpenBot 全局搜索" />
  </a>
</p>

### 记忆与 Skill

<p align="center">
  <a href="docs/images/openbot-edit-bot-general.png">
    <img src="docs/images/openbot-edit-bot-general.png" width="49%" alt="OpenBot 编辑 Bot 通用页" />
  </a>
  <a href="docs/images/openbot-memory-skills.png">
    <img src="docs/images/openbot-memory-skills.png" width="49%" alt="OpenBot 编辑 Bot 高级页：记忆与 Skill" />
  </a>
</p>

在 Bot 菜单中进入「编辑 Bot」。通用页只管理头像和背景色，高级页管理记忆、Skill 和自动化触发：

- **Bot 记忆**保存每轮都会加载的核心偏好和事实。
- **主题记忆**保存项目、客户或领域的详细资料；每轮只注入主题索引，Bot 需要时通过 `topic_read` 读取全文。
- **变更历史**记录每次创建、编辑和删除，可一键恢复。
- **Skills**管理 `SKILL.md`。启用后，匹配任务的 Skill 会自动加入 Agent 指令。
- Bot 通过对话创建的新 Skill 默认停用，需要你在设置里审阅后启用。

一个最小 Skill 示例：

```markdown
---
name: weekly-report
description: 根据销售数据生成固定格式的周报
---

# 目标

生成包含摘要、指标和风险的 Markdown 周报。

# 步骤

1. 读取本周销售数据。
2. 按实收金额汇总。
3. 对比上周并标记异常。
4. 输出周报并列出数据缺口。
```

<p align="center">
  <a href="docs/images/openbot-skill-editor.png">
    <img src="docs/images/openbot-skill-editor.png" width="82%" alt="OpenBot SKILL.md 编辑器" />
  </a>
</p>

### 自动化触发

高级页的「自动化触发」支持：

- 每天或每周的固定时间
- 六字段 Cron：`秒 分 时 日 月 周`
- 一次性执行时间
- Webhook：外部系统向 Bot 的私有地址发送 JSON 后启动
- 应用事件：按 `event_type` 和 JSON Payload 过滤后再启动
- IANA 时区，例如 `Asia/Shanghai`
- 可选工作目录；留空时使用 Bot 默认工作区
- 启停、立即运行和历史记录

每次运行都会创建一个独立会话，并自动使用该 Bot 当前的记忆和已启用 Skill。同一自动化不会同时运行两份：时间触发发生重叠时记录为跳过，Webhook 和应用事件则进入有限长度的队列。

除了在界面中手动添加，也可以直接在对话里说：

> 每天早上 9 点整理过去 24 小时的行业新闻，输出三条摘要。

Bot 会调用 `automation_info` / `automation_manage` 创建持久化自动化，并回报时区、首次运行时间或触发地址。后续还可以通过自然语言查询、修改、暂停、立即运行或删除任务；创建前会检查是否已经有相同指令和触发规则的任务。

Webhook 和应用事件使用私有 URL。调用时可以通过 `X-OpenBot-Event`、`X-GitHub-Event`、`X-GitLab-Event` 或 `X-Event-Key` 传事件类型，通过 `X-OpenBot-Delivery` 或 `X-GitHub-Delivery` 传投递 ID。重复投递会被忽略；上一轮仍在运行时，新事件进入队列，不会丢失。

例如创建一个事件类型为 `pull_request`、过滤条件为 `{"action":"opened"}` 的自动化后，可以这样模拟 GitHub 投递：

```bash
curl -X POST "http://127.0.0.1:8080/api/automation-triggers/<trigger-token>" \
  -H "Content-Type: application/json" \
  -H "X-GitHub-Event: pull_request" \
  -H "X-GitHub-Delivery: delivery-42" \
  -d '{"action":"opened","number":42}'
```

<p align="center">
  <a href="docs/images/openbot-schedules.png">
    <img src="docs/images/openbot-schedules.png" width="49%" alt="OpenBot 自动化列表" />
  </a>
  <a href="docs/images/openbot-schedule-editor.png">
    <img src="docs/images/openbot-schedule-editor.png" width="49%" alt="OpenBot 自动化编辑器" />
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
2. 在聊天顶部选择 Codex 模型，可应用到当前会话或设为 Bot 默认。
3. 进入「设置 → AI」，确认 Codex 已安装并登录。
4. 在 Bot 的「⋯ → 编辑 Bot → 配置」中补充长期指令，必要时在「高级」页打开 Bot 记忆。

## 可选配置

| 环境变量 | 默认值 | 作用 |
| --- | --- | --- |
| `SERVER_ADDRESS` | `0.0.0.0` | 后端监听地址；本地使用建议设为 `127.0.0.1` |
| `OPENBOT_DATABASE_FILE` | `~/.openbot/openbot.db` | SQLite 数据文件 |
| `OPENBOT_MEMORY_ROOT` | `~/.openbot/memory` | Bot 长期记忆目录 |
| `OPENBOT_MEMORY_CAPTURE_ENABLED` | `true` | 是否启用自动记忆提炼 |
| `OPENBOT_MEMORY_CAPTURE_QUIET_MS` | `120000` | 会话安静多久后触发提炼 |
| `OPENBOT_MEMORY_CAPTURE_MAX_TURNS` | `6` | 累计多少轮后立即触发提炼 |
| `OPENBOT_SKILL_ROOT` | `~/.openbot/skills` | Bot Skill 目录 |
| `OPENBOT_WORKSPACE_ROOT` | `~/.openbot/workspaces` | Bot 默认工作目录 |
| `OPENBOT_CODEX_CLI` | `codex` | Codex CLI 可执行文件路径 |
| `OPENBOT_CHAT_TIMEOUT_SECONDS` | `180` | 单个 Agent 回合的超时时间 |
| `COMPOSIO_API_KEY` | 空 | 启用 Composio 连接器目录与会话 |
| `COMPOSIO_GITHUB_AUTH_CONFIG_ID` | 空 | GitHub 连接器的 Composio Auth Config |
| `COMPOSIO_GMAIL_AUTH_CONFIG_ID` | 空 | Gmail 连接器的 Composio Auth Config |

需要连接外部应用时，在启动后端之前设置 `COMPOSIO_API_KEY` 和对应应用的 Auth Config ID。之后从「连接器」完成授权，再到对应 Bot 的「编辑 Bot → 配置」中开启应用和访问范围。

## 数据与安全边界

OpenBot 采用本地优先设计，但它不是完全离线的产品：

- Bot、会话、消息和附件默认保存在 `~/.openbot/openbot.db`。
- Bot 主记忆保存在 `~/.openbot/memory/<bot-id>/MEMORY.md`。
- 主题记忆保存在 `~/.openbot/memory/<bot-id>/topics/`，变更历史保存在同目录的 `journal.json`。
- Skill 保存在 `~/.openbot/skills/<bot-id>/<skill-name>/SKILL.md`，启停状态保存在同 Bot 目录的 `skills.json`。
- Bot 默认工作区位于 `~/.openbot/workspaces/<bot-id>/`；会话也可以使用你明确指定的本地目录。
- 任务上下文会发送给已配置的 AI 引擎；连接外部工具时，相关数据也会提交给对应连接器。
- 自动记忆提炼会把待提炼的成功对话和当前记忆发送给 Bot 使用的 AI 引擎；可在 Bot 的「编辑 Bot → 高级 → 自动提炼」中关闭。
- Codex 按受控工作区和审批策略启动。检测到会话工作区中存在可绕过隔离的命令规则时，当前回合会停用终端工具。
- Bot 的应用访问范围按 `read` 或 `write` 配置，具体可用能力仍取决于对应连接器的授权结果。
- 自动化触发、最近运行状态和运行历史保存在 `~/.openbot/openbot.db`。

## 当前边界

- 当前 Bot 对话执行只支持 Codex；其他 AI 提供方仍处于配置与检测阶段。
- 输入附件当前支持 `.txt`、`.md`、`.csv`，单次最多 10 个，总计不超过 25 MB。
- Bot 记忆单份上限为 24 KB、200 行。
- 自动提炼只处理成功回合；失败、无回复和已关闭记忆的回合不会进入提炼。
- 自动化触发需要 OpenBot 后端保持运行；时间触发在停机期间错过的最新任务会在 12 小时内补跑一次，更早的轮次记录为错过。Webhook 和事件投递需要源系统能够访问 OpenBot 后端地址。
- 每个 Bot 最多保存 40 个记忆主题，单个主题不超过 64 KB。
- 每个 Bot 最多保存 100 个 Skill，单个 `SKILL.md` 不超过 256 KB。
- 自动注入对话的 Skill 总内容上限为 64 KB。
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
