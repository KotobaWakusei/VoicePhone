# VocalChat Roadmap

> 从 VoicePhone（VoiceBag fork）演进的「与初音未来 / 镜音连 / 镜音铃 语音·文字聊天」Android App。
> 最后更新：2026-12-13

## 需求定稿（2026-12-11 主人确认）
- 形态：通话式 + 聊天式；单聊 + 多角色群聊
- 角色：初音未来 / 镜音连 / 镜音铃；头像内置官方素材（风险主人担）
- 音色：GPT-SoVITS 权重放 GitHub，App 内置下载器按角色下载
- LLM：云端自填地址+key + 国内模板（智谱/通义/DeepSeek）；本地自选模型 + RAM 检测自动推荐
- ASR：本地 SenseVoice（中+日+英）；云端 OpenAI 兼容 + 阿里/讯飞
- TTS：沿用 GPT-SoVITS；说话即打断
- 人设卡：每角色可编辑；长期记忆：要；聊天记录本地保存
- 发布：AGPL-3.0 / 免费 / 先 GitHub 后上架

## 里程碑
- [x] M0 改名 VoiceBag→VoicePhone
- [x] M1 通话链路（ASR 双引擎 / LLM / GPT-SoVITS TTS）—— 98c5a00
- [x] M2 通话补齐：说话即打断（能量 VAD）+ 全屏通话页；含 rename→VocalChat —— 157d29b
- [x] M3 聊天式界面：单聊 + 多角色群聊
- [x] M4 本地 LLM + RAM 检测推荐 + App 内一键下载 —— abbe095
- [x] M5 人设卡 + 长期记忆（云端厂商模板按主人 12-11 定调砍掉，纯本地） —— 5c42358
- [x] M6 内置下载器（GitHub Release voicephone-voices-v1）+ 内置官方素材 —— 5aa597f
- [x] M7 借鉴轮：情感语音+Live2D+News+看图+秘密日记 —— 9bafee6；debug APK 交付，release 签名待上架配

## 关键决策
- 包名 dev.ygkali.vocalchat（M2 内执行 rename，原 dev.ygkali.voicephone）
- 版权：内置官方素材，风险主人担（不等 Crypton 授权）
- 图标：占位图标，后续再画

## M8 迭代轮（2026-12-13 完成）
- [x] M8a 聊天页角色语音回复 + 语速 0.6~1.65×（44a06a0）
- [x] M8b-1 聊天页打断：用户开口即停角色语音（a01c966）
- [x] M8b-2 Live2D 真口型：离线振幅包络驱动 ParamMouthOpenY（c79fa37）
- [ ] 流式 chunk TTS（需 GPT-SoVITS 后端 streaming 改造，暂缓）

## 下一轮候选（借鉴轮 backlog）
- 正则后处理（LLM 输出清洗：表情符号/括号动作过滤）
- SillyTavern 角色卡 PNG tEXt 导入（角色分享生态）
- 世界书关键词记忆注入
- release 签名 + GitHub 公开页发布