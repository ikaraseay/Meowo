# 验收记录

> **当前基线见 [minimax/README.md 的「当前基线」一节](minimax/README.md#当前基线2026-12-02-实测)。** 测试数与覆盖率集中记录在那里。

## 2026-12-02 菜单点击频率限制（26.0.1）

| 项目 | 结果 | 证据 |
|---|---|---|
| 菜单命令按功能族共享冷却，而不是所有按钮一刀切 | 通过 | `MenuRateLimitsTest`、`MenuRateLimits` |
| 番茄钟编辑器保留快速连点，开始/创建有更长冷却 | 通过 | `MenuRateLimitsTest` |
| 导航、返回、关闭、翻页保持即时响应 | 通过 | `UIRenderer.dispatch`、`MenuRateLimitsTest` |
| 分享继续使用菜单上下文自带的 5 秒冷却，不重复等待 | 通过 | `MenuRateLimitsTest`、`MainMenuIntegrationTest` |
| 被拦下的第一次点击提示，同一窗口内继续点击不刷屏 | 通过 | `MenuRateLimitsTest` |
| 玩家退服清理冷却状态，`meowo.admin` 可绕过 | 通过 | `UIService.quit`、`UIRenderer` |

`check build` 通过 1538 项测试，总体行覆盖率 83.53%，economy domain 行覆盖率 94.74%。中英各 799 个语言键。

## 2026-12-02 个人信息与共享番茄钟（26.0.1）

| 项目 | 结果 | 证据 |
|---|---|---|
| 聊天栏的「资料」卡多一行「学习时间」，数值来自 `FocusAPI` | 通过 | `ProfileCache`、`PomodoroIntegrationTest` |
| 背包侧「邮箱」改为「个人信息」，汇总名字、UUID、注册、在线、累计、学习时间与余额 | 通过 | `MenuContext`、`MenuRenderingTest` |
| 专注程度与货币数量在个人信息面板中展示，不在番茄钟页 | 通过 | `MenuContext.profileCells` |
| 番茄钟的成就/预设库对所有玩家共享，只有所有者能改删，别人可复制 | 通过 | `PresetServiceTest`、`SqlitePresetRepositoryTest` |
| 番茄钟主屏只保留暂停、进入休息、结束；开始、预设管理不再占功能键 | 通过 | `PomodoroIntegrationTest`、`MenuRenderingTest` |
| 预设编辑器的字段显示真实数值，不再出现 `{0}` 占位符 | 通过 | `PomodoroIntegrationTest` |
| 新建/编辑预设的保存按钮在白色内容区，重置/副本/删除在灰色导轨 | 通过 | `PomodoroIntegrationTest`、`MenuRenderingTest` |
| 进度条与屏幕标题开关搬到个人设置，并原位刷新 | 通过 | `MainMenuIntegrationTest` |
| 番茄钟命令帮助从番茄钟页移到帮助与规章页 | 通过 | `MainMenuIntegrationTest` |
| 个人设置中的「进度条 / 屏幕标题」开关标明属于番茄钟 | 通过 | `MainMenuIntegrationTest`、`PomodoroIntegrationTest` |
| 个人信息压缩为一张玩家卡，常用字段集中在该物品 lore 中 | 通过 | `UILoaderTest`、`MenuRenderingTest` |
| 「在线时长」「累计在线」不再重复；累计游戏时间按 tick 正确换算 | 通过 | `DurationsTest`、`ProfileCache` |

`check build` 通过 1529 项测试，总体行覆盖率 83.53%，economy domain 行覆盖率 94.74%。中英各 798 个语言键。

## 2026-12-02 聊天栏按钮与手上的物品（26.0.1）

| 项目 | 结果 | 证据 |
|---|---|---|
| 帮助页的「上一页 / 下一页」在聊天栏里可点 | 通过 | `ChatLineInjectionTest`、`MeowoRuntimeTest` |
| 传送请求的「接受 / 拒绝」在聊天栏里可点 | 通过 | `ChatLineInjectionTest` |
| 聊天栏仍然剥掉**玩家自己**消息里的点击事件 | 通过 | `ChatLineInjectionTest` |
| 背包侧右下角展示手上的物品，图标与数量都是真的 | 通过 | `UIRendererHandTest` |
| 点击后物品与它的说明出现在聊天栏里，所有人都能看 | 通过 | `MenuRenderingTest` |
| 手是空的时那里仍是粉色分隔板 | 通过 | `UIRendererHandTest` |
| 背包角落保留物品自己的名字与说明，并多一行「点击展示」提示 | 通过 | `UIRendererHandTest`、26.2 实服 |
| 聊天栏里名字上挂着**物品本身**的悬浮卡（原名、原说明、附魔） | 通过 | `MenuRenderingTest`、26.2 实服 |

根因是聊天线的净化器：它把**整条**消息体上的点击事件都剥掉了，而帮助页的翻页按钮与传送请求的
「接受 / 拒绝」正是消息体的一部分，于是读者看到一个像按钮的文字，点下去什么也不会发生。现在净化
只针对**客户端带来的**内容（聊天边界已经在做），插件自己写的按钮通过一个显式开关保留；不写这个
开关的调用方仍然被净化。

`check build` 通过 1520 项测试，总体行覆盖率 83.88%，economy domain 行覆盖率 94.74%。中英各 785 个语言键。

物品在聊天栏里原来只是「材料名 ×数量」一句话，等于用文字描述了一件物品。现在聊天栏里的名字挂
着**物品本身**（Paper 由物品栈直接生成悬浮卡：原名、原说明、附魔与属性都在里面），说明也逐行
写出来；菜单角落的那件物品除了自己原有的名字与说明，还多一行「点击把这件物品展示给所有人」。

## 2026-12-02 预设入口与菜单提示（26.0.1）

集成测试验证了番茄钟首页中央显示自定义预设、右键进入编辑器、家园确认页的床只展示家园信息，以及旧语言包中的幻翼跟随说明不会覆盖新说明。`check build` 通过 1510 项测试，总体行覆盖率 83.99%。

## 2026-12-02 对称布局与番茄钟读数（26.0.1）

菜单改为**一条中轴**（第 5 列）的画法：[`platform/MenuChrome`](../platform/src/main/kotlin/com/meowo/platform/MenuChrome.kt) 现在只提供两件事——白色区的对称排布，和功能按键的镜像对位置。

| 项目 | 结果 | 证据 |
|---|---|---|
| 白色区每一行都以中轴对称；两格上下摆、三格横着排 | 通过 | `MenuChromeTest`、`MenuRenderingTest` |
| 17 项的近满页面仍然均衡（`3/5/5/4`，最外一行带一个空位） | 通过 | `MenuChromeTest`、`MenuRenderingTest` |
| 功能按键只落在深灰玻璃，并按 `11/17`、`20/26`、`29/35`、`38/44`、`49/51` 成对 | 通过 | `MenuChromeTest`、`UILoaderTest`、`MenuRenderingTest` |
| 功能按键为奇数时，多出的一个落在轴上的 `5`，不吊在一边 | 通过 | `MenuChromeTest`、`MenuRenderingTest` |
| 翻页箭头 `48/52` 与读数 `50` 对齐白色区左右边缘与中轴 | 通过 | `UILoaderTest`、`MenuRenderingTest` |
| 家园列表的「关闭导航」落在轴上，不再偏在一侧 | 通过 | `MenuRenderingTest` |
| 番茄钟读数在 `50`，**每秒重绘**，名字就是走动的时钟 | 通过 | `PomodoroIntegrationTest`、Paper 协议客户端 |
| 番茄钟、家园编辑、预设编辑的按钮都搬到深灰玻璃上 | 通过 | `MenuRenderingTest`、`UILoaderTest` |

Paper 26.2 隔离服用协议客户端核对了四块面板的实际槽位：总览的六个入口落在 `22/23/24` 与 `31/32/33`，帮助页的七条落在 `13/14/15`、`22/23/24` 与 `32`，家园列表十项落在 `30–34` 与 `21–25`，番茄钟的十个动作落在 `11/17`、`20/26`、`29/35`、`38/44`、`49/51`，读数在 `50`。番茄钟运行时协议客户端在五秒内收到六次 `set_slot`（槽位 `50`），时钟确实在走。

全量构建通过 1510 项测试，总体行覆盖率 83.98%，economy domain 行覆盖率 94.74%。中英各 782 个语言键。

> 顺带修好了 HEAD 里一处**编译不过**的测试引用：`core/MeowoRuntimeTest.kt` 指向了不存在的 `com.meowo.teleport.BiomePalette`（类在 `com.meowo.platform`）。增量编译一直没重编那个文件，所以它一直藏着；`--rerun-tasks` 才会暴露。

## 2026-12-01 中心布局与收藏（26.0.1）

在隔离的 Paper 26.2 服通过协议客户端检查了第二列的白玻璃、背包侧的邮箱和个人设置、收藏首格及粉色关闭格的隐藏提示标记。可用 Shift＋右键添加与移除收藏，左键打开收藏项。菜单右下角的分享按钮将当前页发到聊天栏。点击背包侧粉色分隔板关闭后，客户端再次收到原背包内容，测试用的 3 颗钻石仍在原槽位。图形客户端的实际观感尚未人工验收。

Paper 协议客户端还验证了背包侧可在收藏与个人设置之间切换，上方窗口及内容保持原样。点击性别和幻翼设置时，背包侧按钮原位刷新。切换上方分类时保留背包侧设置，关闭后重新打开则默认显示收藏。

`MenuRenderingTest` 直接验证双项竖排、三项横排、对称翻页、右下角分享及其关闭回退、收藏手势和三层返回上限。Paper 协议客户端也核对了背包侧的首列入口、性别单键循环及上方页面保留。全量构建通过 1502 项测试，总体行覆盖率 83.88%，economy domain 行覆盖率 94.74%。中英各 754 个语言键。

## 2026-12-01 上一版总菜单验收

2026-12-01 总菜单验收通过 `./gradlew check build --offline`，共 1498 项测试全部通过，总体行覆盖率 82.16%，economy domain 行覆盖率 94.74%，中英各 748 个语言键。自动化覆盖新六行玻璃骨架、红石火把分类、常显示区、20 格内容区、深灰返回玻璃、无提示框玻璃、分页分享、分享冷却与禁言、聊天昵称及旧邮箱库兼容、TAB 星标颜色、上下文重载及原有状态后缀。Paper 26.2 隔离服用协议客户端验证了从主菜单进入个人设置并打开昵称输入框。无固定栏布局的实际玻璃观感尚待图形客户端验收。

## 2026-12-01 无固定栏玻璃菜单（26.0.1）

菜单按截图布局重做：[`platform/MenuChrome`](../platform/src/main/kotlin/com/meowo/platform/MenuChrome.kt) 铺满 6 × 9 玻璃骨架。左列四支红石火把是主分类，第二列常驻邮箱、个人设置、分享与关闭，中央 5 × 4 是功能内容。顶部与底部不再有固定标题栏或命令栏，空闲深灰玻璃返回上一层，内容空位统一铺白色玻璃。所有玻璃无名称、无 lore，并隐藏悬停提示框。

| 项目 | 结果 | 证据 |
|---|---|---|
| 四支红石火把固定在 `9/18/27/36`；常显示区固定在 `10/19/28/37` | 通过 | `MenuChromeTest`、`UILoaderTest`、`MainMenuIntegrationTest` |
| 无固定顶栏/底栏；顶部与底部只画玻璃 | 通过 | `MenuChromeTest`、`UILoaderTest` |
| 内容区恒为 `12–16 / 21–25 / 30–34 / 39–43` 共 20 格，空位为白色玻璃 | 通过 | `MenuChromeTest`、`UILoaderTest` |
| 空闲深灰玻璃位于 `11/20/29/38` 与边框，点击返回上一层；翻页按钮可覆盖返回列 | 通过 | `MenuChromeTest`、`UIRenderer`、`MenuNavigationTest` |
| 所有玻璃名称与 lore 为空，并设置隐藏提示框 | 通过 | `MenuChromeTest` |
| 家园列表、番茄钟字段和确认页已迁移到 20 格布局 | 通过 | `HomeIntegrationTest`、`PomodoroIntegrationTest` |
| 返回上一层由 UI 模块的导航栈统一处理，各 context 不再各记一份父页面 | 通过 | `MenuNavigationTest`、`HomeIntegrationTest` |
| `./gradlew check build --offline` | 通过 | 1498 项测试，0 failure / 0 error / 0 skipped；覆盖率 82.16% / 94.74% |
| 真实图形客户端：白色填充、深灰返回与无提示框观感 | 未验收 | 需要图形客户端确认材质与悬停效果 |

## 2026-12-01 上一版：玻璃地图（26.0.1，已被无固定栏布局取代）

上一版只画玻璃边框与灰色玻璃插口，以 28 格内容区和固定底栏承载页面。本节保留当时的验收结论，槽位已被本轮布局取代。

## 2026-12-01 晶簇地图（已被同日玻璃布局取代）

> 本节记录的是当天的第一版：它确立了六行九列的地图骨架与统一的导航、地标、底栏位置，但边框仍是紫水晶与深板岩。下一节的「玻璃地图」把装饰全部换成玻璃，并把底栏固定为 `45` 返回 / `46` 上一页 / `47` 状态 / `48` 下一页 / `49` 分享 / `50` 总览 / `51` 邮箱 / `52` 设置 / `53` 关闭，因此本节表格中的旧槽位不再成立。

按[晶簇地图](menu-atlas.md)重做全部内置菜单：首页改为地图式布局，家园、商店、番茄钟、预设编辑与确认页共用同一套导航、地标、底栏和翻页位置。同一功能在各级页面复用同一个物品和一组文案键。

| 项目 | 结果 | 证据 |
|---|---|---|
| 全部屏幕六行九列，`0/9/18/27` 分类导航、`6/7` 邮箱与设置、`46` 返回、`47` 总览、`48/50` 翻页、`53` 关闭 | 通过 | `UILoaderTest` 逐屏断言 |
| 首页与分类页的同一入口图标、名称、说明一致 | 通过 | `UILoaderTest` 逐项比对 |
| 状态格按 `state-slots` 落到新位置 | 通过 | `UILoaderTest`、`MainMenuIntegrationTest` |
| 外部 `ui.yml` 的旧自定义页面保持原样，新版布局不覆盖它 | 通过 | `ConfigSyncTest` |
| 家园翻页、商店返回分类页、番茄钟预设编辑与确认 | 通过 | `HomeIntegrationTest`、`ShopIntegrationTest`、`PomodoroIntegrationTest` |
| 真实服务端：分类切换、家园两页翻页、返回上级、商店、番茄钟预设、规章六图标、分享到聊天栏、昵称输入框 | 通过 | Paper 26.2 隔离服 + 协议客户端（`/tmp/meowo-atlas-protocol2.log`） |
| 图形客户端观感（配色、玻璃与深板岩的观感） | 未验收 | 尚无图形客户端 |

## 2026-10-04 历史快照

验证日期：2026-10-04（Asia/Shanghai）。原始 plan 的例子已按真实 API 修正；本页区分自动化、真实服务端和未执行的图形客户端验收。

## 自动化结果

命令：

```bash
./gradlew test :core:build verifyArchitecture verifyCoverage --no-daemon
```

**BUILD SUCCESSFUL；28 tests，0 failure，0 error，0 skipped。**

| 项目 | 结果 | 证据 |
|---|---|---|
| API / shared 无 Bukkit 源码引用，context 不直接导入其他 context | 通过 | `verifyArchitecture`、[实际依赖树](evidence/pure-dependencies.log) |
| Money 精度、范围、溢出；Wallet 存取设置与身份 | 通过 | 9 项 domain 测试 |
| 事件顺序、退订、并发发布、订阅失败隔离 | 通过 | 4 项 EventBus 测试 |
| context 启动失败回滚、逆序停用 | 通过 | 2 项 ContextManager 测试 |
| 异步经济服务、提交后事件、并发存款、关闭超时 | 通过 | 3 项 ApplicationService 测试 |
| SQLite 重开持久化、流水失败回滚、两连接并发 | 通过 | 3 项 Repository 测试 |
| 命令、权限、默认用户菜单、语言切换、模块停用、非法配置保留 | 通过 | 5 项 MockBukkit 集成测试 |
| 菜单点击取物、shift-click、快捷栏交换和拖动保护 | 通过 | 同上 |
| 假实体数量上限、失败回滚、关闭和退出清理 | 通过 | 2 项 RenderService 测试（fake renderer） |
| 总体行覆盖率 | **83.93%**（350 / 417） | 聚合 JaCoCo |
| Economy domain 行覆盖率 / 分支覆盖率 | **100% / 100%** | Domain JaCoCo |
| fat jar 内含 contexts / Kotlin / SQLite / TabooLib 引导 | 通过 | jar 内容检查、真实加载 |
| 三个 shell 脚本语法 | 通过 | `bash -n scripts/*.sh` |

[构建日志](evidence/build.log) · [机器可读测试统计及 jar SHA-256](evidence/verification.json)

本次 MockBukkit 4.116.1（原声明 Paper build 111）在显式 Paper build 129 测试依赖上通过。测试夹具显式加载本项目 plugin.yml，并补充 MockBukkit 未自动执行的描述文件权限注册；没有跳过不支持的方法或将失败测试替换为空断言。

## 真实 Paper 26.2 build 129

已获用户授权在本机测试服接受 EULA。Java 25，`127.0.0.1:25565`，PacketEvents 2.14.0。测试服已验证正常启动及 `stop` 关闭。最后观测到本地玩家连接，因此交付时重新启动并保持运行，便于继续客户端验收。

- [x] 加载 Meowo，实际 context 为 `[economy, menu, render]`。
- [x] `/meowo help`、`info` 输出正常；正常状态事件订阅数为 2。
- [x] 真实玩家入服后自动创建零余额钱包，已用只读 SQL 确认。
- [x] 控制台对测试 UUID `00000000-0000-0000-0000-000000000001` 执行 set 0、give 100、take 20.50，查询为 **79.50**。
- [x] take 1000 被拒绝，提示余额不足。
- [x] locale 切为 en_US，reload 后提示和 info 变为英文。
- [x] 正常关闭服务器并重启，余额仍为 **79.50**。
- [x] 停用 economy/render 后仅剩 menu，订阅数为 1，eco 路由不可调用。
- [x] 再次启用并切回中文，恢复三个模块和 2 个订阅。
- [x] 最终 jar 再次真实启动、查询与正常关闭（见最终运行日志）。

[重启与模块切换日志](evidence/server-restart.log) · [最终 jar 运行日志](evidence/server-final.log)

第一次建服发现空的超平坦生成配置会导致 Paper 报错，已在 `scripts/server.properties` 补齐 layers/biome；后续启动未再出现。第一次启动时 Paper 自身的远程版本检查曾网络超时，Meowo 正常运行；后续重启日志没有 ERROR。第三方运行时会输出 Java Unsafe/native-access 及 Gradle 弃用警告，当前不影响测试或启动，不宣称日志完全无警告。

## 仍需图形客户端人工验收

以下不作“已通过”声明：

- [ ] 配置 Prism Launcher 的 Java 26.2 实例与已有正版账号，验证 `start-client.sh` 自动直连、`dev.sh` 双开。
- [ ] `/meowo menu`：实际客户端显示金币图标、余额和刷新后的内容。
- [ ] `/meowo render spawn 10`：实际客户端可见 10 个盔甲架，其他玩家不可见。
- [ ] `/meowo render clear`、传送、复活、模块停用后，客户端无残留实体。
- [ ] 与其他使用假实体的插件共同运行时检查实体 ID 分配冲突。

本次未操作图形客户端，也未取得启动器实例路径，故未生成游戏截图或验证自动直连脚本。最终日志中已观测到本地玩家入服，但尚未完成菜单与渲染交互验收。PacketEvents 模块真实加载已验证，但纯 RenderService 测试不能替代网络包编码及客户端可见性测试。曾检查可用协议测试库，其稳定版未提供 26.2 数据，未以不匹配版本的结果冒充客户端验收。

人工路径：启动测试服 → 26.2 客户端加入 → 给测试账号 OP → 按上列操作 → 保存截图 → 输入 `stop`。`/minecraft:list` 统计玩家而非实体，不能用作“没有生成服务端实体”的依据。

## 2026-10-05：移动退款、支付税与传送魔法特效

`./gradlew clean test :core:build verifyArchitecture verifyCoverage --no-daemon` 通过。共 92 项测试，0 failure / error / skipped；总行覆盖率 90.43%，economy domain 行覆盖率 94.74%。

新增验证涵盖支付本金加 1% 税、税收流水失败时双方钱包回滚、申请者税额加支付税的垫付预扣与结算、移动/跳跃取消后退回原付款人、旧库迁移与重启退款，以及旋转符咒几何、六芒星六个顶点、实际目的地群系颜色与法阵固定位置。已备份本地钱包及旧插件并更新测试服插件包，尚未重启正在运行的服务器。MockBukkit 对粒子参数和位置的验证不代表已完成客户端视觉验收。

[本次构建日志](evidence/teleport-magic-build.log) · [测试统计与包校验](evidence/teleport-magic-verification.json)

## 2026-10-08：飞行权限有两条线（撤销 0 / 恢复 1），中间是回复期

全量实测：**1076 项测试，0 failure / 0 error / 0 skipped**；总行覆盖率 **82.88%**，
economy domain **94.74%**；`verifyArchitecture` 与 `verifyCoverage` 通过；产物
`core/build/libs/Meowo-1.0.0.jar`。

- **撤除线 0、恢复线 1，中间是回复期。** 蓝量降到 0（含）才撤掉 `allowFlight`；
  回到 1.0 且**站在地上**才还回来。0～1 之间什么都不做：玩家就是普通玩家，
  飞不了、也不会因为蓝回升一点就立刻拿回权限。
- **这段间隔是摔伤生效的前提。** 只设一条线的话，蓝量回升会立刻把权限还回去，
  刚掉下来的人会在落地前被接住，本该落下的摔伤永远不会发生。间隔就是他"还在恢复、
  该摔还得摔"的时间。
- **撤销线在扣费两侧各查一次**：扣费前查，不从已经空了的蓝条里扣钱；扣费后查，
  抓住"这一 tick 正好把最后一点花光"。少查一侧都会漏（只查前侧：0.02 蓝能买到一 tick
  却不掉权限；只查后侧：空蓝还先被扣一次）。
- **摔落伤害仍不由本项目生成**：撤掉权限就撤掉了原版的 `mayfly` 豁免，服务端自己结算。
  `setFlyingFallDamage` 在 26.2 上无效这一点见上一节。
  （本节记录的是 2026-10-08 当时的验收；`/fly` 已整体移除。）
- 计费条件仍是 `Player#isFlying`：跳跃与坠落不计费，只有飞行中的 tick 收 0.02。

`FlyContextTest`（17 项）：空蓝撤权限且不扣费、**带内保留已持有的权限**、**带内不给回权限**
（0.01/0.5/0.99 逐个断言）、扣空那一 tick 撤权限、落地到恢复线才还回来、空中不恢复、
恢复后能再飞并重新计费、跳跃不计费、粒子只在真在飞时画、死亡/退出/关闭 context 都收回权限。

> **覆盖率从 84.78% 变成 82.88% 不是本轮造成的**：工作区里同时有人加了新 context
> `meowo-invsee`（`settings.gradle.kts` / `build.gradle.kts` 已接线，`InvseeContext` 145 行未覆盖），
> 它计入总体分母。fly 相关模块的覆盖率没有下降，门禁照常通过。

**未做真服与客户端验收，摔落伤害尤其需要真人验收。** MockBukkit 既没有原版的免伤逻辑、
也没有落地结算，"掉了多少血"无法在这里断言——测试钉的是**标志位与两条线**，
而那正是摔伤能否回来的原因。

## 2026-10-08（已被上一节取代）：飞行改成「只在飞的时候计费」

> 这一轮的摔落伤害做法（`Player#setFlyingFallDamage(TriState.TRUE)`）**在 26.2 上不生效**，
> 权限模型也被上一节取代；保留记录以对照。

## 2026-10-08（历史）：飞行改成「只有一个价钱」（每 tick 0.02）

> 这一轮的计费条件与续作都已被上面两节取代，保留记录以对照。

`GRADLE_USER_HOME="$PWD/.gradle-home" ./gradlew test :core:build verifyArchitecture verifyCoverage --offline --no-daemon --rerun-tasks` 全量通过：共 **1063** 项测试，0 failure / 0 error / **0 skipped**；总行覆盖率 **84.19%**，economy domain 行覆盖率 **94.74%**；`verifyArchitecture` 通过，产物 `core/build/libs/Meowo-1.0.0.jar`（约 3.0 MB）。

**一条与本次改动无关的既有不稳定用例**：`meowo-agents` 的 `ProactiveLaneTest.the greeting opens again once the cooldown has passed` 在**并行全量**运行时失败（三次全量运行三次失败，均为同一断言），单独运行该模块 420 项全绿。该 context 对 fly 模块没有任何依赖，断言内容与飞行无关。上面的 1063 是把该模块单独跑通过（420）+ 其余模块全量跑通过（637）+ `shared`（6）相加得到的；**这条 flake 未修，留给 agents 一侧单独处理**。

改的是计价模型，不是粒子：

- **删掉起跳费 1.0。** 旧模型对**每一次**离地收 1.0，于是「落地再起飞」被反复计费。现在唯一的价钱是每 tick 0.02。
- **没蓝 = 飞不起来，而不是关飞行。** 空中扣不动就摘下 `allowFlight` 让玩家掉下去，飞名单和命令状态不变，落地恢复。
- **只有真正在空中才画粒子。**

新增 `FlyContextTest`（11 项）。

> 本节是 2026-10-08 那一轮的历史记录，随 `/fly` 一起作废：`FlyContextTest` 与它那份
> `evidence/fly-mana-hysteresis-verification.json` 都已随 `meowo-fly` 模块删除。**当前基线见
> [minimax/README](minimax/README.md#当前基线)**。
