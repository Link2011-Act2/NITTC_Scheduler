package jp.linkserver.nittcsc.ui

import android.content.SharedPreferences

/**
 * ファイルに書かない [SharedPreferences]。シミュレーションで、通常の案内記録の処理を実際の設定から切り離して使う。
 * プロセスが終われば消える。
 */
internal class InMemorySharedPreferences : SharedPreferences {
    private val values = mutableMapOf<String, Any?>()
    private val listeners = mutableSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

    @Synchronized override fun getAll(): Map<String, *> = values.toMap()
    @Synchronized override fun getString(key: String, defValue: String?): String? = values[key] as? String ?: defValue
    @Suppress("UNCHECKED_CAST")
    @Synchronized override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? =
        (values[key] as? Set<String>)?.toSet() ?: defValues
    @Synchronized override fun getInt(key: String, defValue: Int): Int = values[key] as? Int ?: defValue
    @Synchronized override fun getLong(key: String, defValue: Long): Long = values[key] as? Long ?: defValue
    @Synchronized override fun getFloat(key: String, defValue: Float): Float = values[key] as? Float ?: defValue
    @Synchronized override fun getBoolean(key: String, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue
    @Synchronized override fun contains(key: String): Boolean = key in values
    override fun edit(): SharedPreferences.Editor = Editor()
    @Synchronized override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        listeners += listener
    }
    @Synchronized override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        listeners -= listener
    }

    private inner class Editor : SharedPreferences.Editor {
        private val changes = mutableMapOf<String, Any?>()
        private var clear = false
        override fun putString(key: String, value: String?) = apply { changes[key] = value }
        override fun putStringSet(key: String, values: Set<String>?) = apply { changes[key] = values?.toSet() }
        override fun putInt(key: String, value: Int) = apply { changes[key] = value }
        override fun putLong(key: String, value: Long) = apply { changes[key] = value }
        override fun putFloat(key: String, value: Float) = apply { changes[key] = value }
        override fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
        override fun remove(key: String) = apply { changes[key] = null }
        override fun clear() = apply { clear = true }
        override fun commit(): Boolean { write(); return true }
        override fun apply() { write() }

        private fun write() {
            val changed: Set<String>
            val notify: List<SharedPreferences.OnSharedPreferenceChangeListener>
            synchronized(this@InMemorySharedPreferences) {
                if (clear) values.clear()
                changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
                changed = changes.keys.toSet()
                notify = listeners.toList()
            }
            changed.forEach { key -> notify.forEach { it.onSharedPreferenceChanged(this@InMemorySharedPreferences, key) } }
        }
    }
}
