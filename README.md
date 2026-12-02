<a id="readme-top"></a>

# Meowo

[![Paper 26.2][paper-shield]][paper-url]
[![Minecraft 26.2][mc-shield]][mc-url]
[![Kotlin 2.2][kotlin-shield]][kotlin-url]
[![Java 25][java-shield]][java-url]
[![Gradle 8.14][gradle-shield]][gradle-url]
[![MIT License][license-shield]][license-url]

> 面向 **Paper / Minecraft 26.2** 的一体化生存服插件。
> 经济、家与传送、玻璃菜单、番茄钟、矿石商店、聊天与十二只猫，共 18 个业务模块，最终打成一个可独立启停的 jar。

**最新版本**：[26.0.1][release-url] · **仓库**：[YaeSaraki/Meowo][repo-url] · **问题反馈**：[Issues][issues-url]

<details>
<summary><strong>目录</strong></summary>

<ol>
  <li><a href="#about">项目简介</a></li>
  <li><a href="#features">核心特性</a></li>
  <li><a href="#built-with">技术栈</a></li>
  <li><a href="#architecture">系统架构</a></li>
  <li><a href="#getting-started">快速开始</a></li>
  <li><a href="#permissions">命令与权限</a></li>
  <li><a href="#configuration">配置说明</a></li>
  <li><a href="#menu">玻璃菜单</a></li>
  <li><a href="#structure">目录结构</a></li>
  <li><a href="#release-notes">26.0.1 发布内容</a></li>
  <li><a href="#faq">常见问题</a></li>
  <li><a href="#contributing">贡献指南</a></li>
  <li><a href="#license">许可证</a></li>
  <li><a href="#acknowledgments">致谢</a></li>
</ol>

</details>

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

---

<a id="about"></a>

## 项目简介

Meowo 把生存服最常用的一批功能做成了一套**可组合的模块**：

- **玩家看到的是一个菜单**：六行玻璃菜单、左侧主导航、背包侧收藏与个人信息，皮肤、家、番茄钟、商店和钱包都在同一套交互里；
- **服主看到的是一排开关**：18 个业务 context 在 `config.yml` 里独立启停，关掉的模块不注册命令、不挂监听器、不占数据连接；
- **开发者看到的是契约**：`api/` 定义跨模块接口，`ui/` 是唯一允许出现菜单代码的地方，模块之间不互相 import。

它不是一个把命令堆在一起的“大杂烩”，而是把**经济、传送、菜单、专注、聊天和日常小功能**拆成各自有边界、能单独测试和启停的模块，再通过组合根装回同一个 jar。

### 设计取舍

- **模块化优先**：18 个 context 各自启停；模块之间有依赖时由 `MeowoRuntime` 按顺序拉起，`/info` 显示实际启用状态。
- **数据安全优先**：改余额与写流水在同一笔事务里完成；配置写错时拒绝整次重载，保留正在运行的模块。
- **配置不打架**：升级时只补新增的键，你改过的值一概不动；语言包缺的键由内置文案补齐。
- **不抢原版命令**：`/help` 与 `/reload` 只留在 `/meowo` 下面，避免覆盖原版 `/help` 或服务器管理插件的 `/reload`。
- **界面是数据**：菜单布局、图标、文案和动作都在 `ui.yml`，渲染器只负责把数据画成屏幕；改布局不需要改 Kotlin。
- **点击有预算**：菜单命令按功能族限流，导航和关闭保持即时响应，避免连点把经济、传送和番茄钟重复触发。

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

<a id="features"></a>

## 核心特性

### 玩家体验

