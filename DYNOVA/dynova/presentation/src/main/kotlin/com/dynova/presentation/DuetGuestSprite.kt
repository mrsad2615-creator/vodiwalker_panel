package com.dynova.presentation

/**
 * Original pixel-art duet partner for the companion stage.
 *
 * The preview's guest dancer artwork (assets/shigure/shigure_sheet_*.webp) is not part of this
 * repository, so the duet stage ships its own small sprite: a smaller pixel teammate who stands
 * on LUNA's left on the same ground, drawn from a 20 x 32 grid instead of licensed frames.
 * Three poses (stand, cheer, arms out) cycle on the beat-locked clock in DuetStage.kt.
 */
internal object DuetGuestSprite {
    const val COLS = 20
    const val ROWS = 32

    private val PALETTE: IntArray = intArrayOf(
        0x00000000, 0xFF2B2145.toInt(), 0xFF58407A.toInt(), 0xFFE5384F.toInt(),
        0xFFB5263A.toInt(), 0xFFFFE3D2.toInt(), 0xFFF3BFA8.toInt(), 0xFF5BC8FF.toInt(),
        0xFFF27CA4.toInt(), 0xFFC2577D.toInt(), 0xFFFFD6E3.toInt(), 0xFFB5263A.toInt()
    )
    private const val CHARS = ".KkRrSsEDdwP"

    /** One grid per pose, rows top to bottom. */
    val POSES: Array<Array<String>> = arrayOf(
        arrayOf(
            "....................",
            "....................",
            ".....RR......RR.....",
            "....RrrR....RrrR....",
            ".....RRR....RRR.....",
            "...KKKKKKKKKKKKKK...",
            "..KKKKKKKKKKKKKKKK..",
            "..KKKKKSSSSSSKKKKK..",
            "..KKkSSSSSSSSSSkKK..",
            "..KKSSEESSSSEESSKK..",
            "..KKSSSSSSSSSSSSKK..",
            "..KKSSSSPSSPSSSSKK..",
            "..KKKSSSSSSSSSSKKK..",
            "...KKKKSSSSSSKKKK...",
            "....KKKKKKKKKKKK....",
            ".....KKDDDDDDKK.....",
            "....SSDDDDDDDDSS....",
            "...SSSDDDDDDDDSSS...",
            "...SS.DDDDDDDD.SS...",
            "......DDwwwwDD......",
            ".....DDDwwwwDDD.....",
            ".....DDwwddwwDD.....",
            ".....DDddddddDD.....",
            "......dddddddd......",
            "......dddddddd......",
            ".....SSS....SSS.....",
            ".....SSS....SSS.....",
            ".....PPP....PPP.....",
            ".....ppp....ppp.....",
            ".....PPP....PPP.....",
            "....................",
            "...................."
        ),
        arrayOf(
            "....................",
            "....................",
            ".....RR......RR.....",
            "....RrrR....RrrR....",
            ".....RRR....RRR.....",
            "...KKKKKKKKKKKKKK...",
            "..KKKKKKKKKKKKKKKK..",
            "..KKKKKSSSSSSKKKKK..",
            "..KKkSSSSSSSSSSkKK..",
            "..KKSSEESSSSEESSKK..",
            "..KKSSSSSSSSSSSSKK..",
            "..KKSSSSPSSPSSSSKK..",
            "..SSKSSSSSSSSSSKSS..",
            "..SSKSSSSSSSSSSKSS..",
            "..SSKKKKKKKKKKKKSS..",
            "..SS.KKDDDDDDKK.SS..",
            "..S.SDDDDDDDDDD.S.S.",
            "...SSDDDDDDDDDDSS...",
            "....SDDDDDDDDDDS....",
            "......DDwwwwDD......",
            ".....DDDwwwwDDD.....",
            ".....DDwwddwwDD.....",
            ".....DDddddddDD.....",
            "......dddddddd......",
            "......dddddddd......",
            ".....SSS....SSS.....",
            ".....SSS....SSS.....",
            ".....PPP....PPP.....",
            ".....ppp....ppp.....",
            ".....PPP....PPP.....",
            "....................",
            "...................."
        ),
        arrayOf(
            "....................",
            "....................",
            ".....RR......RR.....",
            "....RrrR....RrrR....",
            ".....RRR....RRR.....",
            "...KKKKKKKKKKKKKK...",
            "..KKKKKKKKKKKKKKKK..",
            "..KKKKKSSSSSSKKKKK..",
            "..KKkSSSSSSSSSSkKK..",
            "..KKSSEESSSSEESSKK..",
            "..KKSSSSSSSSSSSSKK..",
            "..KKSSSSPSSPSSSSKK..",
            "..KKKSSSSSSSSSSKKK..",
            "...KKKKSSSSSSKKKK...",
            "....KKKKKKKKKKKK....",
            "..SS.KKDDDDDDKK.SS..",
            "..SSSDDDDDDDDDDSSS..",
            "...SSDDDDDDDDDDSS...",
            "....SDDDDDDDDDDS....",
            "......DDwwwwDD......",
            ".....DDDwwwwDDD.....",
            ".....DDwwddwwDD.....",
            ".....DDddddddDD.....",
            "......dddddddd......",
            "......dddddddd......",
            ".....SSS....SSS.....",
            ".....SSS....SSS.....",
            ".....PPP....PPP.....",
            ".....ppp....ppp.....",
            ".....PPP....PPP.....",
            "....................",
            "...................."
        ),
    )

    /** ARGB pixels for one pose, row-major. */
    fun pixels(pose: Int): IntArray {
        val rows = POSES[(((pose % POSES.size) + POSES.size) % POSES.size)]
        val out = IntArray(COLS * ROWS)
        for (y in 0 until ROWS) {
            val row = rows[y]
            for (x in 0 until COLS) {
                val idx = CHARS.indexOf(row[x])
                if (idx > 0) out[y * COLS + x] = PALETTE[idx]
            }
        }
        return out
    }
}
