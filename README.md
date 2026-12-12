<p align="center">
  <img src=".github/assets/voicebag.svg" width="112" height="112" alt="VocalChat app icon">
</p>

<h1 align="center">VocalChat</h1>

<p align="center">
  <strong>与虚拟角色语音通话的 Android 应用</strong><br>
  本地 LLM 对话 · 语音识别 · 音色合成 · 长期记忆，数据不出手机
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-11%2B-59665A?style=flat-square&amp;logo=android&amp;logoColor=white" alt="Android 11+">
  <img src="https://img.shields.io/badge/ABI-arm64--v8a-655D57?style=flat-square" alt="ARM64">
  <img src="https://img.shields.io/badge/LLM-Qwen2.5%20%E2%88%92%20llama.cpp-4B6478" alt="Local LLM">
  <img src="https://img.shields.io/badge/ASR-SenseVoice-4D6D73" alt="SenseVoice ASR">
  <img src="https://img.shields.io/badge/TTS-GPT--SoVITS-5C5675" alt="GPT-SoVITS TTS">
</p>

---

## 这是什么

VocalChat 是一个**完全跑在手机上**的虚拟角色语音聊天应用：

- **💬 文字聊天** — 会话列表 / 单聊 / 群聊，内置角色人设卡，支持自定义角色
- **🎤 语音条** — 按住说话，自动转文字喂给 LLM，LLM 回复可朗读
- **📞 实时语音通话** — 像打电话一样和角色对话，可打断、可静音
- **🧠 长期记忆** — 角色会记住你聊过的稳定事实（偏好、背景、经历），越聊越懂你
- **🔒 本地优先** — LLM（Qwen2.5-1.5B，llama.cpp 推理）与语音识别（SenseVoice）都在手机本地运行；没下载模型时自动回退云端 API

## 工作原理

```
你说的话 ──► SenseVoice 转文字 ──► Qwen 本地 LLM（注入角色人设+长期记忆）
                                        │
上一条回复 ◄── GPT-SoVITS 合成语音 ◄────┘
```

| 环节 | 本地方案 | 云端兜底 |
|---|---|---|
| 对话 | Qwen2.5-1.5B-Instruct (Q4, llama.cpp JNI) | 任意 OpenAI 兼容 API |
| 听 | SenseVoice (sherpa-onnx) | 任意 ASR API |
| 说 | GPT-SoVITS（参考音频克隆音色） | — |
| QQ 语音条 | SILK 编解码（内置） | — |

## 支持角色

内置三位角色（人设卡可编辑，可新建自定义角色）：

- **初音未来** — 开朗的虚拟歌姬
- **镜音连** — 直率臭屁但重情义的少年
- **镜音铃** — 活泼元气的小恶魔

每个角色独立维护关于你的长期记忆，可随时查看和删除（设置 → 角色记忆）。

## 快速上手

1. 下载安装 APK（[Releases](../../releases)）
2. 设置 → 本地模型 → 下载 Qwen2.5-1.5B（约 1.1 GB，一次下载永久离线）
3. 可选：下载 SenseVoice 识别模型；不下载则语音转文字走云端
4. 回到首页，点开一个角色开始聊天；右上角电话图标进入语音通话

> 首次语音通话需要麦克风权限；语音条录音同样会请求权限。

## 从源码构建

```bash
git clone https://github.com/KotobaWakusei/VoicePhone.git
cd VoicePhone/Android
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

要求：JDK 21、Android SDK（compileSdk 36）、Android Studio 或命令行 gradle。首次构建会自动编译 llama.cpp（约 5 分钟）。

## 致谢与出身

本项目最初 fork 自 [VoiceBag](https://github.com/Renakoni/VoiceBag)（Android 本地多模型语音工作站），借鉴了其模型管理与后端服务架构；在此基础上重写了聊天与通话层，发展出 VocalChat 的独立产品形态。感谢 VoiceBag 与下列开源项目：

- [llama.cpp](https://github.com/ggml-org/llama.cpp) — 本地 LLM 推理
- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) / [SenseVoice](https://github.com/FunAudioLLM/SenseVoice) — 语音识别
- [GPT-SoVITS](https://github.com/RVC-Boss/GPT-SoVITS) — 少样本音色克隆
- [SILK SDK](https://github.com/gaoyifan/china-operator-silk) — QQ 语音编解码

## 许可

[AGPL-3.0](LICENSE)