- **玻璃菜单**：`/menu` 或潜行 + `F` 打开 6 × 9 玻璃菜单。左侧地图、指南针、书架进入总览、探索、帮助与规章；中央白玻璃区放功能，深灰玻璃返回最近三层，粉色分隔板关闭菜单。
- **背包侧空间**：默认打开收藏，下界之星、个人信息与个人设置都在背包侧；个人信息卡使用玩家自己的头颅皮肤，常用资料压缩在一张卡的 lore 里。
- **收藏与分享**：带收藏提示的图标按 Shift＋右键加入收藏；可分享页面在右下角显示末影之眼，把当前分类或家园列表发到聊天栏。背包右下角展示主手物品，点击后把原物品与 lore 一并展示给所有人。
- **经济**：固定精度钱包（SQLite，重启不丢）、玩家转账、每日登录补助、付费 `/tpa` 与 `/home`、`/back` 回死亡点，喵达 ModaCat 商店回收矿石。
- **家与传送**：多个家、严格落点校验与 `force` 强制传送、请求式 TPA（消息里可直接点接受 / 拒绝）、免费 `/spawn` 回城（预热、冷却、安全落点扫描）。
- **专注**：番茄钟工作 / 短休 / 长休循环、全服共享预设、BossBar + 屏幕标题 + 头顶文字三处读数。不冻结玩家，也不把人拉回原位。
- **日常**：`/sit` 坐下、`/ride` 骑玩家、`/hat` 把手里东西戴头上、潜影盒随身开、`/phantom` 让夜里的幻翼不再找你、`/size` 调体型、`/mine` 稀有矿物通报。
- **聊天**：私聊、离线邮件、表情、会话回看；十二位各有分工与性格的猫猫发言者。可接 OpenAI 兼容模型（默认关闭，会按次产生费用），不接模型时由内置应答台回答。
- **状态**：静止 3 分钟自动挂机，期间免伤、不可碰撞；名牌上的状态圆点随之变化（番茄钟进行中为红色）。

### 服务器管理

- **独立开关**：18 个模块在 `config.yml` 的 `contexts` 下逐个启停；关掉 `economy` 时，依赖它的 `teleport`、`home`、`shop` 会一起停用，`/info` 会给出实际状态。
- **权限优先**：`/meowo help` 按权限分页，只列出执行者能用的命令；管理命令、强制传送、查看他人背包都有独立权限节点。
- **配置热重载**：`/meowo reload` 校验配置、语言和模块开关；解析失败会点名位置并保留当前运行状态，菜单布局改动则按文档重启生效。
- **只读 HTTP 快照**：`webapi` 默认关闭，打开后只监听本机，提供 `/health` 与 `/api/v1/snapshot` 等只读端点，适合交给同机 Cloudflare Tunnel。
- **双语**：`language-mode: player` 按玩家客户端语言切换中英文；`server` 模式全服统一使用 `locale`。
- **数据可备份**：钱包、邮件、番茄钟预设、猫的画像都落在 `plugins/Meowo/` 下的 SQLite 文件里，停服备份整个目录即可。

### 工程质量

- **架构门禁**：`verifyArchitecture` 直接检查 `domain` 是否引用了 Bukkit、TabooLib、Adventure 或平台层，也检查 context 之间是否互相 import。
- **覆盖率门禁**：`verifyCoverage` 要求总体行覆盖 ≥ 70%，economy domain ≥ 90%。
- **配置门禁**：`ConfigSchemaTest` 检查配置键、模块清单、运行时装配与代码实际读取的键四者对齐。
- **测试基线**：当前为 **1538 项测试**、总体行覆盖率 **83.53%**、economy domain **94.74%**；中英各 **799** 个语言键。

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

<a id="built-with"></a>

## 技术栈

| 层 | 技术 |
|---|---|
| 服务端 | Paper **26.2** build 129，Minecraft 26.2 |
| 语言 | Kotlin 2.2.21；插件字节码目标 21 |
| 构建 | Gradle 8.14.3；Gradle daemon 用 JDK 21，编译 / 测试 / 服务端用 JDK 25 |
| 菜单 | TabooLib 6.2.4；菜单代码只允许出现在 `ui/` |
| 数据 | SQLite（xerial JDBC）；每个 context 管理自己的数据库文件 |
| 可选渲染 | PacketEvents 2.14.0；客户端假实体、家的定位栏、番茄钟头顶文字 |
| HTTP | 只读快照接口，默认关闭，仅监听本机 |
| 测试 | JUnit 5 + MockBukkit + JaCoCo |
| 发布 | GitHub Actions；`v*` 标签触发构建、校验与 GitHub Release |

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

<a id="architecture"></a>

## 系统架构

