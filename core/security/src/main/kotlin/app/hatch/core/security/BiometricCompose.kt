package app.hatch.core.security

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.fragment.app.FragmentActivity
import javax.crypto.Cipher

/** Authorizes a Keystore cipher with a strong biometric, from UI code. */
fun interface Authorizer {
    suspend fun authorize(title: String, subtitle: String, cipher: Cipher): BiometricResult
}

@Composable
fun rememberAuthorizer(): Authorizer {
    val activity = LocalActivity.current as FragmentActivity
    return remember(activity) {
        Authorizer { title, subtitle, cipher -> BiometricGate.authorize(activity, title, subtitle, cipher) }
    }
}
