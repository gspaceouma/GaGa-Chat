package app.gagachat.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.gagachat.core.data.security.AppLockPolicy
import app.gagachat.core.data.security.AppLockTimeout

/**
 * App Lock (Master Spec §C — security).
 *
 * When the user enables App Lock we gate the whole UI behind the device
 * credential (PIN / pattern / password / biometric) using the platform
 * [KeyguardManager]. If the device has no secure credential, the gate remains
 * closed and directs the user to Android security settings; it never silently
 * disables the protection.
 *
 * The gate re-arms after the app has been in the background for longer than
 * [timeout]. The decision itself lives in [AppLockPolicy] so it can be unit
 * tested; this composable only feeds it timestamps from
 * [SystemClock.elapsedRealtime], which is monotonic and immune to the user
 * changing the wall clock.
 */
@Composable
fun AppLockGate(
    enabled: Boolean,
    timeout: AppLockTimeout = AppLockTimeout.IMMEDIATELY,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var unlocked by remember { mutableStateOf(!enabled) }
    var needsDeviceSecurity by remember { mutableStateOf(false) }
    // elapsedRealtime when the app last left the foreground, or null when we
    // have no trustworthy reference (cold start / process death).
    var backgroundedAt by remember { mutableStateOf<Long?>(null) }
    // Guards against re-locking during the very first ON_START of a cold launch,
    // which would otherwise stack a second credential prompt.
    var hasStartedOnce by remember { mutableStateOf(false) }

    LaunchedEffect(enabled) {
        unlocked = if (enabled) false else true
        needsDeviceSecurity = false
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(enabled, lifecycleOwner, timeout, needsDeviceSecurity) {
        if (!enabled) return@DisposableEffect onDispose { }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    backgroundedAt = SystemClock.elapsedRealtime()
                }
                Lifecycle.Event.ON_START -> {
                    if (hasStartedOnce) {
                        val lock = AppLockPolicy.shouldLock(
                            lastBackgroundedAt = backgroundedAt,
                            now = SystemClock.elapsedRealtime(),
                            timeout = timeout,
                        )
                        if (lock) unlocked = false
                    }
                    hasStartedOnce = true
                    val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                    if (needsDeviceSecurity && keyguard?.isDeviceSecure == true) {
                        needsDeviceSecurity = false
                        unlocked = false
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            needsDeviceSecurity = false
            unlocked = true
        } else {
            unlocked = false
        }
    }

    fun promptUnlock() {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (keyguard?.isDeviceSecure != true) {
            needsDeviceSecurity = true
            unlocked = false
            return
        }
        val intent = keyguard.createConfirmDeviceCredentialIntent(
            context.getString(app.gagachat.R.string.app_lock_title),
            context.getString(app.gagachat.R.string.app_lock_subtitle),
        )
        if (intent != null) {
            needsDeviceSecurity = false
            launcher.launch(intent)
        } else {
            // A missing platform credential intent is not permission to bypass App Lock.
            needsDeviceSecurity = true
            unlocked = false
        }
    }

    LaunchedEffect(enabled, unlocked, needsDeviceSecurity) {
        if (enabled && !unlocked && !needsDeviceSecurity) promptUnlock()
    }

    if (enabled && !unlocked) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = context.getString(app.gagachat.R.string.app_lock_title),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = if (needsDeviceSecurity) {
                        "Set a PIN, pattern or password on this device to use App Lock. GaGa stays locked until device security is enabled."
                    } else {
                        context.getString(app.gagachat.R.string.app_lock_subtitle)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Button(
                    onClick = {
                        if (needsDeviceSecurity) {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                            }
                        } else {
                            promptUnlock()
                        }
                    },
                ) {
                    Text(
                        text = if (needsDeviceSecurity) "Set up device screen lock"
                        else context.getString(app.gagachat.R.string.app_lock_unlock),
                    )
                }
            }
        }
    } else {
        content()
    }
}
