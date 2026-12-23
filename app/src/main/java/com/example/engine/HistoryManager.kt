package com.example.engine

/**
 * Generic immutable undo/redo history manager with branching and bounded memory.
 */
class HistoryManager<T>(
    initialState: T,
    private val maxDepth: Int = 40
) {
    private val undoStack = ArrayDeque<Pair<String, T>>()
    private val redoStack = ArrayDeque<Pair<String, T>>()
    var current: T = initialState
        private set
    var currentLabel: String = "Initial"
        private set

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val undoCount: Int get() = undoStack.size
    val redoCount: Int get() = redoStack.size

    fun push(newState: T, label: String = "Edit") {
        if (newState == current) return
        undoStack.addLast(currentLabel to current)
        if (undoStack.size > maxDepth) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        current = newState
        currentLabel = label
    }

    fun undo(): T? {
        if (undoStack.isEmpty()) return null
        redoStack.addLast(currentLabel to current)
        val (label, state) = undoStack.removeLast()
        current = state
        currentLabel = label
        return state
    }

    fun redo(): T? {
        if (redoStack.isEmpty()) return null
        undoStack.addLast(currentLabel to current)
        val (label, state) = redoStack.removeLast()
        current = state
        currentLabel = label
        return state
    }

    fun reset(newInitial: T, label: String = "Reset") {
        undoStack.clear()
        redoStack.clear()
        current = newInitial
        currentLabel = label
    }
}
