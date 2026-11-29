package com.ralvyathaya.airlock

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class DraftStore(context: Context) {
    private val directory = File(context.noBackupFilesDir, "drafts")

    data class Loaded(val drafts: List<Draft>, val unreadable: Boolean)

    fun load(): Loaded {
        var unreadable = false
        val drafts = directory.listFiles { file -> file.extension == "draft" }.orEmpty()
            .sortedByDescending(File::lastModified)
            .mapNotNull { path ->
                runCatching { read(path.nameWithoutExtension) }.getOrElse {
                    unreadable = true
                    null
                }
            }
        return Loaded(drafts, unreadable)
    }

    fun save(draft: Draft) {
        check(directory.isDirectory || directory.mkdirs())
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val iv = cipher.iv
        check(iv.size == IV_LENGTH)
        val ciphertext = cipher.doFinal(draft.toJson().toString().encodeToByteArray())
        val file = file(draft.id)
        val stream = file.startWrite()
        try {
            stream.write(iv)
            stream.write(ciphertext)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    fun delete(id: String) {
        val file = file(id)
        file.delete()
        check(!file.baseFile.exists())
    }

    private fun read(id: String): Draft {
        val bytes = file(id).readFully()
        check(bytes.size > IV_LENGTH)
        val iv = GCMParameterSpec(128, bytes, 0, IV_LENGTH)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key(), iv) }
        val json = JSONObject(cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH).decodeToString())
        val review = json.optJSONObject("review")?.let { value ->
            val replacements = value.getJSONArray("replacements")
            Review(value.getString("text"), List(replacements.length()) { index ->
                val match = replacements.getJSONObject(index)
                Replacement(match.getString("original"), match.getString("token"))
            })
        }
        return Draft(
            id = id,
            original = json.getString("original"),
            review = review,
            approved = json.getBoolean("approved"),
            pendingOwnerUid = json.getString("pendingOwnerUid").ifEmpty { null },
        )
    }

    private fun file(id: String): AtomicFile {
        require(UUID.fromString(id).toString() == id)
        return AtomicFile(File(directory, "$id.draft"))
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        return generator.generateKey()
    }

    private fun Draft.toJson(): JSONObject = JSONObject()
        .put("original", original)
        .put("approved", approved)
        .put("pendingOwnerUid", pendingOwnerUid.orEmpty())
        .put("review", review?.let { value ->
            val replacements = JSONArray()
            value.replacements.forEach { match ->
                replacements.put(JSONObject().put("original", match.original).put("token", match.token))
            }
            JSONObject().put("text", value.text).put("replacements", replacements)
        })

    private companion object {
        const val KEY = "airlock-drafts-v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
    }
}
