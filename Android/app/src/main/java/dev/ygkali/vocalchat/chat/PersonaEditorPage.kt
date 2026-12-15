@file:OptIn(ExperimentalMaterial3Api::class)

package dev.ygkali.vocalchat.chat

import android.graphics.Bitmap
import android.graphics.Canvas
import android.widget.Toast
import java.io.File
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// 风格常量统一走 ChatTheme.palette（浅深双调随宿主，不再各自硬编码）
private val PageBg: Color @Composable get() = ChatTheme.palette.bg
private val Purple: Color @Composable get() = ChatTheme.palette.accent
private val ItemBg: Color @Composable get() = ChatTheme.palette.card
private val InkDark: Color @Composable get() = ChatTheme.palette.ink
private val InkSoft: Color @Composable get() = ChatTheme.palette.inkSoft
private val OnAccent: Color @Composable get() = ChatTheme.palette.onAccent

/** 6 个预设主题色（任务 A 规格）。 */
private val PresetColors = listOf(
    0xFF26C6DA, 0xFFFFB300, 0xFFFDD835, 0xFFEF5350, 0xFF7C4DFF, 0xFF66BB6A,
)

/** 新建角色的临时 id 哨兵，保存时由 addPersona 重新生成。 */
private const val NEW_ID = "__new"

/**
 * M5 任务 A：角色人设卡编辑页。
 * 列表态：展示全部角色（内置角标不可删，自定义可删，FAB 新建），点角色进编辑态。
 * 编辑态：名字 / 人设设定 / 问候语 / 6 色主题色，保存即 updatePersona/addPersona + Toast「已保存」。
 */
@Composable
fun PersonaEditorPage(chat: ChatViewModel, studio: dev.ygkali.vocalchat.studio.StudioViewModel, onBack: () -> Unit) {
    var editing by remember { mutableStateOf<CharacterPersona?>(null) }
    var confirmDelete by remember { mutableStateOf<CharacterPersona?>(null) }
    // M21：角色卡预设库（一键添加 8 个原创人设）
    var showPresets by remember { mutableStateOf(false) }
    val context = LocalContext.current

    // M9：SillyTavern 角色卡 PNG 导入（列表态 TopAppBar 图标入口）
    val importCard = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val parsed = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                CharacterCardPng.parse(input.readBytes())
            }
        }.getOrNull()
        if (parsed == null) {
            Toast.makeText(context, "导入失败：不是角色卡 PNG", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        val (name, prompt, greeting) = CharacterCardPng.toPersonaFields(parsed)
        chat.addPersona(name, prompt, greeting, PresetColors[chat.personas.size % PresetColors.size])
        Toast.makeText(context, "已导入角色：$name", Toast.LENGTH_SHORT).show()
    }

    // M18：角色卡导出（SillyTavern PNG 角色卡）。列表态每角色一个导出入口，
    // CreateDocument 让用户选保存位置，把该角色卡写出去。
    var pendingExport by remember { mutableStateOf<CharacterPersona?>(null) }
    val exportCard = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        if (uri == null) { pendingExport = null; return@rememberLauncherForActivityResult }
        val p = pendingExport
        pendingExport = null
        if (p == null) return@rememberLauncherForActivityResult
        val bytes = runCatching {
            val avatar = avatarPng(context, p.colorHex, p.name)
            CharacterCardPng.embed(avatar, p)
        }.getOrNull()
        if (bytes == null) {
            Toast.makeText(context, "导出失败：无法生成角色卡", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out -> out.write(bytes) }
        }.onFailure {
            Toast.makeText(context, "导出失败：${it.message}", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        Toast.makeText(context, "已导出角色卡：${p.name}.png", Toast.LENGTH_SHORT).show()
    }

    // 编辑态下按返回先回列表，不直接退出
    BackHandler(enabled = editing != null) { editing = null }

    val current = editing
    if (current == null) {
        // —— 列表态 ——
        Scaffold(
            containerColor = PageBg,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBg),
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                    },
                    actions = {
                        TextButton(onClick = { showPresets = true }) { Text("预设") }
                        IconButton(onClick = { importCard.launch("image/png") }) {
                            Icon(Icons.Filled.Add, "导入角色卡 PNG")
                        }
                    },
                    title = { Text("角色人设", fontWeight = FontWeight.Bold, color = InkDark) },
                )
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = {
                        editing = CharacterPersona(
                            id = NEW_ID, name = "新角色", colorHex = PresetColors[0],
                            systemPrompt = "我是一个全新的角色。", greeting = "你好呀！",
                        )
                    },
                    containerColor = Purple,
                    contentColor = OnAccent,
                ) { Icon(Icons.Filled.Add, "新建角色") }
            },
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(chat.personas, key = { it.id }) { p ->
                    val isBuiltin = p.id in chat.builtinPersonaIds
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(ItemBg)
                            .clickable { editing = p }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PersonaAvatar(p.name, p.colorHex, 44.dp)
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    p.name,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = InkDark,
                                )
                                if (isBuiltin) {
                                    Text(" 内置", style = MaterialTheme.typography.labelSmall, color = Purple)
                                }
                            }
                            Text(
                                p.systemPrompt,
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSoft,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!isBuiltin) {
                            IconButton(onClick = { confirmDelete = p }) {
                                Icon(Icons.Outlined.Delete, "删除", tint = InkSoft)
                            }
                        }
                        // M18：角色卡导出（内置/自定义均可导出分享）
                        IconButton(onClick = { pendingExport = p }) {
                            Icon(Icons.Outlined.Share, "导出角色卡", tint = InkSoft)
                        }
                    }
                }
            }
        }

        confirmDelete?.let { p ->
            AlertDialog(
                onDismissRequest = { confirmDelete = null },
                title = { Text("删除角色") },
                text = { Text("将删除「${p.name}」及其相关会话，且无法恢复。") },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDelete = null
                        chat.deletePersona(p.id)
                    }) { Text("删除", color = Purple) }
                },
                dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("取消") } },
            )
        }

        if (showPresets) {
            AlertDialog(
                onDismissRequest = { showPresets = false },
                title = { Text("从预设添加角色") },
                text = {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                        items(PersonaPresets.presets) { pre ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
                                    chat.addPersona(pre.name, pre.systemPrompt, pre.greeting, pre.colorHex)
                                    Toast.makeText(context, "已添加角色：${pre.name}", Toast.LENGTH_SHORT).show()
                                    showPresets = false
                                }.padding(horizontal = 6.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PersonaAvatar(pre.name, pre.colorHex, 36.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(pre.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, color = InkDark)
                                    Text(pre.tagline, style = MaterialTheme.typography.labelSmall, color = InkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showPresets = false }) { Text("取消") } },
            )
        }
    } else {
        // —— 编辑态 ——
        PersonaEditForm(
            chat = chat,
            studio = studio,
            original = current,
            isNew = current.id == NEW_ID,
            onDone = { editing = null },
        )
    }
}

