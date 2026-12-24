package io.github.lakelandcleckner.ccmachines;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.GenericPeripheral;
import mcjty.rftoolsbuilder.modules.builder.BuilderModule;
import mcjty.rftoolsbuilder.modules.builder.blocks.AnchorMode;
import mcjty.rftoolsbuilder.modules.builder.blocks.BuilderMode;
import mcjty.rftoolsbuilder.modules.builder.blocks.BuilderTileEntity;
import mcjty.rftoolsbuilder.modules.builder.blocks.RotateMode;
import mcjty.rftoolsbuilder.modules.builder.data.BuilderData;
import mcjty.rftoolsbuilder.modules.shield.blocks.ShieldProjectorTileEntity;
import mcjty.rftoolsbuilder.modules.shield.filters.PlayerFilter;
import mcjty.rftoolsbuilder.modules.shield.filters.ShieldFilter;

import mcjty.rftoolsbuilder.modules.builder.BuilderConfiguration;
import mcjty.rftoolsbuilder.modules.builder.items.ShapeCardItem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

import java.util.*;

public final class RfBuilderSource implements GenericPeripheral {
    @Override
    public String id() {
        return CcMachines.MODID + ":rftoolsbuilder";
    }

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getBuilder(BuilderTileEntity be) {
        BuilderData d = be.getData(BuilderModule.BUILDER_DATA);
        Map<String, Object> m = Lua.map("card", Lua.item(be.getItems().getStackInSlot(0)), "mode", d.mode().getName(), "anchor", d.anchor().getName(),
            "rotate", d.rotate().getName(), "silent", be.isSilent(), "support", be.hasSupportMode(), "entities", be.hasEntityMode(), "loop", be.hasLoopMode(),
            "wait", be.isWaitMode(), "highlight", be.isHilightMode(), "currentLevel", be.getCurrentLevel(), "log", Lua.toLua(be.getHudLog()));
        if (d.lastError() != null && !d.lastError().isEmpty()) m.put("error", d.lastError());
        if (d.scan() != null) m.put("position", Lua.pos(d.scan()));
        ItemStack card = be.getItems().getStackInSlot(0);
        boolean shape = card.getItem() instanceof ShapeCardItem;
        if (shape) {
            // What the card in it now would work on; min and max below are from the last job
            BlockPos size = ShapeCardItem.getClampedDimension(card, BuilderConfiguration.maxBuilderDimension.get());
            BlockPos from = ShapeCardItem.getMinCorner(be.getBlockPos(), size, ShapeCardItem.getOffset(card));
            int low = be.getLevel().getMinBuildHeight(), high = be.getLevel().getMaxBuildHeight() - 1;
            BlockPos to = from.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1);
            m.put("area", Lua.map("min", Lua.pos(from.atY(Math.clamp(from.getY(), low, high))), "max", Lua.pos(to.atY(Math.clamp(to.getY(), low, high))), "size", Lua.pos(size)));
            String problem = ShapeCardItem.getBuilderOffsetError(card);
            if (problem != null) m.put("error", problem);
        }
        if (d.minBox() != null && d.maxBox() != null) {
            m.put("min", Lua.pos(d.minBox()));
            m.put("max", Lua.pos(d.maxBox()));
            if (d.scan() != null) m.put("progress", progress(d.minBox(), d.maxBox(), d.scan(), shape));
        }
        return m;
    }

    /** Shape cards work from the top down, one chunk after the other; a space chamber card from the bottom up. */
    private static double progress(BlockPos min, BlockPos max, BlockPos at, boolean shape) {
        double height = Math.max(1, max.getY() - min.getY());
        if (!shape) return Math.clamp((at.getY() - min.getY()) / height, 0, 1);
        int x0 = min.getX() >> 4, z0 = min.getZ() >> 4;
        int nx = (max.getX() >> 4) - x0 + 1, nz = (max.getZ() >> 4) - z0 + 1;
        int chunk = ((at.getZ() >> 4) - z0) * nx + (at.getX() >> 4) - x0;
        return Math.clamp((chunk + (max.getY() - at.getY()) / height) / (nx * nz), 0, 1);
    }

    /** Any of mode, anchor, rotate, silent, support, entities, loop, wait and highlight, as shown by getBuilder(). A new mode starts the job if the builder is enabled. */
    @LuaFunction(mainThread = true)
    public static void setBuilder(BuilderTileEntity be, Map<?, ?> t) throws LuaException {
        BuilderData d = be.getData(BuilderModule.BUILDER_DATA);
        for (var e : t.entrySet()) {
            String k = e.getKey().toString();
            Object v = e.getValue();
            d = switch (k) {
                case "mode" -> d.withMode(named(BuilderMode.values(), v, k));
                case "anchor" -> d.withAnchor(named(AnchorMode.values(), v, k));
                case "rotate" -> d.withRotate(named(RotateMode.values(), v, k));
                case "silent" -> d.withSilent(Lua.bool(v, k));
                case "support" -> d.withSupportMode(Lua.bool(v, k));
                case "entities" -> d.withEntityMode(Lua.bool(v, k));
                case "loop" -> d.withLoopMode(Lua.bool(v, k));
                case "wait" -> d.withWaitMode(Lua.bool(v, k));
                case "highlight" -> d.withHilightMode(Lua.bool(v, k));
                default -> throw new LuaException("Unknown builder setting '" + k + "'");
            };
        }
        BuilderData before = be.setData(BuilderModule.BUILDER_DATA, d);
        // As the screen does: moves the area to a new anchor, places or clears support blocks, and a new mode starts over
        if (before != null) be.onDataChanged(BuilderModule.BUILDER_DATA.get(), before, d);
        be.setChanged();
        be.markDirtyClient();
    }

    private static <T extends Enum<T> & mcjty.lib.varia.NamedEnum<T>> T named(T[] values, Object name, String what) throws LuaException {
        List<String> options = new ArrayList<>();
        for (T v : values) {
            if (v.getName().equalsIgnoreCase(Lua.string(name, what))) return v;
            options.add(v.getName());
        }
        throw new LuaException("Unknown " + what + " '" + name + "', expected one of: " + String.join(", ", options));
    }

    /** Starts the job again from the beginning. */
    @LuaFunction(mainThread = true)
    public static void restart(BuilderTileEntity be) throws LuaException {
        be.executeServerCommand("restart", null, McJtySource.typed(Map.of()));
    }

    /** Who the shield lets through, stops or hurts; the first one that matches counts. Change with the shield.*Filter commands. */
    @LuaFunction(mainThread = true)
    public static List<Object> getFilters(ShieldProjectorTileEntity be) {
        List<Object> out = new ArrayList<>();
        for (ShieldFilter<?> f : be.getFilters()) {
            Map<String, Object> m = Lua.map("type", f.getFilterName(), "action", f.getAction());
            if (f instanceof PlayerFilter p) m.put("player", p.getName());
            out.add(m);
        }
        return out;
    }

    /** Builds the shield from the template blocks touching it, or takes it down again. */
    @LuaFunction(mainThread = true)
    public static Map<String, Object> setComposed(ShieldProjectorTileEntity be, boolean composed) {
        if (be.isShieldComposed() != composed) be.composeDecomposeShield(false);
        return be.isShieldComposed() == composed ? Lua.ok() : Lua.fail(composed ? "No shield template blocks next to the projector" : "The shield could not be taken down");
    }
}
