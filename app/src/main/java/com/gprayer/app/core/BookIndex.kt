package com.gprayer.app.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * SPEC: a book's index is a real tree, not a flat list of names.
 *
 * The book file carries its index as rows of `{id, title, level, start}` - `level` is the depth
 * (1 for a book or a part, 2 for a chapter, 3 for a section), and `start` is the character
 * offset in the book's own text where the row begins. A row's page is derived from that offset,
 * so a jump lands on the position itself, not near it.
 */
object BookIndex {

    /** One row of the index, with the rows that sit under it. */
    data class Node(
        val id: String,
        val title: String,
        val level: Int,
        val start: Int,
        val page: Int,
        val children: MutableList<Node> = mutableListOf()
    )

    /** A row as the screen draws it: the node, its depth, and whether it can be opened. */
    data class Row(val node: Node, val depth: Int, val hasChildren: Boolean, val open: Boolean)

    /**
     * Reads the book's index. Rows arrive in reading order with their depth, so the tree is built
     * with a stack of the last row seen at each level - no parent ids to keep in step.
     */
    fun parse(book: JSONObject, pageOffsets: List<Int> = emptyList()): List<Node> {
        val array = book.optJSONArray("index") ?: book.optJSONArray("chapters") ?: return emptyList()
        val roots = ArrayList<Node>()
        val stack = ArrayList<Node>()
        for (i in 0 until array.length()) {
            val row = array.optJSONObject(i) ?: continue
            val title = row.optString("title").trim()
            if (title.isEmpty()) continue
            val level = row.optInt("level", 1).coerceAtLeast(1)
            val start = row.optInt("start", -1)
            val page = when {
                row.has("page") -> row.optInt("page", 1)
                start >= 0 && pageOffsets.isNotEmpty() -> pageOf(start, pageOffsets)
                else -> 1
            }
            val node = Node(
                id = row.optString("id").ifBlank { "row-$i" },
                title = title,
                level = level,
                start = start,
                page = page.coerceAtLeast(1)
            )
            while (stack.size >= level) stack.removeAt(stack.size - 1)
            if (stack.isEmpty()) roots.add(node) else stack.last().children.add(node)
            stack.add(node)
        }
        return roots
    }

    /** Which page a character offset falls on, given where each page starts in the text. */
    fun pageOf(start: Int, pageOffsets: List<Int>): Int {
        if (pageOffsets.isEmpty()) return 1
        var low = 0
        var high = pageOffsets.size - 1
        var answer = 0
        while (low <= high) {
            val mid = (low + high) / 2
            if (pageOffsets[mid] <= start) {
                answer = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return answer + 1
    }

    /** The rows the screen shows: every open row, and the closed ones without their children. */
    fun rows(roots: List<Node>, collapsed: Set<String>): List<Row> {
        val out = ArrayList<Row>()
        fun walk(nodes: List<Node>, depth: Int) {
            for (node in nodes) {
                val hasChildren = node.children.isNotEmpty()
                val open = hasChildren && node.id !in collapsed
                out.add(Row(node, depth, hasChildren, open))
                if (open) walk(node.children, depth + 1)
            }
        }
        walk(roots, 0)
        return out
    }

    /** Every row, open or not, in reading order: what "the next chapter" means. */
    fun flatten(roots: List<Node>): List<Node> {
        val out = ArrayList<Node>()
        fun walk(nodes: List<Node>) {
            for (node in nodes) {
                out.add(node)
                walk(node.children)
            }
        }
        walk(roots)
        return out
    }

    /** The row the reader is standing in: the last one that starts at or before the page. */
    fun currentAt(roots: List<Node>, page: Int): Node? =
        flatten(roots).filter { it.page <= page }.maxByOrNull { it.page }
}