```mermaid
flowchart TB
    subgraph Entry["入口"]
        Cmd["/menu · /meowo<br/>根级快捷命令"]
        Chat["聊天栏按钮<br/>分享链接"]
    end

    subgraph Core["组合根 core"]
        Runtime["MeowoRuntime<br/>启停 · 重载 · 顺序"]
        Screen["ui<br/>玻璃菜单 / 屏幕数据"]
    end

    subgraph Contracts["共享层"]
        API["api<br/>跨 context 契约"]
        Shared["shared<br/>无状态工具"]
        Platform["platform<br/>Bukkit 门面"]
    end

    subgraph Contexts["18 个业务 context"]
        Economy["economy"]
        Travel["home · teleport · spawn"]
        Menu["menu"]
        Focus["pomodoro · nametag"]
        ChatCtx["chat · agents"]
        World["shop · mine · sit · hat<br/>shadowbox · invsee · avatar · render · webapi"]
    end

    subgraph Data["数据"]
        SQLite[("SQLite<br/>钱包 / 邮件 / 番茄钟 / 画像")]
    end

    Cmd --> Runtime
    Chat --> Runtime
    Runtime --> Screen
    Runtime --> Contexts
    Screen --> Menu
    Contexts --> API
    Contexts --> Shared
    Contexts --> Platform
    Contexts --> SQLite
```

**依赖方向**：`interfaces → application → domain`。`domain` 是纯净层，不引用 Bukkit、TabooLib、Adventure 或平台层；context 之间不互相 import，跨模块通信只走 `api/` 的接口契约（注册到 Bukkit `ServicesManager`）。

**数据流**：命令或菜单点击进入组合根 → 对应 context 处理 → 通过 `api/` 读取其它模块状态 → 需要时写入各自 SQLite → 结果回到聊天栏或菜单渲染器。

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

---

<a id="getting-started"></a>

## 快速开始

<a id="prerequisites"></a>

### 前置条件

| 项 | 要求 |
|---|---|
| 服务端 | **Paper 26.2**（官方 Paper；其它服务端核心未测试） |
| Minecraft / Java | 26.2 / **Java 25** |
| 必需插件 | 无。TabooLib 运行时模块与 SQLite 驱动在首次启动时自动下载 |
| 可选插件 | **PacketEvents 2.14.0** — 客户端假实体、家的原版定位栏、番茄钟头顶文字；不装时自动降级 |
| 首次启动 | 服务端需能访问 Maven Central 与 TabooLib 仓库 |
| 从源码构建 | 同时安装 JDK **21** 与 **25**；Gradle 会自动发现 |

> 运行时依赖下载到**服务端根目录的 `libraries/`**（与 `plugins/` 同级，不在插件文件夹里）。SQLite 驱动没有打进 jar，是为了不让单台服务器永远用不到的其它平台原生库占掉体积。离线部署请预先把这个目录搬到目标服；升级驱动版本时清掉 `libraries/org/xerial/`，否则 TabooLib 会复用旧缓存。

<a id="installation"></a>

### 安装

1. 把 Meowo 的 jar 放进服务端的 `plugins/`。
2. 需要客户端假实体或头顶文字时，一并放入 `packetevents-2.14.0.jar`。
3. 启动一次服务器，插件会生成 `plugins/Meowo/config.yml` 与 `lang/zh_CN.yml`、`lang/en_US.yml`。
4. 按需改配置，执行 `/meowo reload`（或重启）。
5. 输入 `/meowo help` 看自己能用的命令，或 `/menu` 直接打开总菜单。

菜单布局的默认文件在 jar 内的 `ui.yml`，**插件不会主动在插件目录生成它**：要改布局，把这份文件复制到 `plugins/Meowo/ui.yml` 再改；自己放了文件之后，那一屏的按钮就完全以你的文件为准。规范见 [docs/ui-style.md](docs/ui-style.md)，整体设计见 [docs/menu-atlas.md](docs/menu-atlas.md)。

数据都在 `plugins/Meowo/` 下（`economy/wallets.db`、`chat/mail.db`、`pomodoro/pomodoro.db`、`agents/profile.db` 等 SQLite 文件）。停服后备份整个目录最稳妥；关闭模块不会删除已有数据。

<a id="commands"></a>

### 常用命令

```bash
./gradlew check build       # 测试 + 架构门禁 + 覆盖率门禁 + 配置门禁
./gradlew test              # 只跑测试

ACCEPT_MINECRAFT_EULA=true ./gradlew :core:runServer
ACCEPT_MINECRAFT_EULA=true ./scripts/start-server.sh
```

