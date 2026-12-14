# 易调试（YiTiaoShi）v1.2.2

[![GitHub](https://img.shields.io/badge/GitHub-XG--China%2Fyitiaoshi-blue)](https://github.com/XG-China/yitiaoshi)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)

下载：[GitHub Releases](https://github.com/XG-China/yitiaoshi/releases)

对标海康「易调试」思路的 Android 局域网设备调试工具。面向工程商和施工人员，覆盖从**发现设备 → 激活 → 改 IP → 预览**的完整调试链路。

> 目录名是「易调试」，包名 `com.yitiaoshi.app` 是占位，正式发版前换成自己的域名。
>
> v1.2.1 起更换了正式签名证书；从 v1.2.0 升级需先卸载旧版。

## 界面预览

| 设备列表 | 批量改 IP | 设备详情 |
| --- | --- | --- |
| ![设备列表](docs/screenshots/01-device-list.png) | ![批量改 IP](docs/screenshots/08-batch-ip.png) | ![设备详情](docs/screenshots/10-tapo-detail.png) |

更多截图见 [docs/screenshots](docs/screenshots/)。

每次版本新增功能截图见 [docs/updates](docs/updates/)，v1.2：[docs/updates/v1.2.md](docs/updates/v1.2.md)。

## v1.2 功能

**发现**

- ONVIF WS-Discovery、海康 SADP、大华 DHIP、VIGI ODP 四种协议并行扫描
- 未激活、未开 ONVIF、Web 关闭的设备都能发现；VIGI 开启 OpenAPI 后即使 ONVIF 关闭也能通过 ODP 发现
- 跨网段搜索：单播 WS-Discovery + SADP 单播 + TCP 端口探测 + HTTP 指纹，可选 ONVIF 账号补全；支持一次填写多个 CIDR / IP 范围，合计最多 4096 个地址
- IP 扫描：进入页面不自动扫描，默认带出手机当前网段 x.y.z.1–x.y.z.255，也可手动填写跨网段/大范围；在线总数、按 /24 图形网格（1–255）、开放端口查看、一键加入设备列表
- 其他局域网设备：扫描时用 ICMP 发现手机、路由器、打印机、电脑等，按开放端口推断类型；通过反向 DNS、SSDP/UPnP 和网页标题补充名称、型号、厂商，普通设备只读查看详情，不参与改 IP / 批量操作
- 搜索、按收藏过滤、备注显示；设备列表按 IP 数值升序排列，输入 IP 自动定位匹配项

**激活**

- 单台海康设备 SADP 激活
- 批量激活：多选设备、统一初始密码、逐台结果、可停止

**改 IP**

- 单台：海康走 SADP，其他品牌走 ONVIF `SetNetworkInterfaces`
- 批量：顺序分配 / 保持主机位两种规划，支持 DHCP、网关、IP 冲突检测、逐台使用已保存密码
- 下发时逐台串行、显示进度、失败不影响后续设备

**批量维护**

- 批量校时：多选 ONVIF 设备，统一校准为手机当前时间
- 批量重启：逐台下发 ONVIF 重启指令，设备会短暂离线

**预览与调试**

- ONVIF 取码流地址，media3 硬解 RTSP
- 主/子码流切换（多 Profile 选择）
- 云台自动识别：`GetServices` + `GetNodes` 判断是否支持 PTZ、变倍，支持连续移动、预置位调用
- ONVIF 不可用时自动回退 **VIGI OpenAPI**（端口 20443）识别云台、预置位
- PTZ 云台上/下/左/右/变倍（长按持续，松开停止）
- 抓图：ONVIF Snapshot，保存后可直接分享/存相册
- 设备信息刷新、Web 管理入口
- 设备详情补全：ONVIF 分辨率 / 编码 / 帧率 / 码率，海康 SD 卡容量与状态
- 网络测试：TCP 延迟（最小 / 平均 / 最大）与丢包率
- 单地址 Ping：设置 → 网络工具 → Ping 测试，支持 IPv4 / IPv6 / 域名，连续 Ping，系统 ping 风格输出，显示解析地址、丢包率和每次延迟
- Ping 网段扫描：与 IP 扫描同款页面，起止 IP、在线总数、按 /24 网格，在线格子直接显示延迟；适合发现没有开放 TCP 端口的手机、路由器等，单次最多 4096 个地址
- 一键复制 RTSP 地址（预览页和设备详情页）
- 关于页本机诊断：IPv4 / IPv6 地址、掩码、网关、DNS，Wi-Fi 名称与信号
- TP-LINK（Tapo / VIGI）：ONVIF 2020/80 端口、`/stream1` `/stream2` 码流路径、HTTPS 指纹识别

**工程数据**

- 设备备注、收藏、搜索
- 凭据加密保存（Android Keystore + AES/GCM），支持按 MAC/IP 双键命中
- 设备清单导出 CSV（UTF-8 BOM，Excel 直接打开）
- 设置页：默认账号、清除本地数据、版本与隐私说明

## 工程结构

```
app/                       Android 应用（Compose + Material3 + media3）
  data/                    加密存储、凭据、备注、收藏
  ui/                      列表 / 详情 / 预览 / 设置 / 弹窗 / ViewModel
  net/                     Wi-Fi 组播锁
core/                      纯 JVM 协议库（可脱离 Android 单测）
  discover/                WS-Discovery、SADP、DHIP、跨网段单播、聚合扫描
  onvif/                   SOAP 客户端、响应解析、抓图下载
  hik/                     SADP 报文构造与下发
  batch/                   批量改 IP 地址规划
  net/                     UDP 探针、网卡枚举、HTTP Digest
  model/                   统一 Device 模型
  rtsp/                    RTSP 地址与凭据拼接
docs/protocols.md          三种发现协议、认证、跨网段的报文细节
```

协议层独立成纯 JVM 模块：所有报文解析都能在电脑上跑单测，以后做桌面端或服务端可直接复用。

## 构建

环境：JDK 17、Android SDK Platform 37.2、Build-Tools 37.0.0、Gradle 9.9.3。

当前工具链：AGP 9.5.3、Kotlin 2.2.10（AGP 内置）、Compose BOM 2026.12.00、compileSdk 37.2、targetSdk 37。

```bash
./gradlew :core:test            # 协议与规划单测
./gradlew :app:assembleDebug    # 调试包
./gradlew :app:assembleRelease  # 正式包（R8 + 资源压缩）
./gradlew :app:lintDebug
```

产物：

- Debug：`app/build/outputs/apk/debug/app-debug.apk`
- Release：`app/build/outputs/apk/release/app-release.apk`

> 工程路径含中文时，Windows 上 AGP 会拒绝构建、Gradle 测试 worker 会报 `ClassNotFoundException`。
> 项目已配置 `android.overridePathCheck=true`，并把构建产物重定向到 `%TEMP%\yitiaoshi-build\<模块名>`。
> 实际 APK 路径是 `%TEMP%\yitiaoshi-build\app\outputs\apk\...`。换到纯英文目录后可删掉根 `build.gradle.kts` 里的重定向逻辑。

### 正式签名

1. 生成 keystore：

```bash
keytool -genkeypair -v -keystore yitiaoshi-release.jks -alias yitiaoshi \
  -keyalg RSA -keysize 2048 -validity 10000
```

2. 复制 `keystore.properties.example` 为 `keystore.properties`，填入路径和密码
3. 重新执行 `./gradlew :app:assembleRelease`

没有 `keystore.properties` 时，release 包会回退用 debug 签名，方便本地安装验证，**不能上架**。

## 持续集成

GitHub Actions 已启用：[`.github/workflows/android.yml`](.github/workflows/android.yml)。

- push 到 `main` / `master` 或提交 PR 时触发
- 支持 Actions 页面手动触发（`workflow_dispatch`）
- 运行 `:core:test`、`:app:assembleDebug`、`:app:lintDebug`
- 上传 Debug APK 作为 artifact

模板备份在 [docs/ci/android-workflow.yml](docs/ci/android-workflow.yml)。

## 使用流程

1. 手机连接设备所在 Wi-Fi，关闭 VPN/代理
2. 点「搜索设备」，3 秒左右出结果
3. 设备卡片可收藏、加备注；顶部支持按 IP/型号/备注搜索
4. 详情页：预览、改网络、激活、刷新信息、Web 管理
5. 右上角「清单」进入多选 → 批量改 IP / 批量激活
6. 右上角「路由器」进入跨网段搜索
7. 右上角「齿轮」进入设置：默认账号、导出 CSV、清除数据

### 跨网段搜索

支持 `192.168.0.0/24`、`192.168.0.10-60`、单个 IP，上限 4096 个地址；弹窗会自动带出手机当前 /24 网段，也可以一键填入。扫描流程：单播 WS-Discovery → SADP 单播（`inquiry` + `inquiry_v32`）→ VIGI ODP 单播 → TCP 端口探测（80/443/554/2020/8000/8080/20443/37777）→ HTTP(S) 指纹 → 可选 ONVIF 补全。

前提是手机到目标网段有**三层路由**；组播/广播不跨路由，否则任何协议都到不了。

### 批量改 IP

- **顺序分配**：起始 IP 递增
- **保持主机位**：填新网段，保留原主机位
- 自动校验网段边界、网络/广播地址、目标 IP 重复、与其他在线设备冲突
- 逐台下发，间隔 150ms，单次上限 100 台
- SADP 只认一组密码：可以填统一密码，也可以勾选「逐台使用已保存密码」，密码不同的设备按各自保存的凭据下发
- 有设备未保存密码时会直接提示，不会下发一半

### TP-LINK 摄像头（Tapo / VIGI）

- **发现**：开启 ONVIF 后可通过 WS-Discovery 发现；关闭 ONVIF 时用首页右上角「＋」手动添加，按 IP 探测 80/443/554/2020 等端口
- **ONVIF 端口**：Tapo 为 2020，VIGI 为 80（旧固件 2020）
- **RTSP**：端口 554，主码流 `/stream1`，子码流 `/stream2`
- **识别**：读取 HTTPS 443 的响应头和证书 CN，厂商标记为 TP-LINK

Tapo 准备步骤：

1. Tapo App → 摄像头 → 设置 → 高级设置 → 摄像头账户，创建账号
2. 打开 ONVIF（部分固件在高级设置里单独开关）
3. 本工具搜索或手动添加，用摄像头账户登录

VIGI 准备步骤：

1. Web 管理 → 设置 → 网络设置 → 高级 → 开启 ONVIF（默认端口 80）
2. 确认 RTSP 端口为 554
3. 可选：Web → 设置 → 网络设置 → OpenAPI，开启 OpenAPI（默认端口 20443）。ONVIF 不可用时，本工具会自动用 OpenAPI 识别云台和预置位

> TP-LINK 一般不允许通过 ONVIF 修改网络参数，改 IP 请用官方 App/Web。Tapo 和 VIGI 的本地 API / OpenAPI 都没有改 IP 接口，详见 [docs/tp-link-api.md](docs/tp-link-api.md)。
>
> 如果设备完全关闭了 ONVIF 和组播，用首页「＋」手动添加并选「TP-LINK」，会按 `/stream1` 直接预览；也可以在跨网段搜索里填手机所在网段做一次端口扫描。
>
> VIGI 关闭 ONVIF 时，局域网自动发现会尝试 **ODP**（UDP 23001/5001）。只要 OpenAPI 开着，即使 ONVIF 关闭也能发现设备，填入账号后云台和预置位仍可正常识别。如果固件不响应 ODP，用「＋」或跨网段搜索添加。

### 云台（PTZ）

- 通过 ONVIF `GetServices` / `GetCapabilities` 找到 PTZ 服务地址，再 `GetNodes` 读取支持的空间
- 设备列表显示「云台」标签，详情页显示「支持 / 支持（含变倍）/ 未检测到」
- 预览页长按方向键持续移动，松手发 `Stop`；只有支持变倍才显示 ＋/－
- 有预置位时在左下角列出，点击直接调用
- Tapo C200/C210/C225、VIGI PTZ 机型都走 ONVIF，不依赖厂商私有协议
- 如果 VIGI 关闭了 ONVIF，只要在 Web 里开启 OpenAPI（20443），仍能识别云台、调预置位

## 性能与稳定性

- **主线程零网络**：扫描、ONVIF、SADP、抓图、导出全部在 `Dispatchers.IO`；Debug 包启用 StrictMode，主线程有网络调用会打日志
- **结果批量刷新**：扫描线程只往队列塞，UI 每 200ms 合并一次
- **合并 O(n+m)**：按 IP/MAC 建索引
- **线程与超时可控**：TCP 探测 32 线程/300ms，HTTP 指纹 800ms，跨网段总时长 180s
- **网卡过滤**：跳过 rmnet / tun / ppp / 隧道等无效网卡
- **随时可停**：跨网段扫描、批量下发都能立即停止
- **异常兜底**：扫描异常也会复位状态，不会卡在「扫描中」

参考耗时：/24 网段约 5-10 秒；单个地址约 0.5 秒。

## 数据与隐私

- 所有数据只保存在本机，不上传服务器
- 设备密码使用 Android Keystore AES/GCM 加密，卸载或清除数据后失效
- 已关闭系统备份，避免密文恢复到新设备后无法解密
- 不收集设备信息、不联网上报

## 已知限制

| 限制 | 说明 |
| --- | --- |
| H.265 预览 | media3 RTSP 对 H.265 支持有限，黑屏时请在设备端切 H.264 |
| SADP 密码加密 | 部分新固件要求 RSA 加密 Password 字段，当前按公开实现发明文 |
| SADP 跨网段 | 部分固件不响应单播 Probe，会回退到 WS-Discovery / 端口探测 |
| 大华激活 | DHIP 初始化需要专有会话，v1.0 未实现 |
| 批量操作 | 仅支持已获取 MAC 的海康设备，且统一密码 |
| TP-LINK 改 IP | 本地 API / OpenAPI 均无网络配置接口，需官方 App/Web 或 DHCP 保留 |
| VIGI ODP | 文档没有请求示例，当前按多种字节序/校验组合试发，部分固件可能不响应 |
| TP-LINK 抓图 | 部分 Tapo 固件不返回 Snapshot URI |
| VIGI 抓图 | OpenAPI 没有 snapshot 接口，ONVIF 关闭时无法抓图 |
| 远程访问 | 未内置 P2P / 端口映射，需要现场网络配合 |
| 固件升级 | 未内置，涉及厂商固件校验和断电风险 |
| 多网卡 | 自动选择与设备同网段的网卡，暂不支持手动指定 |

## 版本路线

- **v1.1**：大华 DHIP 初始化与批量改 IP、按设备密码表批量、配置模板
- **v1.2**：海康 ISAPI（事件、OSD、时间同步）、抓图/录像回放
- **v1.3**：工程档案（项目/点位）、设备二维码、报告导出
- **v2.0**：远程访问（P2P/中转）、固件升级

## 协议参考

见 [docs/protocols.md](docs/protocols.md)，包含：

- ONVIF WS-Discovery 与 SOAP 认证
- 海康 SADP 发现、改 IP、激活、跨网段单播
- 大华 DHIP 32 字节头 + JSON
- 跨网段探测与批量下发注意事项

## 免责声明

仅用于调试你拥有或获得授权的设备。SADP / DHIP 是厂商私有协议，固件升级可能导致行为变化。批量改 IP 前请确认地址规划，避免现场失联。

## License

[MIT](LICENSE) © 2026 XG-China

界面截图见 [docs/screenshots](docs/screenshots/)。
