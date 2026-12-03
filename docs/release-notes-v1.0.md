# v1.0.0 发布说明

## 安装包

| 类型 | 路径 | 说明 |
| --- | --- | --- |
| Debug | `%TEMP%\yitiaoshi-build\app\outputs\apk\debug\app-debug.apk` | 包名 `com.yitiaoshi.app.debug`，可与正式包共存 |
| Release | `%TEMP%\yitiaoshi-build\app\outputs\apk\release\app-release.apk` | 包名 `com.yitiaoshi.app`，R8 压缩后约 2 MB |

> 未配置 `keystore.properties` 时，release 包使用 debug 证书签名。可以安装验证，但**不能上架**，也不能作为最终交付包。正式签名步骤见 README。

## 首次使用

1. 手机连接设备所在 Wi-Fi，关闭 VPN/代理
2. 打开应用 → 搜索设备
3. 未激活设备显示红色「未激活」，进详情激活
4. 预览首次需要输入设备账号密码，之后自动复用
5. 设置页可修改默认用户名、导出清单

## 上线前回归清单

### 发现

- [ ] 同网段海康（SADP + ONVIF）
- [ ] 同网段大华（DHIP + ONVIF）
- [ ] 只开 SADP 的海康设备
- [ ] 未激活海康设备
- [ ] 跨网段单播（路由可达 / 不可达两种情况）
- [ ] 搜索中的设备收藏、备注、按备注搜索

### TP-LINK（Tapo / VIGI）

- [ ] Tapo 开启 ONVIF 后能被自动发现，厂商显示 TP-LINK
- [ ] Tapo 用摄像头账户登录，`/stream1` `/stream2` 都能预览
- [ ] VIGI 开启 ONVIF（端口 80）后能发现和预览
- [ ] 关闭 ONVIF 时用「手动添加」按 IP 添加成功
- [ ] 手动添加时选「TP-LINK」，即使只开 RTSP 也能按 `/stream1` 预览
- [ ] Web 管理能打开 HTTPS 页面
- [ ] 抓图/PTZ（机型支持时）

### 激活 / 改 IP

- [ ] 单台激活，密码强度校验
- [ ] 批量激活 3 台以上，观察逐台结果
- [ ] 单台改 IP（海康 SADP）
- [ ] 单台改 IP（大华 ONVIF）
- [ ] 批量改 IP：顺序分配
- [ ] 批量改 IP：保持主机位
- [ ] 批量中途停止
- [ ] 目标 IP 与其他设备冲突时的提示
- [ ] 勾选「逐台使用已保存密码」，密码不同的设备批量成功
- [ ] 未保存密码的设备会被提前拦截
- [ ] 修改后重新搜索，确认新 IP 上线

### 预览 / 调试

- [ ] 主码流 H.264 预览
- [ ] 子码流切换
- [ ] 非云台设备不显示云台方向键
- [ ] PTZ 四方向 + 变倍，松开停止
- [ ] 预置位列表显示并能调用
- [ ] Tapo C200/C210/C225、VIGI PTZ 机型云台可用
- [ ] VIGI 关闭 ONVIF、开启 OpenAPI 后仍能识别云台和预置位
- [ ] VIGI 关闭 ONVIF、开启 OpenAPI 后能被 ODP 自动发现（UDP 23001/5001）
- [ ] VIGI OpenAPI 密码错误时不影响预览（只隐藏云台）
- [ ] 抓图并分享到相册/微信
- [ ] 密码错误时的提示
- [ ] 设备离线时的提示

### 数据

- [ ] 杀掉进程后凭据仍在
- [ ] 清除数据后凭据、备注、收藏全部消失
- [ ] CSV 用 Excel 打开中文不乱码
- [ ] 旋转屏幕时批量进度不丢

## 已知限制

见 README「已知限制」。重点：

- H.265 预览
- SADP 密码加密（新固件）
- 大华激活
- 远程访问 / 固件升级
