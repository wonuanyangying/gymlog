package app.gymlog.ui

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.widget.FrameLayout
import android.widget.TextView

/**
 * 只在测试包里：一个接一个播放动作。
 * adb shell am start -n app.gymlog.debug/app.gymlog.ui.MovesActivity [--es ids db-curl,plank] [--ei ms 1200] [--ez dark true]
 */
class MovesActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ids = intent.getStringExtra("ids")?.split(",") ?: assets.list("body3d/moves")!!.map { it.removeSuffix(".bin") }
        val each = intent.getIntExtra("ms", 1200).toLong()
        val dark = intent.getBooleanExtra("dark", false)
        val root = FrameLayout(this)
        val label = TextView(this).apply { textSize = 20f; setPadding(40, 160, 40, 0) }
        root.addView(label)
        setContentView(root)
        fun show(i: Int) {
            if (i >= ids.size) { Log.i(TAG, "全部放完 ${ids.size} 个"); return }
            val move = Move.load(this, ids[i])
            root.removeViews(1, root.childCount - 1)
            label.text = ids[i]
            if (move == null) Log.e(TAG, "没有数据 ${ids[i]}")
            else root.addView(
                Body3DView(this, move, if (dark) floatArrayOf(.13f, .16f, .21f) else floatArrayOf(.918f, .937f, .965f), if (dark) floatArrayOf(.48f, .53f, .62f) else floatArrayOf(.17f, .18f, .20f)) { Log.e(TAG, "放不了 ${ids[i]}") },
                FrameLayout.LayoutParams(resources.displayMetrics.widthPixels, resources.displayMetrics.widthPixels).apply { topMargin = 320 },
            )
            root.postDelayed({ show(i + 1) }, each)
        }
        show(0)
    }

    private companion object { const val TAG = "Moves" }
}
