# M5 并行开发任务分配（Lead 已写好 MemoryContract.kt，三个子任务都基于它）

共同背景（repo）：`/run/media/kali/AI/VoicePhone`，Android 工程在 `Android/`，聊天层包 `app/src/main/java/dev/ygkali/vocalchat/chat/`。
- 数据契约 `ChatContract.kt`：`ChatMessage(id,sessionId,senderId,isMine,text,voicePath,voiceDurationSec,timestamp)`、`CharacterPersona(id,name,colorHex,systemPrompt,greeting)`、`Session(id,title,isGroup,characterIds)`。
- 新契约 `MemoryContract.kt`（Lead 已写好，勿改）：`MemoryEntry(id,text,timestamp)`、`MemoryStore` 接口（load/add/remove/clear，add 返回去重后全量列表）、`MemoryExtractor` fun interface（suspend extract(persona, recentMessages): List<String>）。
- `ChatViewModel.kt`：personas 目前是硬编码 `val personas: List<CharacterPersona>`（miku/len/rin），`persona(id)` 用 `first { it.id == id }`，持久化用 `org.json.JSONObject/JSONArray` 写 filesDir 下 JSON（参考 chat_store.json 模式）。
- UI 风格参考 `ChatScreens.kt`：PageBg=0xFFECECF4、Purple=0xFF7C4DFF、ItemBg=0xFFF3F0FB、InkDark=0xFF1C1B1F、InkSoft=0xFF6B6685、RoundedCornerShape(16.dp)、InitialAvatar(name,color,size) 私有组件。
- 硬规矩：不改 ChatContract.kt / MemoryContract.kt / ChatHost.kt；不动别人负责的文件；写完只交付「新增/修改的文件 + 每处改动一句话说明」，不要自己跑 gradle 编译（Lead 统一编译）。编译期问题 Lead 兜底修。

── 任务 A：人设卡编辑（文件：PersonaEditorPage.kt 新建 + ChatViewModel.kt 改）──
1. ChatViewModel 改造：
   - `personas` 从硬编码改为 `mutableStateListOf<CharacterPersona>`，init 里先载入三个内置 seed，再从 `files/personas.json` 读用户自定义覆盖（按 id 匹配 name/systemPrompt/greeting/colorHex，id 不存在的条目追加为新角色，新角色 id 用 "c"+时间戳）。
   - 新增 `updatePersona(p: CharacterPersona)`（按 id 替换，写回 personas.json）、`addPersona(name, systemPrompt, greeting, colorHex)`（新 id，写回）、`deletePersona(id)`（只允许删自定义角色，内置三个不许删；同时清理空引用）。
   - `persona(id)` 加容错：找不到时返回 personas.first()。
   - loadStore 里 seed 会话若引用已删角色，过滤掉不存在的 characterIds；characterIds 空的会话删除。
   - persona.json 的 JSON 字段名：`id/name/colorHex/systemPrompt/greeting`（数组）。
2. PersonaEditorPage.kt 新建：
   - `@Composable fun PersonaEditorPage(chat: ChatViewModel, onBack: () -> Unit)`：列表展示全部角色（点进编辑），右下角 FAB 新建自定义角色。
   - 编辑页字段：名字、人设设定（systemPrompt，多行）、问候语、主题色（给 6 个预设色圆点选一个：0xFF26C6DA/0xFFFFB300/0xFFFDD835/0xFFEF5350/0xFF7C4DFF/0xFF66BB6A）。
   - 内置角色显示「内置」角标不可删除；自定义角色有删除按钮（AlertDialog 确认）。
   - BackHandler：编辑中返回需先回列表。顶部 TopAppBar 返回箭头调 onBack。
   - 保存即调 chat.updatePersona/addPersona，弹「已保存」文本 2 秒。
3. 交付：PersonaEditorPage.kt 全文 + ChatViewModel.kt 的 diff 说明（改了哪几段，原文引用前 3 行做定位锚点）。