产物是含全部 context 的单 jar，位于 `core/build/libs/`。本地测试服固定 Paper 26.2 build 129、离线模式、仅监听 `127.0.0.1:25565`。启动脚本另需 Bash、curl、Python 3；用 `MEOWO_JAVA` 指定 Java 25，用 `MEOWO_RUN_DIR` 换服务端目录。客户端联调见 `scripts/start-client.sh` 与 `scripts/dev.sh`。

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

<a id="permissions"></a>

## 命令与权限

主命令是 `/meowo`，可简写为 `/meo`，`/mw` 也是它的别名。**除 `help` 与 `reload` 外，每个子命令都有根级快捷方式**——`/eco`、`/home`、`/pay`、`/sell` 可以直接打，不需要 `meowo` 前缀。`/meowo help` 按权限分页，只列出你当前能用的命令。

下表的「默认」：`所有人` = 默认拥有，`OP` = 默认仅管理员拥有。所有节点都能用权限插件覆盖，完整权限树见 [plugin.yml](core/src/main/resources/plugin.yml)。

### 基础与管理

| 命令 | 说明 | 默认 |
|---|---|---|
| `/meowo help [页码]` | 按权限分页列出命令 | 所有人 |
| `/meowo reload` | 校验并重载配置、语言与模块开关（菜单布局改动要重启生效） | OP |
| `/info` | 版本、实际启用的模块、订阅数 | 所有人 |
| `/render spawn <数量>`、`/render clear` | 客户端假实体，只对执行者可见，需 PacketEvents | OP |

### 经济与商店

| 命令 | 说明 | 默认 |
|---|---|---|
| `/eco balance [玩家]` | 查余额，默认查自己；查他人需 `meowo.economy.balance.others` | 所有人 |
| `/eco give <玩家> <金额>`、`/eco take`、`/eco set` | 增减 / 设定余额，禁止透支 | OP |
| `/eco daily` | 补领当日登录补助（池子不足时只发剩余，不会凭空印钱） | 所有人 |
| `/eco treasury` | 查看税收池 | OP |
| `/pay <玩家> <金额>` | 转账，付款方额外付 1% 支付税 | 所有人 |
| `/sell`、`/sell gui` | 确认后卖光背包里的矿石 / 打开价目表 | 所有人 |
| `/sell hand`、`/sell all <矿物>` | 卖主手物品 / 指定矿物 | 所有人 |

### 家与传送

| 命令 | 说明 | 默认 |
|---|---|---|
| `/home [编号或名称] [force]` | 回家；`force` 忽略落点检查（需 `meowo.home.force`） | 所有人 |
| `/homes`、`/sethome`、`/delhome` | 家的菜单、设置 / 迁址、删除 | 所有人 |
| `/tpa <玩家>`、`/tpaccept`、`/tpdeny`、`/tpacancel` | 请求传送、接受、拒绝、取消；成功传送才最终扣费 | 所有人 |
| `/back` | 回到上次死亡或传送之前的位置（每次扣费） | 所有人 |
| `/spawn` | 免费回城，带预热、冷却与落点扫描 | 所有人 |
| `/setspawn` | 把世界出生点设为当前位置 | OP |

### 日常与形象

| 命令 | 说明 | 默认 |
|---|---|---|
| `/sit`、`/ride [玩家]` | 坐下 / 骑上附近玩家；潜行或再打一次可脱离 | 所有人 |
| `/hat` | 把手上的东西戴到头上，空手则摘下 | 所有人 |
| `/shadowbox`、`/shadowbox give <玩家>` | 打开主手上的潜影盒 / 发放一个（后者默认 OP） | 所有人 / OP |
| `/phantom [on\|off]` | 开关「不睡觉就刷幻翼」的原版机制，只影响自己 | 所有人 |
| `/size [up\|down\|reset\|倍数]` | 调整自己的体型（0.5～3 倍） | 所有人 |
| `/mine` | 矿物勘探与图鉴 | 所有人 |
| `/afk` | 手动标记离开；普通玩家靠静止超时自动进入 | OP |
| `/invsee <玩家>` | 查看他人背包并取走 / 交换物品 | OP |

### 菜单与专注

