# Changelog

## v1.2.0 (2026-12-07)

### 新增

- IP 扫描：进入页面不自动扫描，默认带出当前网段 x.y.z.1–x.y.z.255，点「开始扫描」才执行
- 可手动填写跨网段/大范围地址，单次最多 16,777,216 个；超过 4096 个先确认，扫描中可随时停止
- 扫描状态用位图记录，支持 /16、/8 等大范围；图形网格按 /24 分段，包含 .255
- 在线总数、在线 / 空闲 / 未扫描配色，点击在线格子查看开放端口和耗时，可一键加入设备列表
- 设备详情补全：ONVIF 码流（分辨率 / 编码 / 帧率 / 码率）、海康 SD 卡容量与状态
- 网络测试：TCP 延迟（最小 / 平均 / 最大）与丢包率
- 预览页和设备详情页支持一键复制 RTSP 地址
- 关于页本机诊断：IPv4 / IPv6 分开显示地址、掩码、网关、DNS，并显示 Wi-Fi 名称和信号
- 多选支持批量校时、批量重启（ONVIF，使用已保存密码）
- 设备列表按 IPv4 数值升序排列（.2 在 .10 前），搜索 IP 自动定位；筛选结果缓存，减少重复排序
- 扫描时用系统 ICMP ping 发现局域网其他设备（手机 / 路由器 / 打印机 / 电脑等），按端口推断类型；通过反向 DNS、SSDP/UPnP 和网页标题补充名称、型号、厂商，普通设备只读并可查看详情；手机通常不公开型号，路由器不发布 PTR 时无法读取其 DHCP 客户端列表
- 任意地址 Ping：支持 IPv4 / IPv6 / 域名，ICMP 优先、TCP 兜底，显示丢包率和每次延迟
- Ping 网段扫描：与 IP 扫描同款页面，起止 IP、在线总数、按 /24 网格，适合发现没有开放 TCP 端口的手机 / 路由器等，单次最多 4096 个地址

## v1.1.0 (2026-12-06)

### 新增

- ONVIF / 海康 SADP / 大华 DHIP / VIGI ODP 四种协议并行设备发现
- 跨网段搜索：单播 WS-Discovery、SADP 单播（inquiry / inquiry_v32）、VIGI ODP 单播、TCP 端口探测、HTTP(S) 指纹、可选 ONVIF 补全
- 跨网段弹窗自动带出手机当前网段，支持一键填入
- 海康单台激活、批量激活
- 单台改 IP：海康 SADP / 其他品牌 ONVIF
- 批量改 IP：顺序分配、保持主机位、DHCP、IP 冲突检测、逐台进度与结果、逐台使用已保存密码
- TP-LINK Tapo / VIGI 适配：ONVIF 2020/80 端口、HTTPS 指纹、`/stream1` `/stream2`
- 手动添加设备：按 IP 探测 80/443/554/2020/20443 等端口，支持关闭组播的摄像头
- RTSP 实时预览、主/子码流切换
- ONVIF PTZ 能力自动检测（GetServices/GetNodes）、方向控制、变倍、预置位调用
- VIGI OpenAPI 客户端：doAuth（SHA-256/MD5）、设备信息、getPTZCapability、cruiseMove/stopMove、预置位；ONVIF 不可用时自动回退
- VIGI ODP 发现：UDP 23001/5001 广播与单播，ONVIF 关闭时也能发现 VIGI
- ONVIF 抓图与系统分享
- 设备备注、收藏、搜索
- 凭据加密持久化（Android Keystore + AES/GCM）
- 设备清单 CSV 导出
- 设置页：默认账号、清除数据、版本与隐私说明

### 工程

- 工具链升级：Gradle 9.9.3、AGP 9.5.3（内置 Kotlin）、Kotlin 2.2.10、Compose BOM 2026.12.00
- compileSdk / targetSdk 37.2 / 37，build-tools 37.0.0
- 依赖升级：core-ktx 1.19.1、lifecycle 2.11.1、activity 1.13.0、navigation 2.10.2、media3 1.11.1、coroutines 1.11.0、Gson 2.15.0
- 移除 kotlin-android 插件，改用 AGP 9 内置 Kotlin
- `core` 纯 JVM 协议库，55 个单元测试
- 主线程零网络、200ms 批量刷新、O(n+m) 设备合并
- 网卡过滤、扫描/下发可随时取消、异常兜底复位
- Release 开启 R8 与资源压缩
- 自适应图标、关闭系统备份
- GitHub Actions：单测 + Debug 构建 + Lint + APK artifact，支持手动触发（模板备份在 `docs/ci/`）

### 已知问题

- H.265 RTSP 预览支持有限，建议设备端使用 H.264
- 部分海康固件 SADP Password 需要 RSA 加密，当前发明文
- 大华设备初始化（激活）未实现
- 远程访问、固件升级未包含在本版本
- TP-LINK 本地 API / OpenAPI 均无改 IP 接口，仍需官方 App/Web
- 尚未在真实设备上完成全量回归（构建与协议解析已验证）

## v1.0.0 (2026-11-28)

首个公开版本：三协议发现、单台/批量激活、单台/批量改 IP、RTSP 预览、设备备注/收藏、加密凭据、CSV 导出。