@Composable
private fun PersonaEditForm(
    chat: ChatViewModel,
    studio: dev.ygkali.vocalchat.studio.StudioViewModel,
    original: CharacterPersona,
    isNew: Boolean,
    onDone: () -> Unit,
) {
    var name by remember(original) { mutableStateOf(original.name) }
    var systemPrompt by remember(original) { mutableStateOf(original.systemPrompt) }
    var greeting by remember(original) { mutableStateOf(original.greeting) }
    var colorHex by remember(original) { mutableStateOf(original.colorHex) }
    var voiceId by remember(original) { mutableStateOf(original.voiceId) }
    val context = LocalContext.current
    // M17：可用音色列表（用户在音色工坊自建/导入的参考音色；空列表时隐藏音色区）
    val voices = studio.voices

    Scaffold(
        containerColor = PageBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBg),
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                title = { Text(if (isNew) "新建角色" else "编辑角色人设", fontWeight = FontWeight.Bold, color = InkDark) },
                actions = {
                    TextButton(
                        onClick = {
                            val nameT = name.trim()
                            if (nameT.isEmpty()) {
                                Toast.makeText(context, "名字不能为空", Toast.LENGTH_SHORT).show()
                                return@TextButton
                            }
                            if (isNew) {
                                chat.addPersona(nameT, systemPrompt.trim(), greeting.trim(), colorHex, voiceId)
                            } else {
                                chat.updatePersona(
                                    CharacterPersona(
                                        original.id, nameT, colorHex,
                                        systemPrompt.trim(), greeting.trim(),
                                        voiceId = voiceId,
                                    )
                                )
                            }
                            Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                            onDone()
                        },
                    ) { Text("保存", color = Purple, fontWeight = FontWeight.Bold) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("名字") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = systemPrompt,
                onValueChange = { systemPrompt = it },
                label = { Text("人设设定（性格 / 口头禅 / 称呼）") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = greeting,
                onValueChange = { greeting = it },
                label = { Text("问候语") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("主题色", style = MaterialTheme.typography.titleSmall, color = InkSoft)
            ColorPicker(selected = colorHex, onSelect = { colorHex = it })

            // M17：角色绑定音色（聊天语音回复用哪个参考音色说话；空 = 跟随全局选中音色）
            if (voices.isNotEmpty()) {
                Text("说话音色", style = MaterialTheme.typography.titleSmall, color = InkSoft)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VoiceChoice(
                        label = "跟随全局（音色工坊当前选中）", selected = voiceId.isEmpty(),
                        onClick = { voiceId = "" },
                    )
                    voices.forEach { v ->
                        VoiceChoice(
                            label = v.name.ifBlank { v.audioName },
                            selected = voiceId == v.id,
                            onClick = { voiceId = v.id },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(if (selected) ItemBg else Color.Transparent)
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) Icon(Icons.Filled.Check, "已选", tint = Purple, modifier = Modifier.size(18.dp))
        Text(label, color = if (selected) InkDark else InkSoft, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ColorPicker(selected: Long, onSelect: (Long) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PresetColors.forEach { c ->
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(Color(c))
                    .clickable { onSelect(c) },
                contentAlignment = Alignment.Center,
            ) {
                if (selected == c) {
                    Icon(Icons.Filled.Check, "已选", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun PersonaAvatar(name: String, colorHex: Long, size: Dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Color(colorHex)),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.take(1), color = Color.White, fontWeight = FontWeight.Bold)
    }
}

/**
 * M18：生成角色卡导出用的头像底图 PNG（纯色块 + 首字，无外部素材依赖）。
 * 返回临时文件路径，供 CharacterCardPng.embed 追加 chara 数据块后写出。
 */
private fun avatarPng(context: android.content.Context, colorHex: Long, name: String): File {
    val size = 256
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(colorHex)
    // 首字居中，白色加粗
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        isFakeBoldText = true
        textSize = 140f
        textAlign = android.graphics.Paint.Align.CENTER
    }
    val baseline = 0f // 占位，实际基线由 fontMetrics 计算
    val fm = paint.fontMetrics
    val x = size / 2f
    val y = size / 2f - (fm.ascent + fm.descent) / 2
    canvas.drawText(name.take(1).ifBlank { "?" }, x, y, paint)
    val file = File(context.cacheDir, "export_avatar_${System.nanoTime()}.png")
    bitmap.compress(Bitmap.CompressFormat.PNG, 100, file.outputStream())
    return file
}