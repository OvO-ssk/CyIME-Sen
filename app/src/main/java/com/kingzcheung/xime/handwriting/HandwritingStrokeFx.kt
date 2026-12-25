package com.kingzcheung.xime.handwriting

import com.kingzcheung.xime.handwriting.OverlappedHandwritingRecognizer.Segment

/**
 * 手写叠写共享常量与纯函数（主手写键盘与手写查词键盘共用）。
 */
object HandwritingStrokeFx {

    /** 窗口的笔间时间间隔（gaps[j] = 第 j 笔起笔与上一笔收笔的间隔，gaps[0]=0）。 */
    fun windowGaps(window: List<List<StrokePoint>>): List<Long> =
        window.mapIndexed { idx, stroke ->
            if (idx == 0) 0L else stroke.first().timeMs - window[idx - 1].last().timeMs
        }

}
