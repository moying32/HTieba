package dev.hydrogen.tieba.data

import java.io.InputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONArray
import org.json.JSONObject

internal data class PortableDraft(val target: String, val text: String, val forum: String = "", val title: String = "") {
    val post get() = target == "publish"
    fun storageKey(owner: String) = if (post) "publish:$owner" else "$owner:$target"
    fun storedValue(owner: String) = if (post) PublishingDraft(owner, forum, title, text).encode() else text

    fun validate() {
        require(text.length <= 10000 && title.length <= 90 && forum.length <= 50)
        require(text.isNotBlank() || title.isNotBlank())
        if (!post) require(forum.isEmpty() && title.isEmpty() && validTarget(target))
    }

    companion object {
        private val reply = Regex("[1-9][0-9]{0,18}:(?:[1-9][0-9]{0,18}(?::[1-9][0-9]{0,18})?)?")
        fun validTarget(value: String) = reply.matches(value) && value.split(':').all { it.isEmpty() || it.toLongOrNull() != null }
    }
}

internal data class PrivateBackup(val owner: String, val drafts: List<PortableDraft>, val conversations: JSONArray?)

internal fun collectDrafts(owner: String, prefs: Map<String, *>): List<PortableDraft> {
    require(owner.isNotBlank() && owner != "guest")
    return prefs.mapNotNull { (key, raw) ->
        if (raw !is String || raw.isBlank() || !key.startsWith("draft:")) return@mapNotNull null
        val id = key.removePrefix("draft:")
        if (prefs["draft_uncertain:$id"] == true || prefs.containsKey("draft_images:$id")) return@mapNotNull null
        when {
            id == "publish:$owner" -> {
                val post = PublishingDraft.decode(owner, raw, "")
                if (post.uncertain || post.images.isNotEmpty() || (post.text.isBlank() && post.title.isBlank())) null
                else PortableDraft("publish", post.text, post.forum, post.title)
            }
            id.startsWith("$owner:") && PortableDraft.validTarget(id.removePrefix("$owner:")) ->
                PortableDraft(id.removePrefix("$owner:"), raw)
            else -> null
        }
    }
}

internal fun PrivateBackup.missingDrafts(current: String, prefs: Map<String, *>): Map<String, String> {
    require(owner == current && current.isNotBlank() && current != "guest")
    return buildMap {
        for (draft in drafts) {
            draft.validate()
            val key = draft.storageKey(owner)
            if (prefs.containsKey("draft:$key") || prefs.containsKey("draft_images:$key") || prefs["draft_uncertain:$key"] == true) continue
            put("draft:$key", draft.storedValue(owner))
        }
    }
}

/** Password, salt, and nonce are independent of account authentication. Only the encrypted payload contains the owner. */
internal object PrivateBackupCodec {
    private val magic = "HTIEBA-PRIVATE-1\n".toByteArray()
    private const val Limit = 8 * 1024 * 1024
    private const val SaltSize = 16
    private const val NonceSize = 12
    private val headerLength = magic.size + SaltSize + NonceSize

    private fun cipher(mode: Int, header: ByteArray, password: CharArray): Cipher {
        require(password.size in 10..128 && password.any { !it.isWhitespace() })
        val spec = PBEKeySpec(password, header.copyOfRange(magic.size, magic.size + SaltSize), 600000, 256)
        val key = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
            finally { spec.clearPassword() }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, header, headerLength - NonceSize, NonceSize))
                updateAAD(header)
            }
        } finally { key.fill(0) }
    }

    fun encode(data: PrivateBackup, password: CharArray): ByteArray {
        require(data.owner.isNotBlank() && data.owner != "guest" && data.drafts.size <= 1000)
        val rows = JSONArray()
        data.drafts.forEach { draft ->
            draft.validate()
            rows.put(JSONObject().put("target", draft.target).put("text", draft.text)
                .put("forum", draft.forum).put("title", draft.title))
        }
        val plain = JSONObject().put("owner", data.owner).put("drafts", rows)
            .put("conversations", data.conversations).toString().toByteArray()
        try {
            require(plain.size + headerLength + 16 <= Limit)
            val header = magic + ByteArray(SaltSize + NonceSize).also { SecureRandom().nextBytes(it) }
            return header + cipher(Cipher.ENCRYPT_MODE, header, password).doFinal(plain)
        } finally { plain.fill(0) }
    }

    fun read(input: InputStream, password: CharArray, owner: String): PrivateBackup {
        val bytes = input.backupBytes(Limit)
        require(bytes.size > headerLength + 16 && bytes.copyOf(magic.size).contentEquals(magic))
        val plain = cipher(Cipher.DECRYPT_MODE, bytes.copyOf(headerLength), password)
            .doFinal(bytes, headerLength, bytes.size - headerLength)
        val root = try { backupJson(plain) } finally { plain.fill(0) }
        root.onlyKeys("owner", "drafts", "conversations")
        require(owner.isNotBlank() && owner != "guest" && root.get("owner") == owner)
        val drafts = root.rows("drafts", 1000).map { row ->
            row.onlyKeys("target", "text", "forum", "title")
            PortableDraft(row.stringField("target", 60), row.stringField("text", 10000),
                row.stringField("forum", 50), row.stringField("title", 90)).also { it.validate() }
        }
        require(drafts.distinctBy { it.target }.size == drafts.size)
        val chats = if (root.has("conversations")) root.getJSONArray("conversations") else null
        require((chats?.length() ?: 0) <= 100)
        return PrivateBackup(owner, drafts, chats)
    }
}