| 命令 | 说明 | 默认 |
|---|---|---|
| `/menu` | 打开总菜单 | 所有人 |
| `/pomodoro`、`/pomo` | 番茄钟：`gui`（默认）、`start <预设>`、`pause`、`resume`、`stop`、`next`、`stats`、`visuals <bossbar\|title> <on\|off>` | 所有人 |

### 聊天

`/msg` 与 `/mail` 有根级快捷方式，其余挂在 `/meo` 下。

| 命令 | 说明 | 默认 |
|---|---|---|
| `/meo msg <玩家或发言者> <内容>` | 私聊玩家或某只猫 | 所有人 |
| `/meo mail` | 离线私信邮箱 | 所有人 |
| `/meo who`、`/meo replay`、`/meo em` | 列出发言者、回看一段对话、表情菜单 | 所有人 |
| `/meo known`、`/meo forget` | 查看猫对你的印象 / 让猫忘掉你（需开启 `agents`） | 所有人 |

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

<a id="configuration"></a>

## 配置说明

改完执行 `/meowo reload`；配置解析失败会拒绝整次重载并保留运行中的模块，日志会点名出错的位置。启动与重载时插件只**补上新增的键**（保留原注释），不会覆盖你写的值；想恢复默认值就删掉那一行再重启。

| 文件 | 管什么 |
|---|---|
| `plugins/Meowo/config.yml` | 模块开关、语言策略、税率与补助、传送与出生点、聊天、番茄钟、商店价目表等 |
| `plugins/Meowo/ui.yml` | 菜单布局：槽位、图标、文案、点击动作（`action` 可以是一条以点击者身份执行的命令，也可以是 `@back` 这类内置动作） |
| `plugins/Meowo/lang/zh_CN.yml`、`en_US.yml` | 玩家可见文案；`language-mode: player` 按客户端语言切换，`server` 则全服统一用 `locale` |

常用的一段：

```yaml
language-mode: player   # player = 按玩家客户端语言；server = 全服统一
locale: zh_CN           # 控制台与兜底语言
contexts:               # 每个模块独立开关，改完 /meowo reload
  economy: true
  menu: true
  render: true
  teleport: true
  spawn: true
  agents: false         # 多猫猫 AI，唯一会按次花钱的模块
  webapi: false         # 只读 HTTP 接口，会开端口
economy:
  currency: { name: Meo, symbol: "ฅ" }
  teleport-tax: { rate: "0.001", minimum: "1.00", maximum: "233.00" }
  pay-tax: { rate: "0.01" }
  daily-subsidy: { enabled: true, amount: "1.00", timezone: Asia/Shanghai }
```

完整带注释的默认配置见 [core/src/main/resources/config.yml](core/src/main/resources/config.yml)。几处容易踩到的：

- **模块之间有依赖**：关掉 `economy` 后，`teleport`、`home`、`shop` 会一起停用；用 `/info` 看实际启用状态，不要只看配置文件。
- **菜单布局改动要重启**：`/meowo reload` 会校验 `ui.yml` 并补新增的键，但已经打开的菜单仍按旧布局构建，新布局要重启服务器或插件才生效。
- **AI 猫默认关闭**：`contexts.agents: true` 之外还要填 `agents.base-url` 与 `agents.api-key`（建议用环境变量 `MEOWO_AGENTS_API_KEY`，环境变量优先）。它是唯一按调用计费的模块，不配端点时猫只会简短回应，不会假装能回答。
- **HTTP 接口默认关闭**：打开后只监听 `127.0.0.1:8080`，提供 `/health` 与 `/api/v1/snapshot` 等只读端点，除 `/health` 外都要带 `X-Meow-Secret`。`webapi.secret` 留空时该模块**拒绝启动**；密钥可用 `MEOWO_WEBAPI_SECRET` 提供。对外请走同机的 Cloudflare Tunnel，**不要把端口直接暴露到公网**。端点清单见 [contexts/meowo-webapi/README.md](contexts/meowo-webapi/README.md)。
- **界面与文案**：菜单按钮写错（槽位越界、撞槽位、未知动作）会拒绝整次重载；语言文件支持 `§` 颜色码与 `\n` 换行，两条语言的键名与占位符必须对齐。

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

<a id="menu"></a>

## 玻璃菜单

