package com.tgsender.app

/**
 * Token brand MXP di-decode saat runtime, mengikuti payload:
 * setiap byte di-XOR dengan key berulang "VK5ALT!" lalu digabung menjadi string.
 * Data ter-encode disimpan dalam dua bagian (encodedHalves) seperti di payload.
 * Token ini adalah brand token milik payload, bukan token bot pengguna.
 */
object MxpToken {
    private val XOR_KEY = intArrayOf(86, 75, 53, 65, 76, 84, 33) // "VK5ALT!"

    private val ENCODED_HALVES = arrayOf(
        intArrayOf(
            48, 124, 4, 35, 127, 49, 22, 98, 46, 84, 39, 45, 99, 18, 51, 123,
            0, 39, 122, 54, 68, 101, 120, 86, 118, 47, 55, 22, 101, 115, 4, 116
        ),
        intArrayOf(
            41, 102, 20, 111, 123, 5, 116, 123, 49, 22, 111, 42, 3, 120, 125, 99,
            22, 102, 47, 12, 114, 121, 48, 71, 52, 115, 2, 117, 124, 99, 25, 103
        )
    )

    /** Decode token brand MXP (64 karakter hex) dari byte ter-encode. */
    fun decode(): String {
        val all = ArrayList<Int>(64)
        for (half in ENCODED_HALVES) {
            for (b in half) all.add(b)
        }
        val chars = CharArray(all.size)
        for (i in all.indices) {
            val keyByte = XOR_KEY[i % XOR_KEY.size]
            chars[i] = ((all[i] xor keyByte) and 0xFF).toChar()
        }
        return chars.concatToString()
    }
}
