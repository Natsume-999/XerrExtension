package com.beautiful.xerr.extension.chemdah

import java.util.UUID

/** Optional, Chemdah-free contract used by the hotbar packet hook. */
internal interface ChemdahBridge {
    fun enable()
    fun reload()
    fun disable()
    fun onSlotPacket(player: UUID, currentSlot: Int, requestedSlot: Int): Boolean
}
