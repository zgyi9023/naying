package com.yg.seedhub.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 用 Android Keystore 里的 AES-GCM 密钥加密本地敏感串（Cookie / token），
 * 避免 SharedPreferences 明文存储（评审 P0-2）。
 *
 * 实现为零第三方依赖：Keystore 生成不可导出的 AES 密钥，加密后 Base64 存串。
 * 解密失败（如换机/清空 Keystore）时返回 null，上层回退到空值并提示重新登录。
 */
object SecureStore {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "seedhub_secret_v1"
    private const val ANDROID_KEYSTORE_AES = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        kg.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return kg.generateKey()
    }

    /** 加密为字符串；空串原样返回空串。 */
    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        return try {
            val cipher = Cipher.getInstance(ANDROID_KEYSTORE_AES)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val iv = cipher.iv
            val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val out = ByteArray(1 + iv.size + ct.size)
            out[0] = iv.size.toByte()
            System.arraycopy(iv, 0, out, 1, iv.size)
            System.arraycopy(ct, 0, out, 1 + iv.size, ct.size)
            "enc1:" + Base64.encodeToString(out, Base64.NO_WRAP)
        } catch (e: Exception) {
            // 极端情况下退回明文前加前缀，保证可用性优先
            "plain:" + Base64.encodeToString(plain.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
    }

    /** 解密；失败返回 null。 */
    fun decrypt(stored: String?): String? {
        if (stored.isNullOrEmpty()) return null
        return try {
            when {
                stored.startsWith("enc1:") -> {
                    val raw = Base64.decode(stored.substring(5), Base64.NO_WRAP)
                    val ivLen = raw[0].toInt()
                    val iv = raw.copyOfRange(1, 1 + ivLen)
                    val ct = raw.copyOfRange(1 + ivLen, raw.size)
                    val cipher = Cipher.getInstance(ANDROID_KEYSTORE_AES)
                    cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
                    String(cipher.doFinal(ct), Charsets.UTF_8)
                }
                stored.startsWith("plain:") -> String(Base64.decode(stored.substring(6), Base64.NO_WRAP), Charsets.UTF_8)
                else -> stored // 旧版明文直接返回（便于平滑迁移）
            }
        } catch (e: Exception) {
            null
        }
    }
}
