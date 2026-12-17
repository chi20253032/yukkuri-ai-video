package com.mintplay.mcultimate.engine

/** Block ids and per-block tables, transcribed from the episode engine (same ids, same atlas tiles). */
object B {
    const val AIR = 0; const val GRASS = 1; const val DIRT = 2; const val STONE = 3; const val SAND = 4; const val WATER = 5
    const val LOG = 6; const val LEAVES = 7; const val PLANKS = 8; const val COBBLE = 9; const val COAL = 10; const val IRON = 11
    const val DIAMOND = 12; const val GLASS = 13; const val LAMP = 14; const val CRAFT = 15; const val FURN = 16; const val BOOK = 17
    const val WOOLR = 18; const val WOOLW = 19; const val CHEST = 20; const val OBS = 21; const val NETH = 22; const val LAVA = 23
    const val GLOW = 24; const val SOUL = 25; const val NBR = 26; const val PORTAL = 27; const val GOLDORE = 28; const val ENDSTONE = 29
    const val SBRICK = 30; const val FRAME = 31; const val FRAMEEYE = 32; const val ENDPORTAL = 33; const val BEDROCK = 34; const val EGG = 35
    const val PURPUR = 36; const val PURPURP = 37; const val ENDROD = 38; const val CHORUS = 39; const val CFLOWER = 40; const val PGLASS = 41
    const val WSKULL = 42; const val BEACON = 43; const val IRONB = 44; const val FARML = 45; const val WHEAT = 46; const val HAY = 47
    const val GOLDB = 48; const val DIAMB = 49; const val EMERB = 50; const val BRICK = 51; const val QUARTZ = 52; const val PRISM = 53
    const val PRISBR = 54; const val DARKPR = 55; const val SEALAN = 56; const val SPONGE = 57; const val GRAVEL = 58; const val CLAY = 59
    const val CORT = 60; const val CORB = 61; const val CORU = 62; const val CORF = 63; const val CORH = 64; const val DEEP = 65
    const val DEEPBR = 66; const val DEEPTL = 67; const val SCULK = 68; const val SOULL = 69; const val REINF = 70; const val DOAK = 71
    const val DLOG = 72; const val SHRIEK = 73; const val SENSOR = 74; const val CARPB = 75
    const val ABYSSP = 76; const val ECHO = 77; const val VOIDST = 78; const val VOIDBR = 79; const val SCULKV = 80; const val LIGHTP = 81
    const val MURAL1 = 82; const val MURAL2 = 83; const val MURAL3 = 84; const val MURAL4 = 85; const val THRONE = 86; const val CRACK = 87

    val SOLID: IntArray
    val TRANSP: IntArray
    /** [top, side, bottom] atlas tile per block id. */
    val FACE: Array<IntArray?>
    val EMIT: DoubleArray

    init {
        val solid = mutableListOf(0,1,1,1,1,0,1,1,1,1,1,1,1,1,1,1,1,1,1,1,1)
        val transp = mutableListOf(1,0,0,0,0,1,0,1,0,0,0,0,0,1,0,0,0,0,0,0,0)
        val face = mutableListOf<IntArray?>(null, intArrayOf(0,1,2), intArrayOf(2,2,2), intArrayOf(3,3,3), intArrayOf(4,4,4), intArrayOf(5,5,5),
            intArrayOf(7,6,7), intArrayOf(8,8,8), intArrayOf(9,9,9), intArrayOf(10,10,10), intArrayOf(11,11,11), intArrayOf(12,12,12),
            intArrayOf(13,13,13), intArrayOf(14,14,14), intArrayOf(15,15,15), intArrayOf(16,17,9), intArrayOf(19,18,19), intArrayOf(9,20,9),
            intArrayOf(21,21,21), intArrayOf(22,22,22), intArrayOf(23,23,23))
        solid += listOf(1,1,1,1,1,1,0,1,1,1,1,1,0,1,1); transp += listOf(0,0,0,0,0,0,1,0,0,0,0,0,1,0,0)
        for (t in 24..38) face += intArrayOf(t, t, t)
        solid += listOf(1,1,1,1,1,1,1,1,1,1,0,1,1,1,1,1,1); transp += listOf(0,0,0,0,0,1,0,0,0,0,1,0,0,0,0,0,0)
        for (fi in 36..52) face += intArrayOf(fi + 3, fi + 3, fi + 3)
        face[37] = intArrayOf(39,40,39); face[45] = intArrayOf(48,2,2); face[47] = intArrayOf(51,50,51)
        face[48] = intArrayOf(52,52,52); face[49] = intArrayOf(53,53,53); face[50] = intArrayOf(54,54,54); face[51] = intArrayOf(55,55,55); face[52] = intArrayOf(56,56,56)
        for (nb5 in 53..75) { solid += 1; transp += 0 }
        while (face.size <= 75) face += null
        val p5 = mapOf(53 to intArrayOf(57,57,57), 54 to intArrayOf(58,58,58), 55 to intArrayOf(59,59,59), 56 to intArrayOf(60,60,60), 57 to intArrayOf(61,61,61),
            58 to intArrayOf(62,62,62), 59 to intArrayOf(63,63,63), 60 to intArrayOf(64,64,64), 61 to intArrayOf(65,65,65), 62 to intArrayOf(66,66,66),
            63 to intArrayOf(67,67,67), 64 to intArrayOf(68,68,68), 65 to intArrayOf(69,69,69), 66 to intArrayOf(70,70,70), 67 to intArrayOf(71,71,71),
            68 to intArrayOf(72,72,72), 69 to intArrayOf(74,74,74), 70 to intArrayOf(75,75,75), 71 to intArrayOf(76,76,76), 72 to intArrayOf(77,78,77),
            73 to intArrayOf(79,80,69), 74 to intArrayOf(81,82,69), 75 to intArrayOf(83,83,83))
        for ((k, v) in p5) face[k] = v
        // PART 6: ids 76..87 on tiles 84..95 (76 = the abyss portal: not solid, see-through)
        for (k in 76..87) { solid += if (k == 76) 0 else 1; transp += if (k == 76) 1 else 0; face += intArrayOf(k + 8, k + 8, k + 8) }
        // JS arrays read past their end give undefined: treat as not solid / not transparent
        while (solid.size < 256) solid += 0
        while (transp.size < 256) transp += 0
        SOLID = solid.toIntArray(); TRANSP = transp.toIntArray(); FACE = face.toTypedArray()
        val e = DoubleArray(256)
        e[38] = 1.0; e[43] = 1.0; e[40] = .25; e[14] = 1.0; e[23] = 1.0; e[24] = 1.0; e[27] = .9; e[33] = .7; e[35] = .35
        e[56] = 1.0; e[69] = 1.0; e[68] = .22; e[73] = .35; e[74] = .45
        e[76] = .75; e[77] = .5; e[80] = .6; e[81] = 1.0; e[82] = .18; e[83] = .18; e[84] = .18; e[85] = .18; e[86] = .12; e[87] = .7
        EMIT = e
    }
}
