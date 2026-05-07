package com.signallock.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.nio.charset.StandardCharsets
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private const val usageLimitSeconds = 3600
private const val prefsName = "signal_lock_prefs"
private const val keyUsageSeconds = "usage_seconds"
private const val keyExpired = "expired"
private const val keyLastKeyId = "last_key_id"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            SignalLockTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Color.Transparent) {
                    SignalLockApp()
                }
            }
        }
    }
}

@Composable
private fun SignalLockApp() {
    val context = LocalContext.current
    val repository = remember { SignalLockRepository(context) }

    var state by remember { mutableStateOf(repository.loadState()) }
    var activationKey by rememberSaveable { mutableStateOf("") }
    var simulateCellular by rememberSaveable { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf("Enable cellular mode and start a protected session.") }

    val hasCellular = remember(simulateCellular, state.running) {
        simulateCellular || isOnCellularNetwork(context)
    }

    DisposableEffect(Unit) {
        onDispose {
            if (state.running) {
                repository.saveState(state.copy(running = false))
            }
        }
    }

    LaunchedEffect(state.running) {
        while (state.running) {
            delay(1000)
            val nextUsage = state.usageSeconds + 1
            if (nextUsage >= usageLimitSeconds) {
                state = state.copy(
                    usageSeconds = usageLimitSeconds,
                    expired = true,
                    running = false
                )
                repository.saveState(state)
                message = "Usage limit reached. The app is now locked."
            } else {
                state = state.copy(usageSeconds = nextUsage)
                repository.saveState(state)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0E403B), Color(0xFF12302E), Color(0xFFF2E9DA))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            HeaderCard()

            StatusCard(
                usageSeconds = state.usageSeconds,
                running = state.running,
                expired = state.expired,
                hasCellular = hasCellular
            )

            ControlCard(
                hasCellular = hasCellular,
                simulateCellular = simulateCellular,
                onSimulateCellularChange = { simulateCellular = it },
                running = state.running,
                expired = state.expired,
                onStart = {
                    if (!hasCellular) {
                        message = "Cellular data is required before the session can start."
                    } else if (state.expired) {
                        message = "This build is locked. Reactivate it first."
                    } else {
                        state = state.copy(running = true)
                        repository.saveState(state)
                        message = "Protected session started."
                    }
                },
                onStop = {
                    state = state.copy(running = false)
                    repository.saveState(state)
                    message = "Session paused."
                }
            )

            if (state.expired) {
                LockedCard(
                    activationKey = activationKey,
                    onActivationKeyChange = { activationKey = it },
                    onActivate = {
                        val result = ActivationValidator.validate(activationKey)
                        if (result is ActivationResult.Success) {
                            state = SignalLockState(
                                usageSeconds = 0,
                                expired = false,
                                running = false,
                                lastKeyId = result.keyId
                            )
                            repository.saveState(state)
                            activationKey = ""
                            message = "Reactivated. You can start a new cellular session."
                        } else if (result is ActivationResult.Error) {
                            message = result.reason
                        }
                    },
                    lastKeyId = state.lastKeyId
                )
            } else {
                PolicyCard()
            }

            AnimatedVisibility(
                visible = message.isNotBlank(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                MessageCard(message = message)
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun HeaderCard() {
    GlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "SignalLock",
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "A modern Android prototype for cellular-only access, 1-hour runtime control, and signed key reactivation.",
                color = Color(0xFFD9EEE9),
                lineHeight = 22.sp
            )
        }
    }
}

@Composable
private fun StatusCard(
    usageSeconds: Int,
    running: Boolean,
    expired: Boolean,
    hasCellular: Boolean
) {
    val remaining = (usageLimitSeconds - usageSeconds).coerceAtLeast(0)
    val status = when {
        expired -> "Locked"
        running -> "Session active"
        hasCellular -> "Ready"
        else -> "Waiting for cellular"
    }

    GlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(text = "Runtime Status", color = Color.White.copy(alpha = 0.9f), fontWeight = FontWeight.SemiBold)
            Text(text = status, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                MetricChip(label = "Remaining", value = formatDuration(remaining), modifier = Modifier.weight(1f))
                MetricChip(label = "Used", value = formatDuration(usageSeconds), modifier = Modifier.weight(1f))
            }
            Text(
                text = if (hasCellular) "Cellular path available." else "No cellular network detected. Use mobile data or enable simulation.",
                color = Color(0xFFD9EEE9)
            )
        }
    }
}

@Composable
private fun ControlCard(
    hasCellular: Boolean,
    simulateCellular: Boolean,
    onSimulateCellularChange: (Boolean) -> Unit,
    running: Boolean,
    expired: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    AppCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Session Controls", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Simulate cellular data", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Useful for demos if your device is not currently on mobile data.",
                        color = Color(0xFF59666E),
                        lineHeight = 18.sp
                    )
                }
                Switch(checked = simulateCellular, onCheckedChange = onSimulateCellularChange)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onStart,
                    enabled = hasCellular && !expired && !running,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F6A61))
                ) {
                    Text("Start")
                }
                Button(
                    onClick = onStop,
                    enabled = running,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF334155))
                ) {
                    Text("Pause")
                }
            }
        }
    }
}

