package com.nodeflow.vpn.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class LocalStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "library.v1"))
    private val json = Json { encodeDefaults = true }
    private val alias = "nodeflow.library.v1"
    private val keyStore by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }

    private fun key() = keyStore.getKey(alias, null) as SecretKey?

    private fun newKey() = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
        init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        generateKey()
    }

    fun read(): Library {
        val data = try {
            file.readFully()
        } catch (e: FileNotFoundException) {
            if (file.baseFile.exists()) throw e
            return Library()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, checkNotNull(key()), GCMParameterSpec(128, data, 0, 12))
        val clear = cipher.doFinal(data, 12, data.size - 12)
        return json.decodeFromString<Library>(clear.decodeToString())
    }

    fun write(library: Library) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val secret = key() ?: run {
            check(!file.baseFile.exists())
            newKey()
        }
        cipher.init(Cipher.ENCRYPT_MODE, secret)
        val encrypted = cipher.iv + cipher.doFinal(json.encodeToString(library).toByteArray())
        val stream = file.startWrite()
        try {
            stream.write(encrypted)
            stream.fd.sync()
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
        // A remote change must never outlive the only local copy of its private key.
        check(file.readFully().contentEquals(encrypted))
    }
}
