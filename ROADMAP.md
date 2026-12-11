# VocalChat Roadmap

> 从 VoicePhone（VoiceBag fork）演进的「与初音未来 / 镜音连 / 镜音铃 语音·文字聊天」Android App。
> 最后更新：2026-12-11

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
- [ ] M2 通话补齐：说话即打断（能量 VAD）+ 全屏通话页；含 rename→VocalChat
- [ ] M3 聊天式界面：单聊 + 多角色群聊
- [ ] M4 本地 LLM + RAM 检测推荐 + App 内一键下载
- [ ] M5 云端厂商模板 + 人设卡 + 长期记忆
- [ ] M6 内置下载器（音色/模型国内镜像）+ 内置官方素材
- [ ] M7 打包发布

## 关键决策
- 包名 dev.ygkali.vocalchat（M2 内执行 rename，原 dev.ygkali.voicephone）
- 版权：内置官方素材，风险主人担（不等 Crypton 授权）
- 图标：占位图标，后续再画