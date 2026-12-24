package io.github.lakelandcleckner.ccmachines;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.GenericPeripheral;
import dan200.computercraft.api.peripheral.IComputerAccess;
import mcjty.rftoolsstorage.modules.scanner.blocks.StorageScannerTileEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.*;

/** The storage scanner reaches every inventory in its radius without cables between them. */
public final class RfStorageSource implements GenericPeripheral {
    @Override
    public String id() {
        return CcMachines.MODID + ":rftoolsstorage";
    }

    @LuaFunction(mainThread = true)
    public static List<Object> getInventories(StorageScannerTileEntity be) {
        be.findInventories(); // Rescans the radius, as opening the screen does.
        List<Object> out = new ArrayList<>();
        be.getAllInventories().forEach(p -> out.add(Lua.map("pos", Lua.pos(p),
            "block", BuiltInRegistries.BLOCK.getKey(be.getLevel().getBlockState(p).getBlock()).toString(), "routable", be.isRoutable(p))));
        return out;
    }

    /** Routable inventories are the ones items get inserted into. */
    @LuaFunction(mainThread = true)
    public static void setRoutable(StorageScannerTileEntity be, Map<?, ?> pos, boolean routable) throws LuaException {
        BlockPos p = Lua.blockPos(pos, "pos");
        if (be.getAllInventories().noneMatch(p::equals)) throw new LuaException("The scanner doesn't know an inventory there");
        if (be.isRoutable(p) != routable) be.toggleRoutable(p);
        be.setChanged();
    }

    /** Totals over every scanned inventory, optionally filtered by text. */
    @LuaFunction(mainThread = true)
    public static List<Object> listItems(StorageScannerTileEntity be, Optional<String> search) {
        String text = search.orElse("").toLowerCase(Locale.ROOT);
        Map<String, Map<String, Object>> totals = new TreeMap<>();
        be.getAllInventories().distinct().forEach(p -> {
            List<ItemStack> stacks = new ArrayList<>();
            be.getInventoryForBlock(p, stacks, new ArrayList<>());
            for (ItemStack s : stacks) {
                Map<String, Object> m = Lua.item(s);
                if (m == null || !(m.get("name") + " " + m.get("displayName")).toLowerCase(Locale.ROOT).contains(text)) continue;
                totals.merge(m.get("name") + "|" + m.get("displayName"), m, (a, b) -> {
                    a.put("count", ((Number) a.get("count")).longValue() + ((Number) b.get("count")).longValue());
                    return a;
                });
            }
        });
        return new ArrayList<>(totals.values());
    }

    /** Moves items out of the scanned storage into another inventory; returns how many moved. Costs the scanner's usual power. */
    @LuaFunction(mainThread = true)
    public static int pushItem(StorageScannerTileEntity be, IComputerAccess computer, String to, String item, int count) throws LuaException {
        IItemHandler inv = Items.inventory(computer, to);
        Item wanted = Lua.item(item);
        int moved = 0;
        while (moved < count) {
            ItemStack found = be.requestItem(s -> s.is(wanted), true, Math.min(count - moved, 64), false);
            if (found.isEmpty()) break;
            int fits = found.getCount() - ItemHandlerHelper.insertItem(inv, found.copy(), true).getCount();
            if (fits <= 0) break;
            ItemStack got = be.requestItem(s -> ItemStack.isSameItemSameComponents(s, found), false, fits, false);
            if (got.isEmpty()) break;
            ItemStack rest = ItemHandlerHelper.insertItem(inv, got, false);
            moved += got.getCount() - rest.getCount();
            if (!rest.isEmpty()) {
                putBack(be, rest);
                break;
            }
        }
        return moved;
    }

    /** Moves items from a slot of another inventory into the scanned, routable storage; returns how many moved. */
    @LuaFunction(mainThread = true)
    public static int pullItem(StorageScannerTileEntity be, IComputerAccess computer, String from, int slot, Optional<Integer> count) throws LuaException {
        IItemHandler inv = Items.inventory(computer, from);
        ItemStack stack = Items.peek(inv, slot, count.orElse(64));
        if (stack.isEmpty()) return 0;
        ItemStack taken = inv.extractItem(slot - 1, stack.getCount(), false);
        ItemStack rest = be.insertItem(taken, false);
        int moved = taken.getCount() - rest.getCount();
        if (!rest.isEmpty()) {
            rest = inv.insertItem(slot - 1, rest.copy(), false);
            if (!rest.isEmpty()) putBack(be, ItemHandlerHelper.insertItem(inv, rest, false));
        }
        return moved;
    }

    private static void putBack(StorageScannerTileEntity be, ItemStack stack) {
        ItemStack rest = stack.isEmpty() ? stack : be.insertInternal(stack, false);
        if (!rest.isEmpty()) net.minecraft.world.level.block.Block.popResource(be.getLevel(), be.getBlockPos().above(), rest);
    }
}
