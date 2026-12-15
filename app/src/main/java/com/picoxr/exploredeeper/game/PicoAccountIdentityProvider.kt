package com.picoxr.exploredeeper.game

import android.content.Context
import android.provider.Settings
import com.pico.pps.sdk.auth.PicoSignInClient
import com.pico.pps.sdk.base.MatrixResult
import com.pico.pps.sdk.base.OnFailureListener
import com.pico.pps.sdk.base.OnSuccessListener
import com.bytedance.pico.matrix.proto.v2.GetCurrentOpenUserInfoResponse
import java.security.MessageDigest

data class PlayerIdentity(
    val userId: String,
    val displayName: String,
    val avatarUrl: String = "",
    val source: IdentitySource,
)

enum class IdentitySource { PICO_ACCOUNT, GUEST }

interface AccountIdentityProvider {
    fun load(onResult: (PlayerIdentity) -> Unit)
}

class PicoAccountIdentityProvider(private val context: Context) : AccountIdentityProvider {
    override fun load(onResult: (PlayerIdentity) -> Unit) {
        val fallback = guestIdentity(context)
        runCatching {
            if (!PicoSignInClient.getApiAvailableChecker(context).isGetUserInfoAvailable) {
                onResult(fallback)
                return
            }
            PicoSignInClient.getSignInClient(context).getUserInfo()
                .addOnSuccessListener(object : OnSuccessListener<GetCurrentOpenUserInfoResponse> {
                    override fun onSuccess(result: MatrixResult<GetCurrentOpenUserInfoResponse>) {
                        val user = result.data?.loginUser
                        val id = user?.openUid.orEmpty()
                        val name = user?.displayName.orEmpty().trim()
                        if (result.isSuccess() && id.isNotBlank() && name.isNotBlank()) {
                            onResult(PlayerIdentity(id, name, user?.avatarUrl.orEmpty(), IdentitySource.PICO_ACCOUNT))
                        } else {
                            onResult(fallback)
                        }
                    }
                })
                .addOnFailureListener(object : OnFailureListener {
                    override fun onFailure(exception: Exception) = onResult(fallback)
                })
        }.onFailure { onResult(fallback) }
    }

    companion object {
        internal fun guestIdentity(context: Context): PlayerIdentity {
            val source = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
                ?: context.packageName
            val suffix = MessageDigest.getInstance("SHA-256").digest(source.toByteArray())
                .take(3).joinToString("") { "%02X".format(it) }
            return PlayerIdentity("guest-$suffix", "游客-$suffix", source = IdentitySource.GUEST)
        }
    }
}
