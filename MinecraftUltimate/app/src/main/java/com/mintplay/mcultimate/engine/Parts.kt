package com.mintplay.mcultimate.engine

import org.json.JSONObject

/** The one list of native episodes. tools/port/register.py adds a line here when a new part arrives. */
object Parts {
    const val LAST = 6
    fun make(pn: Int, w: World, g: JSONObject, f: Fx): Sim = when (pn) {
        2 -> Part2(w, g, f)
        3 -> Part3(w, g, f)
        4 -> Part4(w, g, f)
        5 -> Part5(w, g, f)
        6 -> Part6(w, g, f)
        // @register-part
        else -> Part1(w, g, f)
    }
}
