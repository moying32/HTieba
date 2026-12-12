package dev.hydrogen.tieba.data

import android.content.Context
import java.io.IOException

internal object AccountWritePolicy {
    private const val Key = "account_read_only"
    @Volatile private var preferences: android.content.SharedPreferences? = null

    fun initialize(context: Context) {
        preferences = context.getSharedPreferences("reading", Context.MODE_PRIVATE)
    }

    var readOnly: Boolean
        get() = preferences?.getBoolean(Key, false) ?: false
        set(value) { preferences?.edit()?.putBoolean(Key, value)?.apply() }

    fun isMutation(path: String): Boolean = path.startsWith("/c/c/") || path in setOf(
        "/mo/q/cooluploadpic", "/mo/q/chat/operateSpeech", "/c/s/msg/setRead",
    )

    fun requireWritable() {
        if (readOnly) throw IOException("全局只读模式已开启，可在社区与隐私设置中关闭")
    }
}
