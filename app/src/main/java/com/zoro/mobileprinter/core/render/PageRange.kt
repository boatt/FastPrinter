package com.zoro.mobileprinter.core.render

/** 解析 "1-3,5,8-" 形式页码，返回 0-based 索引；空字符串表示全部页。 */
fun parsePageRange(range: String, pageCount: Int): List<Int> {
    if (range.isBlank() || pageCount <= 0) return (0 until pageCount).toList()
    val result = LinkedHashSet<Int>()
    range.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
        val bounds = part.split('-')
        val start = bounds.first().toIntOrNull() ?: return@forEach
        val end = if (bounds.size > 1) bounds[1].toIntOrNull() ?: pageCount else start
        val from = start.coerceIn(1, pageCount)
        val to = end.coerceIn(1, pageCount)
        if (from <= to) {
            for (p in from..to) result.add(p - 1)
        }
    }
    return result.toList().ifEmpty { (0 until pageCount).toList() }
}
