package com.beautiful.xerr.extension.hotbar

import io.papermc.paper.event.player.PlayerPickItemEvent
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCreativeEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.event.player.PlayerSwapHandItemsEvent
import org.bukkit.inventory.InventoryView
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.PlayerInventory

internal class SlotAdmission(private val rules: () -> SlotRules) : Listener {
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onClick(event: InventoryClickEvent) {
        val snapshot = rules()
        val player = event.whoClicked as? Player ?: return
        if (!snapshot.active) return
        val slot = event.view.playerSlot(event.rawSlot)
        val inventory = player.inventory
        if (event is InventoryCreativeEvent) {
            if (slot != null && !snapshot.allows(slot, event.cursor)) event.isCancelled = true
            return
        }
        val denied = when (event.action) {
            InventoryAction.PLACE_ALL, InventoryAction.PLACE_SOME, InventoryAction.PLACE_ONE,
            InventoryAction.SWAP_WITH_CURSOR -> slot != null && !snapshot.allows(slot, event.cursor)
            InventoryAction.HOTBAR_SWAP, InventoryAction.HOTBAR_MOVE_AND_READD -> {
                val key = if (event.click == ClickType.SWAP_OFFHAND) 40 else event.hotbarButton
                val incoming = event.currentItem
                if (event.clickedInventory == null || key !in 0..8 && key != 40 || slot == key) return
                !snapshot.allows(key, incoming) ||
                    slot != null && !snapshot.allows(slot, inventory.getItem(key)) ||
                    event.action == InventoryAction.HOTBAR_MOVE_AND_READD && incoming != null &&
                    reachesDenied(inventory, snapshot, incoming, STORAGE, slot)
            }
            InventoryAction.MOVE_TO_OTHER_INVENTORY -> {
                val item = event.currentItem ?: return
                val order = when {
                    slot != null && event.view.type == InventoryType.CRAFTING && slot in 9..35 -> HOTBAR
                    slot != null -> return
                    event.view.type in REVERSE_STORAGE_MENUS || event.slotType == InventoryType.SlotType.RESULT -> STORAGE_REVERSED
                    else -> STORAGE
                }
                reachesDenied(inventory, snapshot, item, order)
            }
            // Some APIs do not expose the result of moving contents through a bundle.
            // Leave that operation to an ordinary storage slot when a rule is active.
            InventoryAction.PLACE_FROM_BUNDLE, InventoryAction.PLACE_ALL_INTO_BUNDLE,
            InventoryAction.PLACE_SOME_INTO_BUNDLE, InventoryAction.UNKNOWN ->
                slot != null && snapshot.isRestricted(slot)
            else -> false
        }
        if (denied) {
            event.isCancelled = true
            notify(player)
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onDrag(event: InventoryDragEvent) {
        val snapshot = rules()
        if (!snapshot.active) return
        if (event.newItems.any { (raw, item) ->
                event.view.playerSlot(raw)?.let { !snapshot.allows(it, item) } == true
            }) {
            event.isCancelled = true
            (event.whoClicked as? Player)?.let(::notify)
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onSwap(event: PlayerSwapHandItemsEvent) {
        val inventory = event.player.inventory
        if (!rules().allows(inventory.heldItemSlot, event.mainHandItem)) {
            event.isCancelled = true
            notify(event.player)
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onPickItem(event: PlayerPickItemEvent) {
        val snapshot = rules()
        if (!snapshot.active) return
        val inventory = event.player.inventory
        val target = event.targetSlot
        val source = event.sourceSlot
        if (source == target && source >= 0) return
        val previous = if (target in HOTBAR) inventory.getItem(target) else null
        val incoming = if (source in STORAGE) inventory.getItem(source) else null
        val unknown = source !in STORAGE
        val blockedTarget = if (unknown) snapshot.isRestricted(target) else !snapshot.allows(target, incoming)
        val blockedSource = if (unknown) {
            val empty = inventory.firstEmpty()
            previous.present() && empty in HOTBAR && !snapshot.allows(empty, previous)
        } else target in HOTBAR && !snapshot.allows(source, previous)
        if (blockedTarget || blockedSource) event.isCancelled = true
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onPickup(event: EntityPickupItemEvent) {
        val player = event.entity as? Player ?: return
        val snapshot = rules()
        if (!snapshot.active) return
        val inventory = player.inventory
        val item = event.item.itemStack
        // Vanilla merges into the held stack, offhand and then storage, before filling empty storage.
        val mergeOrder = (listOf(inventory.heldItemSlot, 40) + STORAGE).distinct()
        if (reachesDenied(inventory, snapshot, item, STORAGE, mergeOrder = mergeOrder)) event.isCancelled = true
    }

    private fun reachesDenied(
        inventory: PlayerInventory,
        rules: SlotRules,
        moving: ItemStack,
        emptyOrder: List<Int>,
        exclude: Int? = null,
        mergeOrder: List<Int> = emptyOrder,
    ): Boolean {
        if (!moving.present()) return false
        var remaining = moving.amount
        val capacity = minOf(moving.maxStackSize, inventory.maxStackSize)
        for (slot in mergeOrder) {
            if (slot == exclude) continue
            val existing = inventory.getItem(slot) ?: continue
            if (!existing.isSimilar(moving) || existing.amount >= capacity) continue
            if (!rules.allows(slot, moving)) return true
            remaining -= capacity - existing.amount
            if (remaining <= 0) return false
        }
        for (slot in emptyOrder) {
            if (slot == exclude || inventory.getItem(slot).present()) continue
            if (!rules.allows(slot, moving)) return true
            remaining -= capacity
            if (remaining <= 0) return false
        }
        return false
    }

    private fun InventoryView.playerSlot(raw: Int): Int? =
        if (raw >= 0 && raw < countSlots() && getInventory(raw) === bottomInventory) convertSlot(raw) else null

    private fun notify(player: Player) {
        player.sendActionBar(Component.text("这个物品不符合目标快捷栏槽位的放入条件。"))
    }

    private fun ItemStack?.present(): Boolean = this != null && amount > 0 && !type.isAir
    private fun Boolean?.orFalse() = this == true

    private companion object {
        val HOTBAR = (0..8).toList()
        val STORAGE = (0..35).toList()
        val STORAGE_REVERSED = (8 downTo 0).toList() + (35 downTo 9).toList()
        val REVERSE_STORAGE_MENUS = setOf(InventoryType.CHEST, InventoryType.ENDER_CHEST,
            InventoryType.BARREL, InventoryType.SHULKER_BOX, InventoryType.HOPPER, InventoryType.DISPENSER, InventoryType.DROPPER)
    }
}