── 任务 B：长期记忆（文件：MemoryStoreJson.kt + MemoryExtractor.kt 新建 + ChatViewModel.kt 改）──
1. MemoryStoreJson.kt：`class MemoryStoreJson(app: Application) : MemoryStore`，存 `files/memories/<personaId>.json`（数组，字段 id/text/timestamp），add 去重规则=text 完全相同则不追加（返回原列表）。线程安全用 synchronized。
2. MemoryExtractorImpl（放 MemoryExtractor.kt）：
   - `class LlmMemoryExtractor(private val chatConfig: () -> Triple<String,String,String>) : MemoryExtractor`——chatConfig 返回 (llmUrl,llmKey,llmModel)。
   - extract()：把最近 12 条消息拼成对话文本，prompt 要求「从对话提炼 0~3 条值得长期记住的用户稳定事实（偏好/背景/重要经历），每行一条，没有就输出空」，调 `dev.ygkali.vocalchat.llm.LlmClient(url,key,model).chat(listOf("system" to PROMPT, "user" to 对话文本))`，按行 split 解析，去空去重，最多 3 条。
   - 本地优先：若 `dev.ygkali.vocalchat.llm.LlmRuntime.isModelReady()` 为 true，改用 `LlmRuntime.chat(PROMPT, 对话文本)`。
   - 任何异常抛出由调用方兜底。
3. ChatViewModel 改造：
   - 持有 `internal val memoryStore = MemoryStoreJson(app)`、`internal var memoryExtractor: MemoryExtractor? = null`（MainActivity/ChatWiring 注入）。
   - `requestReplies` 成功回复后（append 回复消息、saveMessages 之后）异步（Dispatchers.IO）调 memoryExtractor.extract(persona, 最近12条含刚发的)，结果非空就 memoryStore.add(personaId, 每条)，全部 try-catch 静默。
   - `buildLlmHistory` 的 system prompt 追加记忆段：`memoryStore.load(persona.id)` 非空时加 "\n\n[你对用户的长期记忆]\n" + 每条前缀 "- "。
   - 新增 `memoriesOf(pid: String): List<MemoryEntry>`、`deleteMemory(pid, mid)`、`clearMemories(pid)` 供 UI。
4. 交付：两个新文件全文 + ChatViewModel diff 说明（同任务 A 格式）。

── 任务 C：记忆管理 UI + 单聊新建入口（文件：ChatScreens.kt 改 + MemoryPage.kt 新建）──
1. MemoryPage.kt 新建：`@Composable fun MemoryPage(chat: ChatViewModel, personaId: String, onBack: () -> Unit)`：
   - 列表展示 `chat.memoriesOf(personaId)`，每条带删除图标；顶部「清空记忆」带 AlertDialog 确认；空态文案「还没有记住关于你的事，多聊聊吧」。
   - 风格沿用 ChatScreens 的 PageBg/ItemBg/InkDark 常量值（本文件自建同值 private val，不 import ChatScreens 的 private 常量）。
2. ChatScreens.kt 改：
   - SessionsPage 加单聊入口：FAB 扩展成两个动作（LongClick 或 FAB 上方两个小 FAB：新建群聊 / 新建单聊）。新建单聊=对话框单选角色（已有 personas），选中调 chat.newGroup(listOf(id))？——不行，要单聊语义：给 ChatViewModel 补 `newSingle(personaId)`（task A 顺手加：创建 Session(isGroup=false, characterIds=[id])，插入 greeting 消息，逻辑复用 newGroup 内部）——**分工：newSingle 由任务 A 在 ChatViewModel 实现，任务 C 只写 UI 调用 chat.newSingle(id)**。
   - ChatThreadPage TopAppBar 加「记忆」入口图标（Icons.Outlined.EditNote 或 History），点击回调参数 `onOpenMemory: () -> Unit` 由 ChatHost 改路由——**分工：ChatHost.kt 由 Lead 改，任务 C 在 ChatThreadPage 签名加 `onOpenMemory: () -> Unit = {}` 参数并在 actions 加 IconButton 调用它，不动 ChatHost**。
   - SessionItem 长按弹出菜单：进入角色记忆页（chat.memoriesOf 可预览数量）、删除会话（chat 加 deleteSession 由任务 A 顺手实现：remove + 删消息文件 + saveStore）。
3. 交付：MemoryPage.kt 全文 + ChatScreens.kt diff 说明。

── 冲突仲裁 ──
- ChatViewModel.kt 三人都改 → 按段落在各自区域改，交付 diff 说明里写清锚点，Lead 合并；若同段冲突以任务 A 优先。
- 全部交付后 Lead 统一编译、修 ChatHost 路由（PersonaEditorPage/MemoryPage 接线）与 ChatWiring 注入 MemoryExtractor。