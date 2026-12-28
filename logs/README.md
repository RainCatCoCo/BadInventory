# Run logs

只在本地保留，日志文件被 `.gitignore` 忽略（本说明除外）。

| 目录 | 来源 |
|---|---|
| `logs/neoforge/` | `:neoforge:runClient` 的真实/兼容性运行输出（含不同版本与测试开关） |
| `logs/fabric/` | `:fabric:runClient` 的运行输出 |
| `logs/build/` | Gradle `build` 输出 |
| `logs/compile/` | `compileJava`/编译检查输出 |
| `logs/archive/` | `archiveRelease` 归档输出 |

每次运行结束后把捕获的日志交给收集脚本，而不是长期留在仓库根目录或 `temp/`：

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools\collect-log.ps1 -Source neoforge -Path temp\my-run.log
```

脚本会把文件移入对应来源目录，文件名加 `yyyyMMdd-HHmmss-` 前缀以免覆盖同名日志，保留原
修改时间；每个来源目录只保留修改时间最新的 **10** 个 `.log`，其余自动删除。`temp/` 和根目录
中只是临时抓取、不是运行/构建输出的 scratch 日志不属于这里（例如资源下载、javap 导出）。
Minecraft 自己在 `neoforge/run/logs`、`fabric/runs/client/logs` 生成的游戏原始日志仍由游戏
轮转；交给本脚本的是命令运行捕获的完整输出。
