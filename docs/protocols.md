# 协议笔记

三种发现协议互不依赖，同时发包能覆盖「开了 ONVIF」「只开 SADP」「只开 DHIP」三类现场。

---

## 1. ONVIF WS-Discovery

- 组播地址：`239.255.255.250`
- 端口：`3702/UDP`
- 回复是单播，回到源端口

请求（节选）：

```xml
<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
            xmlns:a="http://schemas.xmlsoap.org/ws/2004/08/addressing">
  <s:Header>
    <a:Action>http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</a:Action>
    <a:MessageID>urn:uuid:...</a:MessageID>
    <a:To>urn:schemas-xmlsoap-org:ws:2005:04:discovery</a:To>
  </s:Header>
  <s:Body>
    <Probe xmlns="http://schemas.xmlsoap.org/ws/2005/04/discovery">
      <d:Types xmlns:dn="http://www.onvif.org/ver10/network/wsdl">dn:NetworkVideoTransmitter</d:Types>
    </Probe>
  </s:Body>
</s:Envelope>
```

回复关键字段：

| 字段 | 用途 |
| --- | --- |
| `ProbeMatch/XAddrs` | ONVIF 设备服务地址，后续 SOAP 请求都发这里 |
| `ProbeMatch/Scopes` | URL 编码的 scopes：`/name/`、`/hardware/`、`/location/`、`/Profile/` |
| `EndpointReference/Address` | 设备 UUID |

注意：

- 组播不跨网段，跨网段要对目标 IP 单播 Probe（当前未做，见路线图）
- 有的设备（打印机、NAS）也会应答，所以用 `Types=NetworkVideoTransmitter` 过滤
- Android 必须持有 `WifiManager.MulticastLock` 才能稳定收发组播

## 2. 海康 SADP

- 组播：`239.255.255.250:37020/UDP`，同时向 `255.255.255.255:37020` 广播
- 设备只监听组播/广播，**单播到设备 IP 通常被丢弃**

发现请求：

```xml
<?xml version="1.0" encoding="utf-8"?>
<Probe>
  <Uuid>8B0F...（大写 UUID）</Uuid>
  <Types>inquiry</Types>
</Probe>
```

回复 `ProbeMatch` 常用字段：

```
Uuid, Types, DeviceSN, DeviceType, DeviceDescription, DeviceFactory,
Encrypt, MAC, IPv4Address, IPv4SubnetMask, IPv4Gateway,
HttpPort, Port/SDKPort, DHCP, Activated, SoftwareVersion, DSPVersion, BootTime
```

改网络参数：

```xml
<Probe>
  <Uuid>...</Uuid>
  <Types>update</Types>
  <PWErrorParse>true</PWErrorParse>
  <MAC>C0:56:E3:11:22:33</MAC>
  <Password>明文密码</Password>
  <IPv4Address>192.168.1.100</IPv4Address>
  <CommandPort>8000</CommandPort>
  <IPv4SubnetMask>255.255.255.0</IPv4SubnetMask>
  <IPv4Gateway>192.168.1.1</IPv4Gateway>
  <DHCP>false</DHCP>
</Probe>
```

激活：

```xml
<Probe><Uuid>...</Uuid><MAC>...</MAC><Types>activate</Types><Password>新密码</Password></Probe>
```

结果报文形如 `<Response><Result>success|failure|denied</Result></Response>`。

**跨网段**：组播/广播都到不了，代码会额外向设备 IP:37020 同时发 `inquiry` 和 `inquiry_v32` 两份单播 Probe。不同固件响应不一致，官方 SADP 工具的跨网段搜索也受固件限制；收不到时靠 WS-Discovery / 端口探测兜底。

**坑**：

- 不同固件对 `Password` 字段要求不同：老固件收明文，新固件可能要求用设备公钥做 RSA 加密（`getencryptstring` 系列指令）。当前实现发明文，遇到 `denied` 时优先怀疑这里
- 一次下发后设备立刻切 IP，收不到成功回包是正常现象，应以「新 IP 能否搜到」为准
- 设备激活密码规则：8-16 位，至少两类字符

