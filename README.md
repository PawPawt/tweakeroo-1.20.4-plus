# tweakeroo 1.20.4 plus

把 Tweakeroo 1.21.4 的 **0.23.6** 功能移植到 **Minecraft Java 1.20.4 · Fabric**。这是基于上游源码的非官方客户端版本，支持读取 Tweakeroo 0.19.4 的旧配置。

**[下载 1.20.4 版 JAR](https://raw.githubusercontent.com/PawPawt/tweakeroo-1.20.4-plus/main/downloads/tweakeroo-fabric-1.20.4-0.23.6.jar)** · [下载前置 MaLiLib](https://www.curseforge.com/minecraft/mc-mods/malilib) · [逐项功能对照](verification/static/01-逐项配置.csv) · [游戏实测记录](verification/TEST-REPORT.txt)

| 项目 | 版本或要求 |
| --- | --- |
| Minecraft | Java 版 1.20.4，Fabric 客户端 |
| 模组版本 | `0.23.6-backport.1`，模组 ID 为 `tweakeroo` |
| MaLiLib | 选用 **1.20.4 对应的 0.18.3** |
| 运行环境 | Java 17 或以上，Fabric Loader 0.15.1 或以上。实测使用 Java 21 和 Loader 0.20.1 |
| 文件校验 | [SHA-256](downloads/SHA256SUMS) |

## 安装与保留旧设置

1. 退出游戏。把原来的 Tweakeroo JAR 移到 `mods` 文件夹外备份，保留现有的 `config/tweakeroo.json`。
2. 将[主模组](downloads/)放入该实例的 `mods`。已有 MaLiLib 0.18.3 时无需再装一份。请勿混用 1.21.4 的前置或同时加载两个 Tweakeroo。
3. 启动游戏，使用原来的配置快捷键打开菜单。默认组合键是 **X + C**。

首次保存旧配置前，模组会在同目录生成 `tweakeroo.json.before-0.23.6-时间.bak`。旧版精准放置协议沿用 v2，两个自由相机开关会迁移为带快捷键的格式。

若要回退，退出游戏并另存当前配置，换回旧 JAR，再把首次备份复制为 `config/tweakeroo.json`。

## 新增功能与验证

- **建造**　区域选择、黑白名单、选择性方块渲染与轮廓、脚手架式延伸放置、破坏后原位补放。
- **移动和视角**　自动切换鞘翅、落地恢复原胸甲、自由相机预设和 `#fc` 指令、天空雾色匹配。
- **交互**　收纳袋内容预览、单独调整实体触及距离、工具和武器选择策略。

| 检查 | 结果 |
| --- | --- |
| [与 1.21.4 目标版的静态对照](verification/static/静态核对.md) | 335 个目标配置字段均有对应声明和读取位置 |
| [旧配置迁移](verification/client/mix/config-check.csv)及[跨进程重启](verification/client/restart/config-check.csv) | 394 条记录在两轮共六个节点保持一致 |
| [混装注入检查](verification/client/mix/applied.tsv) | 169 个注入处理方法均找到调用位置 |
| [单人世界测试](verification/client/world/result.json) | 17 组行为检查通过，覆盖方块交互、轮廓绘制、相机预设和装备切换等 |

仅使用主模组和 MaLiLib 的最小组合已完成启动验证。另测过 Fabric API 0.97.3+1.20.4、Mod Menu 9.2.0、Carpet 1.4.128、Litematica 0.17.4、MiniHUD 0.30.2 和 Item Scroller 0.22.0 同时加载。

配置对照不代表所有玩法都已逐场景验证。多人服务器的 Carpet 精准放置、Servux 同步和不同光影组合尚未全面测试。项目不添加 1.21 的原版物品或附魔。

## 从源码构建

准备 JDK 21 和 Python 3。将 MaLiLib 0.18.3、Mod Menu 9.2.0、Fabric API 0.97.3+1.20.4 的 JAR 放在同一个目录。以下示例将该目录命名为 `deps`，在项目根目录执行。

```powershell
python .\prepare-libs.py .\deps
.\gradlew.bat build
```

Linux 和 macOS 可用 `python3 prepare-libs.py ./deps` 和 `./gradlew build`。首次构建需要联网下载 Gradle、Fabric、Minecraft 和 Maven 依赖。编译目标为 Java 17，输出在 `build/libs`。运行时选用文件名不含 `sources` 的 JAR。

公开下载文件沿用简短文件名，内部版本号和构建产物带 `-backport.1`。测试记录中的 `final.jar` 是同一文件的临时名称，可按 SHA-256 核对。

## 来源和许可证

原作者为 masa，感谢 Sakura Ryoko 及其他上游贡献者。移植基于 [Tweakeroo 1.21.4](https://github.com/sakura-ryoko/tweakeroo/tree/2c041ec4497b8b5e83e23a6ff83d4370199ec596)、[Tweakeroo 1.20.4](https://github.com/sakura-ryoko/tweakeroo/tree/8c7b342a654df32032fad51b779d6c25a30e2978) 和 [MaLiLib 辅助代码](https://github.com/sakura-ryoko/malilib/tree/aa2aceafbb50572035c3635e7b6d0c54d9d6b7c1)。

本移植版按 [GNU LGPL v3](LICENSE.txt) 分发。另见 [GNU GPL v3 全文](COPYING) 和 [移植修改说明](src/main/resources/NOTICE-backport.txt)。有关本移植版的问题请提交到[本仓库 Issues](https://github.com/PawPawt/tweakeroo-1.20.4-plus/issues)。

