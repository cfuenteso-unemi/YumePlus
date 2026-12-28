/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import java.io.File

/**
 * r75 item 73: which of the app's threads used the CPU, and at what nice value, between two snapshots
 * (/proc/self/task/<tid>/stat: utime + stime in clock ticks, nice). Group V samples on api33-lowram land on a
 * different frame every 100 ms with every frame janky, i.e. the main thread waits for CPU; this tells who had it.
 */
class ThreadCpu private constructor(private val ticks: Map<Int, Triple<String, Long, Int>>) {
    /** Threads by CPU used since [before], grouped by name (digits dropped), top [n]: "name(nice)=ms". */
    fun since(before: ThreadCpu, n: Int = 10): String {
        val used = HashMap<String, Long>()
        for ((tid, now) in ticks) {
            val d = now.second - (before.ticks[tid]?.takeIf { it.first == now.first }?.second ?: 0L)
            if (d > 0) used.merge(now.first.replace(DIGITS, "#") + "(" + now.third + ")", d, Long::plus)
        }
        val total = used.values.sum()
        return "cpuMs=${total * MS_PER_TICK} " + used.entries.sortedByDescending { it.value }.take(n)
            .joinToString(",", "cpuTop=") { "${it.key}=${it.value * MS_PER_TICK}" }
    }

    companion object {
        private val DIGITS = Regex("\\d+")
        private const val MS_PER_TICK = 10L // USER_HZ = 100 on Android

        fun now(): ThreadCpu {
            val out = HashMap<Int, Triple<String, Long, Int>>()
            File("/proc/self/task").listFiles()?.forEach { t ->
                runCatching {
                    val s = File(t, "stat").readText()
                    val name = s.substring(s.indexOf('(') + 1, s.lastIndexOf(')'))
                    val f = s.substring(s.lastIndexOf(')') + 2).split(' ')
                    // Fields after the name, 0-based from state: utime=11, stime=12, nice=16.
                    out[t.name.toInt()] = Triple(name, f[11].toLong() + f[12].toLong(), f[16].toInt())
                }
            }
            return ThreadCpu(out)
        }
    }
}
