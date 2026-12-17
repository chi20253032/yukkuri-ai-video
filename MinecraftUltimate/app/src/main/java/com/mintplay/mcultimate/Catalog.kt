package com.mintplay.mcultimate

import androidx.compose.ui.graphics.Color

/** One entry of the library: an episode or the BGM jukebox, each a bundled web asset. */
data class Episode(
    val id: String,
    val chip: String,
    val title: String,
    val minutes: String,
    val desc: String,
    val asset: String,
    val palette: List<Color>,
    val isSound: Boolean = false,
)

object Catalog {
    val episodes = listOf(
        Episode("p1", "PART 1", "はじめの一歩", "約20分", "木を切り、拠点を建て、夜を越え、鉄とダイヤを求めて洞窟へ。", "p1.html",
            listOf(Color(0xFF7CC0FF), Color(0xFF5FAE3A), Color(0xFF7A5232), Color(0xFF7D7D84))),
        Episode("p2", "PART 2", "ネザー編", "約20分", "ポータルを開き、ガストとブレイズを倒してエンダーパールを集める。", "p2.html",
            listOf(Color(0xFF3A0E10), Color(0xFF8A2A22), Color(0xFFFF7A2A), Color(0xFF4A1A3A))),
        Episode("p3", "PART 3", "エンド編", "約30分", "要塞を探してエンドへ。エンダードラゴンとの最終決戦。", "p3.html",
            listOf(Color(0xFF0B0716), Color(0xFFD9D6A0), Color(0xFF2A1840), Color(0xFFC070FF))),
        Episode("p4", "PART 4", "エンドシティとウィザー", "約60分", "外周の島、シュルカー、エリトラ飛行、拠点の拡張、ウィザー討伐とビーコン。", "p4.html",
            listOf(Color(0xFF120C1E), Color(0xFFC9B3D9), Color(0xFF9A6FB0), Color(0xFF62D0FF))),
        Episode("p5", "PART 5", "大冒険スペシャル", "約60分", "海底神殿、森の洋館、村の襲撃、古代都市のウォーデン、建築とリングレース。", "p5.html",
            listOf(Color(0xFF1A5D9A), Color(0xFF3AB0A0), Color(0xFF2B2016), Color(0xFF0B2A33))),
        Episode("p6", "PART 6", "深淵の門", "約120分", "古代都市に再潜入し、ウォーデン再戦。エコーの門を開いて深淵の三層へ。最後に待つのは深淵の主。", "p6.html",
            listOf(Color(0xFF0A0614), Color(0xFF7A4CFF), Color(0xFF2FD8D0), Color(0xFF1A1030))),
    )
    val sound = Episode("bgm", "BGM", "BGM集", "18曲", "シリーズの曲とパート5・パート6の新曲。", "bgm.html",
        listOf(Color(0xFF0B0E1A), Color(0xFF8EE060), Color(0xFF62D0FF), Color(0xFFFFB25A)), isSound = true)
    val all = episodes + sound
}

object Palette {
    val void = Color(0xFF070A0D)
    val solid = Color(0xFF0E1418)
    val raise = Color(0xFF151D22)
    val line = Color(0xFF23313A)
    val line2 = Color(0xFF34464F)
    val ink = Color(0xFFEEF3EE)
    val dim = Color(0xFF8FA3A2)
    val grass = Color(0xFF8EE060)
    val grassDark = Color(0xFF5FAE3A)
    val ion = Color(0xFF62D0FF)
    val gold = Color(0xFFFFD25A)
    val purple = Color(0xFFB07CFF)
}
