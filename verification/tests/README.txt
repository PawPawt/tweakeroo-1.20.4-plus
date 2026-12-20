本地复核使用 Windows、JDK 21、Python 3 与现有 1.20.4 Fabric 客户端。测试代码专供隔离环境，不要放入常用 mods 目录。
audit/audit.py 支持 --old、--target、--candidate、--malilib、--out 指定四个输入文件与输出目录。
smoke/run.py <jar> --minimal 对应最小前置。--config 指定设置副本，--menu 加载模组菜单，--extra 可多次附带本机模组。testclient/run.py <jar> --world --menu 可进入独立世界。通过 --mc、--instance、--jdk 指定本机路径，实例需有启动过的 Fabric 版本、依赖、映射缓存和资源。
Applied.java 接受模组 JAR 和 smoke 运行目录两个参数。用包含 ASM tree 和 Gson 的开发类路径编译运行，以检查导出的游戏字节码。
verify_config.py 接受原始配置副本及运行目录。复核重启时将首次运行目录写在同级 pass-mix.txt，并追加 --restart。
result.json 中 final.jar 是实测移植版的临时文件名，按 SHA-256 对照交付物。minimal 为最小前置，mix 为混装加旧配置，restart 为新进程重读，world 为混装单人世界。仅含测试输出摘录。