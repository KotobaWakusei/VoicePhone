package dev.ygkali.vocalchat.studio

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.ygkali.vocalchat.R
import kotlinx.coroutines.delay

@Composable
fun CallScreen(vm: StudioViewModel, onHangUp: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> vm.onMicPermissionResult(granted) }

    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            vm.startCall()
        } else {
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(vm.callActive) {
        while (vm.callActive) {
            delay(1000)
            vm.tickCallElapsed()
        }
    }

    val status = vm.callState?.resolve(resources) ?: stringResource(R.string.call_state_listening)
    val seconds = vm.callElapsedSec
    val time = "%02d:%02d".format(seconds / 60, seconds % 60)
    val subtitle = vm.callPartial ?: vm.callLastReply

    Surface(Modifier.fillMaxSize(), color = Color(0xFF101014)) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            // 状态文字淡入淡出，切换不生硬
            AnimatedContent(
                targetState = status,
                transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(350)) },
                label = "statusFade",
            ) { s ->
                Text(s, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            }
            Text(time, color = Color.White, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.weight(1f))
            // 呼吸光晕：约 3s 一轮，光圈外扩渐隐
            val halo = rememberInfiniteTransition(label = "callHalo")
            val haloScale by halo.animateFloat(
                initialValue = 1f,
                targetValue = 1.55f,
                animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "haloScale",
            )
            val haloAlpha by halo.animateFloat(
                initialValue = 0.30f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "haloAlpha",
            )
            val primary = MaterialTheme.colorScheme.primary
            val tertiary = MaterialTheme.colorScheme.tertiary
            Box(
                Modifier.size(112.dp)
                    .drawBehind {
                        drawCircle(primary.copy(alpha = haloAlpha), radius = size.minDimension / 2f * haloScale)
                    }
                    .clip(CircleShape).background(
                        Brush.verticalGradient(listOf(primary, tertiary))
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Face, null, Modifier.size(56.dp), tint = Color.White)
            }
            Spacer(Modifier.height(40.dp))
            CallWaveform(vm.callEnergy)
            Spacer(Modifier.weight(1f))
            Text(
                subtitle.orEmpty(),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedButton(
                    onClick = vm::toggleCallMute,
                    modifier = Modifier.weight(1f).height(52.dp),
                ) {
                    Text(stringResource(if (vm.callMuted) R.string.call_unmute else R.string.call_mute))
                }
                // 挂断键：按压缩放 + 主题 error 红
                val hangInteraction = remember { MutableInteractionSource() }
                val hangPressed by hangInteraction.collectIsPressedAsState()
                val hangScale by animateFloatAsState(if (hangPressed) 0.96f else 1f, label = "hangPress")
                Button(
                    onClick = onHangUp,
                    interactionSource = hangInteraction,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.weight(1f).height(52.dp).graphicsLayer {
                        scaleX = hangScale; scaleY = hangScale
                    },
                ) {
                    Text(stringResource(R.string.call_hangup))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun CallWaveform(energy: Float) {
    // 能量值平滑过渡，柱高不突跳
    val level by animateFloatAsState(energy.coerceIn(0f, 1f), tween(120), label = "callLevel")
    val baseHeight = 72.dp
    val minBar = 8.dp
    Row(
        Modifier.height(baseHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(7) { i ->
            val scale = 0.45f + ((i * 13) % 7) / 7f * 0.55f
            val height = (baseHeight * level * scale).coerceIn(minBar, baseHeight)
            Box(
                Modifier.width(5.dp).height(height).clip(RoundedCornerShape(3.dp))
                    .background(Color(0xFF7C4DFF))
            )
        }
    }
}