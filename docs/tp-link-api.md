# TP-LINK 摄像头 API 调研（2026-11）

结论先说：**Tapo 和 VIGI 的本地/OpenAPI 都没有「修改 IP」接口**。改 IP 只能走官方 App/Web，或者在路由器上做 DHCP 地址保留。

## 1. VIGI 官方 OpenAPI（V1.3）

来源：TP-LINK《VIGI IPC Open API Document V1.3》（2026-07）。

- 传输：HTTPS，默认端口 **20443**
- 前提：Web → 设置 → 网络设置 → OpenAPI，开启开关
- 认证：`doAuth` 两次握手，SHA-256 计算 response，拿到 `stok`
- 请求：`POST https://<ip>:20443/stok=<stok>`，JSON `{method, params}`
- 每个控制请求单独建连接

### PTZ 接口（4.9 节）

| method | 作用 | 参数 |
| --- | --- | --- |
| `getPTZCapability` | 读取最大速度 | 无 |
| `cruiseMove` | 连续移动 | `coord`: x/y/-x/-y，支持变倍时含 z/-z；`coord_speed` 可选 |
| `stopMove` | 停止 | 无 |
| `motorMove` | 绝对位置 | `x_coord` / `y_coord` / `z_coord`，范围 [-1,1] |
| `getPresetPoint` | 读预置位 | 无 |
| `setPresetPoint` | 存预置位 | `id`(1-8)、`name` |
| `gotoPresetPoint` | 调预置位 | `id` |
| `removePresetPoint` | 删预置位 | `id` 数组 |

### 网络配置

文档中**没有** `setNetwork` / `setIp` / `IPv4` / `DHCP` 相关接口。OpenAPI 不能改 IP、掩码、网关。

## 2. Tapo 本地 API

社区实现参考：`pytapo`（JurajNyiri/pytapo），登录用摄像头账户（Tapo App → 高级设置 → 摄像头账户）。

PTZ 相关：

- `getMotorCapability`
- `moveMotor(x, y)`
- `moveMotorStep(angle)` / `moveMotorClockWise` / `moveMotorVertical` 等
- `cruise` / `cruiseStop`
- `getPresets` / `setPreset`

网络相关只有：

- `getDeviceIpAddress`（读 WAN 信息）
- `get_connection_type`

**没有设置 IP 的方法**。社区也确认 C200 只能 DHCP，靠路由器地址保留固定 IP。

## 3. ONVIF

Tapo 官方 FAQ 明确：开启 ONVIF 后，第三方客户端可通过 ONVIF 做 PTZ 控制（C200/C210/C225 已在社区验证）。VIGI 同样支持 ONVIF PTZ。

本工具的做法：

1. `GetServices` 找 `ver20/ptz` 服务地址；失败则 `GetCapabilities` 里的 `PTZ/XAddr`
2. 对 PTZ 地址调 `GetNodes`，从 `SupportedPTZSpaces` 判断：
   - 连续移动（Velocity）
   - 相对移动（Translation）
   - 绝对移动（Position）
   - 变倍（Zoom）
   - Home 支持
3. `ContinuousMove` / `Stop` 控制方向，`GetPresets` / `GotoPreset` 控制预置位
4. 云台请求走 PTZ 服务地址，不走设备服务地址

## 4. 本工具的实现

- 发现阶段：TCP 端口探测包含 20443；端口开放时对 VIGI 设备尝试 `doAuth`，成功后补全型号、MAC、固件，并调用 `getPTZCapability` 标记云台能力
- ODP 发现：UDP 23001/5001 广播，按文档 16 字节头构造请求；同时尝试大端/小端和 magic/CRC32 组合，解析回复里的 `device_model`、`mac`、`openapi_port`
- 预览阶段：先查 ONVIF PTZ；不支持时回退 VIGI OpenAPI（当厂商是 TP-LINK 或端口 20443 已确认开放）
- 云台控制：VIGI 用 `cruiseMove` / `stopMove`，预置位用 `getPresetPoint` / `gotoPresetPoint`
- 账户：VIGI 用 Web 登录的 admin 账号密码；Tapo 用摄像头账户
- 授权范围：所有请求只发往设备局域网地址，证书校验用 trust-all（设备均为自签证书）
- 改 IP：仍然没有接口，未实现

代码：`core/vigi/VigiOpenApiClient.kt`、`core/vigi/VigiParser.kt`

## 5. 对本工具的影响

- 云台识别与控制：ONVIF 优先，VIGI OpenAPI 兜底；能力检测后再显示方向键和变倍键
- 改 IP：TP-LINK 没有可用 API，保留官方 App/Web 的方式；VIGI Web 支持静态 IP，Tapo 建议 DHCP 保留
- 抓图：Tapo 部分固件不返回 Snapshot URI，会明确报错
