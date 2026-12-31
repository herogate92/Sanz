package kr.s25.hanmadi

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

/** A separate preference file keeps the existing model, options and routines untouched. */
internal class SpaceStore(context: Context) {
    private val prefs = context.getSharedPreferences("my_spaces", Context.MODE_PRIVATE)
    private var raw = prefs.getString("spaces_v1", "[]")!!
    private val initial = runCatching { decode(raw) }
    var all = initial.getOrDefault(emptyList())
        private set
    val unreadable = initial.isFailure

    private fun decode(source: String): List<MySpace> {
        val array = JSONArray(source)
        require(array.length() <= MySpace.LIMIT)
        return List(array.length()) { index ->
            val s = array.getJSONObject(index)
            val tasks = s.getJSONArray("tasks")
            require(tasks.length() <= MySpace.TASK_LIMIT)
            MySpace(s.getString("name"), s.getInt("cover"), List(tasks.length()) { i ->
                val task = tasks.getJSONObject(i)
                SpaceTask(task.getString("title"), task.optString("date").takeIf(String::isNotBlank)?.let(LocalDate::parse),
                    task.optString("time").takeIf(String::isNotBlank)?.let(LocalTime::parse), task.getBoolean("done"))
            }, s.getString("id"))
        }.also { list -> require(list.distinctBy { it.id }.size == list.size) }
    }

    fun save(next: List<MySpace>): Boolean {
        // A stale activity must never overwrite a newer edit or a file it couldn't decode.
        if (unreadable || next.size > MySpace.LIMIT || prefs.getString("spaces_v1", "[]") != raw) return false
        val data = JSONArray()
        next.forEach { s ->
            val tasks = JSONArray()
            s.tasks.forEach { t ->
                tasks.put(JSONObject().put("title", t.title).put("done", t.done)
                    .put("date", t.date?.toString()).put("time", t.time?.toString()))
            }
            data.put(JSONObject().put("id", s.id).put("name", s.name).put("cover", s.cover).put("tasks", tasks))
        }
        raw = data.toString()
        prefs.edit().putString("spaces_v1", raw).apply()
        all = next
        return true
    }
}
