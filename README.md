# ChatAI

一个完全自定义模型的原生 Android AI 对话应用。使用 Kotlin + Jetpack Compose 开发，采用 Material 3 Expressive 风格与动效，界面全中文，直接连接任何 OpenAI 兼容接口，**不预置任何模型或服务**。

<p>
  <img src="docs/screenshots/chat.png" width="24%" alt="对话界面" />
  <img src="docs/screenshots/summary.png" width="24%" alt="长对话摘要" />
  <img src="docs/screenshots/model_picker.png" width="24%" alt="按接口切换模型" />
  <img src="docs/screenshots/dark_chat.png" width="24%" alt="深色模式" />
</p>

## 下载安装

前往 [Releases](../../releases) 页面下载最新 APK 安装即可，支持 Android 8.0 及以上。

自定义的签名密钥不会提交到仓库；未配置密钥时，构建脚本会回退到调试签名，方便任何人直接构建。

## 功能特性

### 模型与接口
- **完全自定义模型**：填写 Base URL、API Key、模型 ID，支持设置温度、最大 Token、上下文长度与系统提示词。
- **按接口地址管理模型**：可拉取接口下的模型列表并缓存，按接口分组展示，直接点击切换同一接口下的其他模型，无需重复填写地址和密钥。
- **流式输出**：SSE 实时输出正文与思考过程（`reasoning_content`）。
- **思考模式开关 / 联网搜索开关**：可在模型配置与常用功能面板中快速切换。
- **联网搜索（AI 自主决定）**：开启后先由模型判断问题是否需要联网——不需要就直接回答；需要时由模型结合上下文提炼 1～3 组搜索关键词，在必应搜索多个结果并合并去重，还会决定是否打开靠前网页阅读正文，再把摘要与正文注入上下文后作答；无需额外搜索密钥，设置中可随时关闭。

### 对话体验
- **临时对话**：不写入历史，切换新对话后自动销毁。
- **对话人设**：对话开始前可填写角色设定（例如“你是一只小猫”），并支持随时修改。
- **自动记忆**：自动提取并在后续对话中注入用户长期信息，可查看、新增、编辑和删除记忆。
- **长对话自动压缩**：对话接近模型上下文上限时，自动把较早消息压缩为摘要，保留最近消息继续对话。
- **编辑并重新发送**：可修改已发送的用户消息，并从该位置重新生成回复。
- **回复历史版本**：重新生成回复后保留之前的版本，点击消息下方时钟按钮可查看并切换各个版本。
- **导出与分享**：支持导出当前对话为 Markdown 或纯文本，可分享或保存为文件。
- **附件**：支持拍摄、相册照片、手绘草图和上传文件。任意类型的文件都可直接发送，不做限制；文本会自动识别 UTF-8 / UTF-16 / GBK 等编码，消息里以卡片展示并支持点击预览内容。
- **消息操作**：复制、重新生成、编辑、删除，支持重新查看图片。

### 界面与主题
- Material 3 Expressive 风格的组件与动效，全中文界面。
- 亮色、深色、跟随系统三种模式。
- 8 种预设主题色、系统动态取色，以及字体缩放。
- 纯色或自定义图片背景。
- **自定义生成动画**：可选择生成中的动画样式与速度，思考与正文输出过程中均会显示；正文为新到达的文字带逐字浮现动画与闪烁方块光标。
- 全部数据保存在本机，不经过第三方服务器。

## 模型配置示例

1. 打开「模型管理」→ 添加模型。
2. 填写接口地址，例如 `https://api.example.com/v1`（自动兼容末尾斜杠与 `/chat/completions`）。
3. 填写 API Key，点击「拉取模型」获取该接口可用的模型 ID，或手动填写模型 ID。
4. 保存并选中即可开始对话。

任何兼容 `/chat/completions` 的 OpenAI 风格接口都可以使用。

## 构建

环境要求：JDK 17+、Android SDK（`compileSdk 36`）、Gradle Wrapper 会自动使用 Gradle 8.14.3。

```bash
./gradlew assembleRelease
```

产物位于 `app/build/outputs/apk/release/app-release.apk`。

如需使用自己的发布签名，在项目根目录创建 `keystore.properties`（该文件已在 `.gitignore` 中忽略）：

```properties
storeFile=your-release.jks
storePassword=你的密码
keyAlias=你的别名
keyPassword=你的密码
```

运行单元测试（包含界面渲染与接口流程测试）：

```bash
./gradlew testDebugUnitTest
```

## 版本规则

每次更新递增末位小版本号，满 10 进 1（例如 `1.0.0 → 1.0.1`，`1.0.9 → 1.1.0`），同时递增 `versionCode`。更新日志见 [CHANGELOG.md](CHANGELOG.md) 与 Releases 页面。

## 说明

- API Key 仅保存在本机应用私有存储中，不会上传到任何服务器，请妥善保管。
- 本项目不内置任何模型、接口地址或密钥。

## 许可证

[MIT License](LICENSE)
