# 第三方开源组件说明（Third-Party Notices）

本项目在判题基础设施层集成了以下第三方开源组件，特此如实声明其版本、许可证及使用方式。

## Judge0

- **组件名称**：Judge0
- **使用版本**：`1.13.1`（官方镜像 `judge0/judge0:1.13.1`）
- **上游仓库**：https://github.com/judge0/judge0
- **开源许可证**：GNU General Public License v3.0（**GPL-3.0**）
- **使用方式**：
  1. **独立容器部署**：通过 [`deploy/judge0/docker-compose.yml`](deploy/judge0/docker-compose.yml) 作为独立服务栈部署（`server` + `workers` + 独立 `postgres:16.2` + `redis:7.2.4`），业务后端仅通过内部 Docker 网络（`judge0-link`）以 HTTP JSON API 调用判题接口，不与 Judge0 共享进程、数据库或 Redis。
  2. **源码未改**：未 fork、未修改、未重新分发 Judge0 核心判题源码。
  3. **部署配置挂载**：为适配 cgroup v2 主机下的 `rlimit`（`RLIMIT_AS`）限制模式，仅将 [`deploy/judge0/seeds.rb`](deploy/judge0/seeds.rb) 以只读卷方式挂载到 `/api/db/seeds.rb`，用于收紧 JVM 编译/运行期虚拟内存预留（`-Xmx128m`、`-Xss1m` / 运行时 `-Xss4m`、`-XX:CompressedClassSpaceSize=64m`、`-XX:MaxMetaspaceSize=128m`、`-XX:ReservedCodeCacheSize=32m`、`-XX:CICompilerCount=2`）及 Node.js 老生代上限（`--max-old-space-size=128`）；其余配置项均通过部署环境变量与 `judge0.conf` 注入。
