package dev.hydrogen.tieba.ui

import dev.hydrogen.tieba.data.ChatMessage
import dev.hydrogen.tieba.data.ChatRoom
import dev.hydrogen.tieba.data.Person
import dev.hydrogen.tieba.data.onlyKeys
import dev.hydrogen.tieba.data.rows
import dev.hydrogen.tieba.data.stringField
import org.json.JSONArray
import org.json.JSONObject

/** Text archive. Never import permissions, media URLs, pending sends or remote sync cursors. */
internal object ConversationBackup {
    fun export(items: List<Conversation>): JSONArray = JSONArray().apply {
        items.take(100).forEach { chat ->
            val messages = JSONArray()
            val recalled = chat.messages.flatMap { it.recalledIds }.toSet()
            chat.messages.takeLast(400).filter { !it.revoked && it.id !in recalled && it.text.isNotBlank() &&
                !it.id.startsWith("ack:") }.forEach { message ->
                messages.put(JSONObject().put("id", message.id).put("sender", message.senderId)
                    .put("name", message.person.name).put("time", message.time).put("text", message.text))
            }
            if (messages.length() > 0) put(JSONObject().put("id", chat.id).put("group", chat.room != null)
                .put("name", chat.person.name).put("messages", messages))
        }
    }

    fun read(rows: JSONArray?): List<Conversation> {
        if (rows == null) return emptyList()
        require(rows.length() <= 100)
        return List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            row.onlyKeys("id", "group", "name", "messages")
            val id = row.stringField("id", 19)
            require(id.toLongOrNull()?.let { it > 0 && it.toString() == id } == true)
            val name = row.stringField("name", 256)
            val group = row.get("group") as Boolean
            val messages = row.rows("messages", 400).map { message ->
                message.onlyKeys("id", "sender", "name", "time", "text")
                val sender = message.stringField("sender", 64)
                val key = message.stringField("id", 128)
                val time = (message.get("time") as Number).toLong()
                require(key.isNotBlank() && !key.startsWith("ack:") && time in 0..253402300799L)
                ChatMessage(key, sender, message.stringField("text", 65536), time, 1,
                    Person(sender, message.stringField("name", 256)))
            }
            require(messages.isNotEmpty() && messages.distinctBy { it.senderId to it.id }.size == messages.size)
            Conversation(id, Person(id, name), if (group) ChatRoom(id, name) else null, messages, seen = messages.maxOf { it.time })
        }.also { require(it.distinctBy(Conversation::key).size == it.size) }
    }

    fun storedChats(root: JSONObject): List<Conversation> =
        if (root.length() == 0) emptyList() else ChatStorage.decodeForBackup(root.getJSONArray("conversations"))

    fun appendMissing(raw: String, incoming: List<Conversation>): Pair<String?, List<Conversation>> {
        val root = JSONObject(raw)
        val additions = missing(storedChats(root), incoming)
        if (additions.isEmpty()) return null to emptyList()
        val rows = root.optJSONArray("conversations") ?: JSONArray()
        val encoded = ChatStorage.encode(additions)
        for (index in 0 until encoded.length()) rows.put(encoded.getJSONObject(index))
        return root.put("conversations", rows).toString() to additions
    }

    fun missing(current: List<Conversation>, incoming: List<Conversation>): List<Conversation> {
        val existing = current.mapTo(hashSetOf(), Conversation::key)
        return incoming.filter { existing.add(it.key) }.take((100 - current.size).coerceAtLeast(0))
    }
}
