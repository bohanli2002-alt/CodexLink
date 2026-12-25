# 电脑端补丁

电脑端基于 [bianyh/Codex-WebApp](https://github.com/bianyh/Codex-WebApp) 的提交 `7e0ff17203b4432641669d8aff6dc14de2c464a3`。补丁包含项目目录分组、原会话队列、图片缩略预览、PDF 与 Office 分页预览、Windows 转换修复、6 位登录码和相关测试。没有新增 npm 依赖。

## 应用补丁

在当前目录运行以下命令，创建一个单独的工作副本。

```sh
git clone https://github.com/bianyh/Codex-WebApp.git upstream-worktree
git -C upstream-worktree checkout --detach 7e0ff17203b4432641669d8aff6dc14de2c464a3
git -C upstream-worktree apply --check ../codex-webapp-1.1.patch
git -C upstream-worktree apply ../codex-webapp-1.1.patch
cd upstream-worktree
npm ci
npm run build
npm test
```

建议使用 Node.js 22.13 或更高版本。Windows PowerShell 可用 `npm.cmd`。浏览器测试通过 `npm run test:e2e` 运行，可用 `PLAYWRIGHT_EXECUTABLE_PATH` 指定已有浏览器。

## 部署

- 按上游 [部署说明](https://github.com/bianyh/Codex-WebApp/blob/7e0ff17203b4432641669d8aff6dc14de2c464a3/docs/CODEX_SETUP.md) 配置 Codex 登录、工作目录、服务监听和启动方式。应用补丁后登录码为 6 位数字，请仅在受信任的私网中使用。
- 安装 LibreOffice 后可用 `CODEX_CONSOLE_LIBREOFFICE` 指定转换命令，预览 Word 与 PowerPoint 文件。
- 使用反向代理时，确保对外访问的根网址与控制台允许的来源相符，并允许 WebSocket 连接。
- 桌面端续聊需要支持原生消息队列的 Codex 版本。既有积压消息会暂停，核对后再确认发送或取消。

补丁 SHA-256 为 `840ed11ed2d2ba6db63f42d86158a134686d721e224fb9cc58110e87b1c111b6`。