菜单是 Meowo 的主界面，也是这套模块化架构最直观的展示。

- **6 × 9 槽位**：左侧 `9/18/27` 是总览、探索、帮助与规章；中央白玻璃区承载内容，深灰功能列只放功能按键，紫色玻璃做主题点缀。
- **主导航和背包侧分工**：主菜单控制主菜单，背包侧控制收藏、个人信息和个人设置；两边各自记住自己的页面，不互相抢状态。
- **返回与关闭**：深灰玻璃返回上一页，最多记录最近三层；粉色分隔板关闭菜单。
- **收藏**：带收藏提示的图标按 Shift＋右键加入或移除收藏；背包侧收藏页默认打开，也可从收藏页移除。
- **分享**：可分享页面的右下角显示末影之眼，点击把当前分类或家园列表发到聊天栏，接收者可直接点开。
- **手上的物品**：背包右下角显示主手物品的图标与数量；点击后把**原物品**（含原名字、原 lore、附魔与属性）展示在聊天栏，其他玩家可悬停查看。
- **点击限流**：按钮按功能族共享冷却——导航 250 ms、设置 500 ms、体型 120 ms、番茄钟编辑 120 ms、番茄钟控制 700 ms、开始 / 创建 1.5 s、家园编辑 400 ms、家园写入 1 s、传送 1.5 s、经济 1 s；分享沿用 5 s。返回、关闭、翻页不受限，`meowo.admin` 可绕过。

完整槽位、对齐规则和配色见 [docs/menu-atlas.md](docs/menu-atlas.md)，样式规范见 [docs/ui-style.md](docs/ui-style.md)。

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

<a id="structure"></a>

## 目录结构

```text
.
├── api/                  # 跨 context 契约（EconomyAPI、UIAPI、FocusAPI…）
├── shared/               # 无状态工具
├── platform/             # Bukkit 门面（ChatLine、Messages、Durations…）
├── ui/                   # 唯一的菜单渲染模块；屏幕是数据
├── core/                 # 组合根 MeowoRuntime、配置、语言、插件入口
├── contexts/             # 18 个业务 context
│   ├── meowo-economy/    # 钱包、转账、税收、每日补助
│   ├── meowo-menu/       # 主菜单、家园列表、个人信息、分享
│   ├── meowo-home/       # 家、落点校验、强制传送
│   ├── meowo-pomodoro/   # 番茄钟状态机、共享预设、三处读数
│   ├── meowo-chat/       # 聊天管线、邮件、发言者、风纪委员
│   └── …                 # 传送、回城、商店、矿脉、坐骑、帽子等
├── docs/                 # 开发准本、验收、菜单规范
└── scripts/              # 本地服、客户端与发布脚本
```

模块清单以 [settings.gradle.kts](settings.gradle.kts) 为准；模块关系与跨 context 契约见 [CONTEXT-MAP.md](CONTEXT-MAP.md)。

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

<a id="release-notes"></a>

## 26.0.1 发布内容

- [x] 玻璃菜单按中轴对称绘制，静态页不再铺满玻璃，边框不再盖住按钮
- [x] 聊天栏里的插件按钮恢复可点击，帮助分页、传送请求都能直接操作
- [x] 背包右下角展示主手物品，点击后在聊天栏展示原物品与 lore
- [x] 个人信息卡使用玩家自己的头颅皮肤，常用资料压缩在一张卡里
- [x] 番茄钟预设全服共享，只有所有者能改删，其他玩家可复制
- [x] 个人设置中的番茄钟进度条 / 屏幕标题开关原位刷新
- [x] 菜单命令按功能族限流，体型、番茄钟编辑器保留快速连点
- [x] 当前基线：1538 项测试、总体行覆盖率 83.53%、economy domain 94.74%、中英各 799 个语言键

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

<a id="faq"></a>

## 常见问题

