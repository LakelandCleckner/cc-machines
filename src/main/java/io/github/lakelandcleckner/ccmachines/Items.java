package io.github.lakelandcleckner.ccmachines;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/** Finds the inventory behind another peripheral on the same computer or wired network. */
final class Items {
    private Items() {}

    static IItemHandler inventory(IComputerAccess computer, String name) throws LuaException {
        IPeripheral p = computer.getAvailablePeripheral(name);
        if (p == null) throw new LuaException("There is no peripheral '" + name + "'");
        Object target = p.getTarget();
        if (target instanceof BlockEntity be && !be.isRemoved() && be.getLevel() != null) {
            IItemHandler h = be.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, be.getBlockPos(), be.getBlockState(), be, null);
            if (h != null) return h;
        }
        if (target instanceof IItemHandler h) return h;
        if (target instanceof Container c) return new InvWrapper(c);
        throw new LuaException("'" + name + "' is not an inventory");
    }

    static ItemStack peek(IItemHandler from, int slot, int count) throws LuaException {
        Lua.between(slot, 1, from.getSlots(), "Slot");
        return from.extractItem(slot - 1, count, true);
    }
}