参考实现：[cameronnewman/hikvision-tooling](https://github.com/cameronnewman/hikvision-tooling)、[MatrixEditor/hiktools](https://github.com/MatrixEditor/hiktools)

## 3. 大华 DHIP 发现

- 组播：`239.255.255.251:37810/UDP`（也向 `255.255.255.255:37810` 广播）
- 报文 = **32 字节头 + JSON**，裸 JSON 不带头部设备不回包

头部布局（小端）：

| 偏移 | 长度 | 内容 |
| --- | --- | --- |
| 0 | 4 | 头部长度，固定 32 |
| 4 | 4 | ASCII `DHIP` |
| 8 | 8 | 会话 ID / 请求 ID，发现时全 0 |
| 16 | 8 | JSON 长度 |
| 24 | 8 | JSON 长度（重复） |

JSON：

```json
{"method":"DHDiscover.search","params":{"mac":"","uni":1}}
```

回复同样是 32 字节头 + JSON，取 `params.deviceInfo`：

```
SerialNo, DeviceType, DeviceClass, Vendor, Version,
HttpPort, Port, MachineName,
IPv4Address{ IPAddress, SubnetMask, DefaultGateway, DhcpEnable }
```

**坑**：

- 用 `0x44484950` 按小端打包会得到 `PIHD`，必须直接写 ASCII 字节 `D H I P`
- 长度字段必须与 JSON 实际长度一致，否则设备静默丢弃
- 回复里没有激活状态，UI 显示「在线」而不是「已激活」
- 大华设备初始化（设置初始密码）走 `DevInit.*` 系列 RPC，MVP 未实现

参考实现：[rroller/dahua](https://github.com/rroller/dahua)、[OpenIPC/python-dhip](https://github.com/OpenIPC/python-dhip)

---

## 4. ONVIF SOAP 认证

`core/onvif/OnvifClient.kt` 同时实现两种认证：

1. **WS-Security UsernameToken**：`PasswordDigest = Base64(SHA1(nonce + created + password))`
2. **HTTP Digest**：收到 401 后用 `WWW-Authenticate` 的 realm/nonce 重算并重试

海康 / 大华 / 宇视基本都吃 WS-Security；Axis 等更偏向 HTTP Digest。

**坑**：

- `Created` 用的是手机时间，设备时间偏差过大时会认证失败（海康尤其明显）
- `SetNetworkInterfaces` 需要先 `GetNetworkInterfaces` 拿 `token`
- ONVIF 标准里网络接口不返回网关，所以改 IP 时网关需要用户手填
- 抓图（Snapshot）走的是普通 HTTP GET，不走 SOAP：先用 `GetSnapshotUri` 拿地址，再按 `WWW-Authenticate` 做 Digest/Basic 认证下载 JPEG

### ONVIF 云台

1. `GetServices` 找 Namespace 为 `http://www.onvif.org/ver20/ptz/wsdl` 的服务地址；老设备不实现 `GetServices` 时退回 `GetCapabilities/PTZ/XAddr`
2. 对 PTZ 地址调 `GetNodes`，读 `SupportedPTZSpaces`：
   - `URI` 含 `Velocity` → 支持连续移动
   - 含 `Translation` → 相对移动
   - 含 `Position` → 绝对移动
   - 含 `Zoom` → 支持变倍
3. `ContinuousMove` / `Stop` 必须发到 **PTZ 服务地址**，不是设备服务地址
4. `GetPresets` / `GotoPreset` 按 ProfileToken 调用
5. 不支持变倍的机型不要在 `Velocity` 里带 `<tt:Zoom>`，部分设备会直接报错

## 5. TP-LINK（Tapo / VIGI）

| 项目 | Tapo | VIGI |
| --- | --- | --- |
| ONVIF 端口 | 2020 | 80（旧固件 2020） |
| RTSP 端口 | 554 | 554 |
| 主码流 | `rtsp://IP:554/stream1` | `rtsp://IP:554/stream1` |
| 子码流 | `rtsp://IP:554/stream2` | `rtsp://IP:554/stream2` |
| Web | 443（HTTPS） | 80 / 443 |

要点：

- ONVIF 默认可能是关闭的，Tapo 需要在 App 里创建「摄像头账户」并打开 ONVIF；VIGI 在 Web 的「网络设置 → 高级」里开启
- ONVIF 认证用摄像头账户，不是 TP-LINK 云账号
- 设备只开 443 时，用 trust-all 的 HTTPS 请求读响应头和证书 CN 做指纹，只用于识别，不传数据
- 若 ONVIF/组播都关闭，用「手动添加」按 IP 探测 80/443/554/2020 端口
- TP-LINK 的 ONVIF 通常不支持 `SetNetworkInterfaces`，改 IP 仍需官方 App/Web
- 部分 Tapo 固件不实现 `GetSnapshotUri`，抓图会明确报错

### VIGI OpenAPI

- HTTPS `20443`，需在 Web 里开启 OpenAPI
- `doAuth` 两次握手（SHA-256）拿 `stok`，之后 `POST /stok=<stok>`
- PTZ：`getPTZCapability`、`cruiseMove`、`stopMove`、`motorMove`、`getPresetPoint`、`setPresetPoint`、`gotoPresetPoint`
- **没有**网络配置接口，不能通过 OpenAPI 改 IP
- 本工具把 20443 加进端口探测；ONVIF 云台不可用时自动回退 OpenAPI
- OpenAPI 关闭 ONVIF 也能用；局域网发现会额外尝试 ODP

### ODP 发现

- UDP `23001`（初始化前只有 `5001`），广播或单播
- 16 字节头：version(1) + reserved(1) + flags(1) + result(1) + opcode(2) + payloadLen(2) + serial(4) + checksum(4)，后面是 JSON
- flags：`REQUEST=0x02`、`BROADCAST=0x20`、`UNICAST=0x10`
- 文档只给了头，没有请求示例，checksum 写成 “MAGIC 0x77805D05”
- 实现里同时试大端/小端、magic/CRC32 四种组合，收到含 `result` 的 JSON 就解析
- 广播模式 flags `0x22`，单播模式 flags `0x12`；跨网段扫描会对每个目标 IP 发单播 ODP
- 回复字段：`device_name`、`device_type`、`device_model`、`ip`、`mac`、`factory_default`、`openapi_port`、`openapi_version`

### Tapo 本地 API

- 社区实现 pytapo 用摄像头账户登录
- PTZ：`moveMotor`、`cruiseMove`、`stopMove`、预置位
- 网络：只有读取 WAN 信息，没有设置 IP 的方法

详细调研见 [tp-link-api.md](tp-link-api.md)。

## 6. 跨网段发现

组播（239.x）和广播（255.255.255.255）都只在一个二层广播域内有效，路由器默认不转发。跨网段必须换成单播：

| 手段 | 目标端口 | 说明 |
| --- | --- | --- |
| WS-Discovery 单播 Probe | 3702/UDP | ONVIF 标准支持，把同一份 Probe 直接发给目标 IP |
| SADP 单播 Probe | 37020/UDP | `inquiry` + `inquiry_v32` 各发一份，部分海康固件响应 |
| TCP 端口探测 | 80 / 443 / 8080 / 8000 / 554 / 2020 / 20443 / 37777 | 发现关了 ONVIF、只开 Web 的设备；2020 是 Tapo ONVIF，20443 是 VIGI OpenAPI |
| HTTP 指纹 | 80 / 8080 | 读 `WWW-Authenticate` 的 realm 和 `Server` 头判断厂商 |
| ONVIF 查询 | 80 / 8080 | 用户填账号后调 `GetDeviceInformation` 补全信息 |

实施要点：

- 单播 Probe 的回复也是单播，回到手机源端口，所以用临时端口收发即可
- 海康 Digest realm 通常就是型号（如 `DS-2CD3T46WDV3-I3`），是最省事的指纹
- 大华 realm / Server 常见 `IPC-...`、`DH-...`
- TCP 探测必须限并发（当前 32 线程）和超时（300ms），否则 /24 网段会扫很久
- 扫描总时长上限 180 秒，可随时取消
- 最终能否扫到取决于**手机到目标网段有没有路由**；NAT 后面的设备无解

实现见 `core/discover/UnicastDiscovery.kt`，网段解析见 `core/util/IpRange.kt`。

## 7. 批量改 IP

批量改 IP 的地址规划在 `core/batch/IpPlanner.kt`，纯计算、可单测：

- **顺序分配**：起始 IP 递增，校验网段边界、网络地址/广播地址、目标 IP 唯一
- **保持主机位**：新网段 + 原主机位，支持任意前缀（按新掩码取 host bits）

下发走 SADP `update`，逐台串行、间隔 150ms：

- 同网段靠组播 + 广播
- 跨网段额外向设备 IP 单播一份（部分固件支持）
- 每台结果单独记录，失败不影响后续设备
- 单次上限 100 台，可随时停止

## 8. Android 侧注意

- `usesCleartextTraffic="true"`：摄像机 Web / ONVIF 都是 http
- `CHANGE_WIFI_MULTICAST_STATE` + `MulticastLock`：不加锁在部分机型上收不到组播回复
- Android 16 起开始推进「本地网络访问」权限模型，后续目标 SDK 升级时需要关注 `ACCESS_LOCAL_NETWORK`
- RTSP 用 `RtspMediaSource.Factory().setForceUseRtpTcp(true)`，UDP 丢包时更稳