| 现象 | 排查方向 |
|---|---|
| 没装 PacketEvents 会怎样？ | `render` 报告依赖缺失并停用，家的原版定位栏与番茄钟头顶文字自动隐藏；BossBar、屏幕标题和其余模块照常工作 |
| 首次启动连不上外网 / 离线服怎么装？ | 从一台已成功启动的服务器复制整个 `libraries/` 目录（与 `plugins/` 同级）过去，或预先放好 TabooLib 模块与 `sqlite-jdbc` 的 jar |
| `/home` 一直说「落点不安全」？ | 家的坐标不会跟着世界变化：挖掉脚下方块、砌进墙里、动了世界边界都会导致回不去。用 `/home <编号或名称> force` 或 GUI 的强制传送按钮直接回到保存时的原坐标，费用相同；开关是 `home.force`，权限 `meowo.home.force`（默认所有人） |
| 猫的回答很短 / 不接话？ | `agents` 默认关闭，此时由内置应答台回答。开启并配置好模型端点后才会由 AI 接管；注意它是全插件唯一会按次产生费用的模块 |
| 改了语言文件没生效？ | 执行 `/meowo reload`。`language-mode: player` 按玩家客户端语言选文件，排查时可临时改成 `server` 并指定 `locale` |
| 挂机后走动为什么没解除？ | 插件从不移动挂机中的玩家，走动也不解除；下蹲、挥手、吃东西、切换物品栏或发言可以退出，被生物或船拖走超过 5 格会自动解除 |
| 菜单按钮点太快没反应？ | 菜单按功能族限流，第一次被拦会提示「操作太快了」；导航、返回、关闭和翻页不受限，管理员可用 `meowo.admin` 绕过 |
| 遇到问题去哪反馈？ | 先看启动日志与 `/info` 里的实际模块状态，再带着日志到 [GitHub Issues][issues-url] 反馈 |

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

<a id="contributing"></a>

## 贡献指南

1. 先读 [docs/minimax/README.md](docs/minimax/README.md)：架构红线、生命周期、线程模型、数据不变量与本机环境的坑都在那里。
2. 从 `main` 切出特性分支：`git checkout -b feature/your-feature`。
3. 提交前跑通本地校验：`./gradlew check build`。
4. 提交信息用 conventional commits 带 scope，正文中文：`feat(economy): …`、`fix(menu): …`、`docs: …`。
5. 加一条玩家可见文案要同时改 `zh_CN.yml` 与 `en_US.yml`，键名与占位符完全对齐。
6. 改动测试数、覆盖率或语言键基线时，同步更新 [docs/minimax/README.md](docs/minimax/README.md) 与 [docs/acceptance.md](docs/acceptance.md)。

跨模块改动请优先通过 `api/` 的接口契约完成，不要在 context 之间直接 import 实现；菜单布局与渲染只放在 `ui/`。

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

<a id="license"></a>

## 许可证

[MIT](LICENSE)。

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

<a id="acknowledgments"></a>

## 致谢

- [Paper](https://papermc.io/) · [Minecraft](https://www.minecraft.net/)
- [TabooLib](https://github.com/TabooLib/TabooLib) · 菜单运行时与模块加载
- [Adventure](https://docs.advntr.dev/) · 文本与聊天组件
- [MockBukkit](https://github.com/MockBukkit/MockBukkit) · 单元与集成测试
- [PacketEvents](https://github.com/retrooper/packetevents) · 客户端假实体渲染
- [Shields.io](https://shields.io) · [Best-README-Template](https://github.com/othneildrew/Best-README-Template)

<p align="right">(<a href="#readme-top">返回顶部</a>)</p>

<!-- MARKDOWN LINKS -->
[paper-shield]: https://img.shields.io/badge/Paper-26.2-2B2B2B
[paper-url]: https://papermc.io/
[mc-shield]: https://img.shields.io/badge/Minecraft-26.2-62B47A?logo=minecraft&logoColor=white
[mc-url]: https://www.minecraft.net/
[kotlin-shield]: https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white
[kotlin-url]: https://kotlinlang.org/
[java-shield]: https://img.shields.io/badge/Java-25-ED8B00?logo=openjdk&logoColor=white
[java-url]: https://openjdk.org/
[gradle-shield]: https://img.shields.io/badge/Gradle-8.14-02303A?logo=gradle&logoColor=white
[gradle-url]: https://gradle.org/
[license-shield]: https://img.shields.io/badge/License-MIT-green
[license-url]: LICENSE
[release-url]: https://github.com/YaeSaraki/Meowo/releases/tag/v26.0.1
[repo-url]: https://github.com/YaeSaraki/Meowo
[issues-url]: https://github.com/YaeSaraki/Meowo/issues