@Composable
private fun LockedCard(
    activationKey: String,
    onActivationKeyChange: (String) -> Unit,
    onActivate: () -> Unit,
    lastKeyId: String?
) {
    AppCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Reactivation Required", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "The app exceeded one hour of active use and has locked itself. Enter a signed activation key to reset the build.",
                color = Color(0xFF59666E),
                lineHeight = 20.sp
            )
            Text(
                text = "Last key: ${lastKeyId ?: "None"}",
                color = Color(0xFF7C2D12),
                fontWeight = FontWeight.Medium
            )
            OutlinedTextField(
                value = activationKey,
                onValueChange = onActivationKeyChange,
                modifier = Modifier.fillMaxWidth(),
                minLines = 5,
                shape = RoundedCornerShape(18.dp),
                label = { Text("Activation key") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None)
            )
            Button(
                onClick = onActivate,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F6A61))
            ) {
                Text("Activate build")
            }
        }
    }
}

@Composable
private fun PolicyCard() {
    AppCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Protection Policy", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            PolicyRow("Runs only on cellular data or demo simulation mode")
            PolicyRow("Counts only active app session time")
            PolicyRow("Locks itself after 60 minutes")
            PolicyRow("Requires a signed key after lockout")
        }
    }
}

@Composable
private fun MessageCard(message: String) {
    AppCard(background = Color(0xFFF8EFE2)) {
        Text(text = message, color = Color(0xFF7C2D12), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun PolicyRow(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(Color(0xFF0F6A61), CircleShape)
        )
        Text(text = text, color = Color(0xFF334155))
    }
}

@Composable
private fun MetricChip(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.12f)),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, color = Color(0xFFD9EEE9), fontSize = 12.sp)
            Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
    }
}

@Composable
private fun GlassCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.1f)),
        shape = RoundedCornerShape(28.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp), content = content)
    }
}

@Composable
private fun AppCard(
    background: Color = Color(0xFFFFFBF5),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = background),
        shape = RoundedCornerShape(28.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp), content = content)
    }
}

private data class SignalLockState(
    val usageSeconds: Int,
    val expired: Boolean,
    val running: Boolean,
    val lastKeyId: String?
)

private class SignalLockRepository(context: Context) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun loadState(): SignalLockState {
        return SignalLockState(
            usageSeconds = prefs.getInt(keyUsageSeconds, 0),
            expired = prefs.getBoolean(keyExpired, false),
            running = false,
            lastKeyId = prefs.getString(keyLastKeyId, null)
        )
    }

    fun saveState(state: SignalLockState) {
        prefs.edit()
            .putInt(keyUsageSeconds, state.usageSeconds)
            .putBoolean(keyExpired, state.expired)
            .putString(keyLastKeyId, state.lastKeyId)
            .apply()
    }
}

private sealed interface ActivationResult {
    data class Success(val keyId: String) : ActivationResult
    data class Error(val reason: String) : ActivationResult
}

private object ActivationValidator {
    private const val appVersion = "1.0"
    private const val activationSecret = "replace-this-on-server"

    fun validate(token: String): ActivationResult {
        val trimmed = token.trim()
        if (!trimmed.contains(".")) {
            return ActivationResult.Error("Key format is invalid.")
        }

        val parts = trimmed.split(".", limit = 2)
        val payloadPart = parts[0]
        val signaturePart = parts[1]
        val expectedSignature = hmacHex(activationSecret, payloadPart)

        if (signaturePart != expectedSignature) {
            return ActivationResult.Error("Key signature is invalid.")
        }

        return try {
            val json = String(Base64.decode(payloadPart, Base64.URL_SAFE), StandardCharsets.UTF_8)
            val version = Regex("\"version\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1)
            val purpose = Regex("\"purpose\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1)
            val keyId = Regex("\"keyId\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1) ?: UUID.randomUUID().toString()
            val expiresAt = Regex("\"expiresAt\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull()

            when {
                purpose != "reactivate" -> ActivationResult.Error("Key purpose is not supported.")
                version != appVersion -> ActivationResult.Error("Key version does not match this build.")
                expiresAt != null && System.currentTimeMillis() / 1000 > expiresAt -> ActivationResult.Error("Key has expired.")
                else -> ActivationResult.Success(keyId)
            }
        } catch (_: Exception) {
            ActivationResult.Error("Key payload could not be decoded.")
        }
    }

    private fun hmacHex(secret: String, payload: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        val keySpec = SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256")
        mac.init(keySpec)
        return mac.doFinal(payload.toByteArray(StandardCharsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}

private fun isOnCellularNetwork(context: Context): Boolean {
    val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val capabilities = connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork) ?: return false
    return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
}

private fun formatDuration(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "${minutes}m ${seconds}s"
}

@Composable
private fun SignalLockTheme(content: @Composable () -> Unit) {
    MaterialTheme(content = content)
}
