package com.seqwawa.seq.ui

class UiMenu<T : Any>(private val items: List<T>) {
    private var keyboard: T? = null
    private var pointer = UiPointer.ORIGIN

    fun at(at: UiPointer, bounds: (Int) -> UiBounds): T? =
        items.indices.firstOrNull { at in bounds(it) }?.let(items::get)

    fun move(backwards: Boolean) {
        if (items.isEmpty()) return
        val current = keyboard?.let(items::indexOf) ?: if (backwards) 0 else -1
        keyboard = items[(current + if (backwards) -1 else 1).mod(items.size)]
    }

    fun focused() = keyboard

    fun highlight(at: UiPointer, bounds: (Int) -> UiBounds): T? {
        if (at != pointer) keyboard = null
        pointer = at
        return keyboard ?: at(at, bounds)
    }
}
