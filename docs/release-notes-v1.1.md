# 易调试 v1.1.0 发布说明

## 下载

- APK：`yitiaoshi-1.1.0.apk`
- 包名：`com.yitiaoshi.app`
- 版本：1.1.0（versionCode 110）
- minSdk 26 / targetSdk 37
- 签名证书 SHA-256：`0cc1f10a91de512d17cd4a595eb17ed03250da300ca3649b41368bd8635cc4ec`

> v1.0.0 的 APK 是 debug 签名，v1.1.0 换成了正式 release 签名。
> 如果手机装过 v1.0.0，**需要先卸载旧版**再安装 v1.1.0，否则会报签名冲突。

## 本版亮点

- 支持 TP-LINK Tapo / VIGI：ONVIF 2020/80 端口、HTTPS 指纹、`/stream1` `/stream2`
- VIGI OpenAPI：ONVIF 关闭时仍可识别云台、控制方向、调用预置位
- VIGI ODP 发现：UDP 23001/5001 广播与单播，关闭 ONVIF 也能发现
- 云台能力自动检测：GetServices/GetNodes，区分连续移动、变倍、预置位
- 批量激活、批量改 IP、IP 冲突检测、逐台使用已保存密码
- 设备备注、收藏、搜索、加密凭据、CSV 导出
- 工具链升级：Gradle 9.9.3 / AGP 9.5.3 / Compose 2026.12.00 / compileSdk 37.2

## 升级说明

- 从 v1.0.0 升级必须卸载重装（签名变更）
- 凭据、备注、收藏保存在本机，卸载会一起清除
- Android 17（targetSdk 37）有新的运行时行为，建议先在测试机验证

## 已知问题

- H.265 RTSP 预览支持有限，黑屏时请把设备编码改为 H.264
- 部分海康固件 SADP Password 需要 RSA 加密，当前发明文
- 大华设备初始化（激活）未实现
- TP-LINK 本地 API / OpenAPI 均无改 IP 接口，仍需官方 App/Web
- 远程访问、固件升级未包含在本版本

## 验证

- 55 个协议/规划单测通过
- Debug / Release（R8）构建通过
- lint 0 error
- Android 模拟器运行通过
- CI：单测 + Debug 构建 + Lint + APK artifact
