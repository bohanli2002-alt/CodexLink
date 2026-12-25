# Codex 随行 · 通用版

用安卓手机连接自己的 [Codex-WebApp](https://github.com/bianyh/Codex-WebApp)，按项目继续电脑上的对话，选择照片和文件，并在手机上预览电脑生成的文档。

**[下载 Android 安装包](https://github.com/bohanli2002-alt/CodexLink/releases/latest/download/CodexLink-Universal.apk)** · [版本与校验值](https://github.com/bohanli2002-alt/CodexLink/releases/latest) · [电脑端定制补丁](webapp/README.md)

这是独立的 WebView 客户端。需要自己运行电脑端服务，APK 不提供 Codex 账号或服务器。

## 第一次连接

1. 在电脑部署 Codex-WebApp。要使用原会话排队、按目录分组和文档分页预览等功能，先按[电脑端说明](webapp/README.md)应用配套补丁。
2. 确保手机浏览器能打开自己的控制台地址。使用 Tailscale 时，两台设备应接入同一受信任的网络。
3. 安装通用版，首次启动时粘贴完整的控制台根网址，点「保存并连接」。示例中的主机名和端口需要换成自己的。

   - HTTPS 示例为 `https://console.example.org/`，证书需受系统信任。
   - Tailscale 私网 HTTP 示例为 `http://pc.example.ts.net:8788/`。普通 HTTP 域名和明文 IP 地址不适用。

4. 在控制台登录页输入自己的密码。应用会在本机记住网址，输入网址时请勿附带密码、路径、参数或片段。
5. 需要换电脑时，先保存草稿，在聊天主页面按系统返回键，选择「更换地址」。连接失败时也能修改网址。切换会清除本应用的网页登录状态。

## 手机操作

- 用左上角菜单展开项目，选择原对话。电脑端忙时，配套补丁会把新消息提交到原对话队列。看到「已提交桌面」后不用重复发送。
- 点「相册」多选照片，或用回形针选其他文件。每条消息合计最多 8 个附件。
- 电脑端负责渲染图片和 PDF、Word、PPT 预览。预览会传输页面图片，选择下载和保存位置后才保存原件。

## 使用范围

只连接自己信任的服务。控制台可访问所在电脑的文件和命令行，建议通过私有网络访问。配套补丁针对私网使用，采用 6 位登录码，请勿将这个控制台直接暴露到公网。

支持 Android 8.0 或以上版本，需要能运行当前网页的系统 WebView。通用版使用独立包名 `local.codexlink.universal`，与固定地址版本分开安装和保存数据。

## 在 Windows 构建

准备 JDK 21、Android SDK Platform 36 和 Android Build Tools 36.0.0。设置 `JAVA_HOME` 与 `ANDROID_HOME` 后，在仓库根目录使用 PowerShell 运行以下命令。

```powershell
.\android\build.ps1
```

构建产物位于 `android/build/stage-*/CodexLink-Universal.apk`。默认签名材料保存在 `%LOCALAPPDATA%\CodexLink-Universal\signing`，后续更新应沿用同一签名。私钥和本机配置不进入 Git。仅检查编译结果可使用 `-Unsigned`，输出的 `aligned.apk` 未签名，不能直接安装。

## 运行地址测试

```powershell
New-Item -ItemType Directory -Force -Path android/build/check | Out-Null
javac -encoding UTF-8 -d android/build/check android/src/Portal.java android/tests/PortalCheck.java
java -ea -cp android/build/check local.codexlink.universal.PortalCheck
```

发布包可通过同一发行页的 `SHA256SUMS` 核对下载内容。
