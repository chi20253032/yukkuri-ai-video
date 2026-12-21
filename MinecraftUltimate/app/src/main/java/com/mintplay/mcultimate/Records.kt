package com.mintplay.mcultimate

import android.content.Context

/** Viewing records and achievements, kept on the device only. */
class Records(ctx: Context) {
    private val sp = ctx.getSharedPreferences("records", Context.MODE_PRIVATE)
    private val res = ctx.getSharedPreferences("native_resume", Context.MODE_PRIVATE)
    class Ach(val id: String, val name: String, val how: String, val goal: Int, val now: (Records) -> Int)

    val watched get() = sp.getInt("watch", 0)
    val photos get() = sp.getInt("photos", 0)
    val bosses: List<String> get() = sp.getString("bosses", "")!!.split('\n').filter { it.isNotEmpty() }
    fun done(id: String) = res.getBoolean("done_$id", false)
    val doneCount get() = Catalog.episodes.count { done(it.id) }

    fun addWatch(sec: Int) = sp.edit().putInt("watch", watched + sec).apply()
    fun addPhoto() = sp.edit().putInt("photos", photos + 1).apply()
    fun flag(k: String) { if (!sp.getBoolean(k, false)) sp.edit().putBoolean(k, true).apply() }
    fun has(k: String) = sp.getBoolean(k, false)
    fun addBoss(name: String) { val b = bosses; if (name !in b) sp.edit().putString("bosses", (b + name).joinToString("\n")).apply() }

    fun unlocked(a: Ach) = has("a_" + a.id)
    /** Marks newly reached achievements and returns them. */
    fun check(): List<Ach> = ALL.filter { !unlocked(it) && it.now(this) >= it.goal }.onEach { flag("a_" + it.id) }

    companion object {
        val ALL: List<Ach> = listOf(
            Ach("start", "冒険のはじまり", "動画を1分見る", 60) { it.watched },
            Ach("h1", "夢中", "合計1時間見る", 3600) { it.watched }, Ach("h5", "常連さん", "合計5時間見る", 18000) { it.watched },
        ) + Catalog.episodes.map { e -> Ach("d_" + e.id, "${e.title} 完走", "${e.chip} を最後まで再生する", 1) { r -> if (r.done(e.id)) 1 else 0 } } + listOf(
            Ach("all", "すべての冒険を見届けた", "全パートを最後まで再生する", Catalog.episodes.size) { it.doneCount },
            Ach("b1", "討伐の目撃者", "ボスが倒れる瞬間を見る", 1) { it.bosses.size }, Ach("b5", "ボス図鑑", "5種類のボスの最期を見る", 5) { it.bosses.size },
            Ach("p1", "はじめての一枚", "フォトモードで撮影する", 1) { it.photos }, Ach("p10", "カメラマン", "写真を10枚撮る", 10) { it.photos },
            Ach("cam", "別の視点", "自由カメラを使う", 1) { if (it.has("freecam")) 1 else 0 },
            Ach("scene", "名場面コレクター", "名場面集から再生する", 1) { if (it.has("scene")) 1 else 0 },
        )
        fun time(s: Int) = if (s >= 3600) "${s / 3600}時間${s / 60 % 60}分" else "${s / 60}分"
    }
}
