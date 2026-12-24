package io.github.lakelandcleckner.ccmachines;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.GenericPeripheral;
import dan200.computercraft.api.peripheral.PeripheralType;
import mob_grinding_utils.blocks.BlockXPTap;
import mob_grinding_utils.tile.*;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.*;

public final class MobGrindingSource implements GenericPeripheral {
    @Override
    public String id() {
        return CcMachines.MODID + ":mob_grinding_utils";
    }

    @Override
    public PeripheralType getType() {
        return PeripheralType.ofAdditional("mgu_machine");
    }

    private static Map<String, Object> offset(int x, int y, int z, int maxXZ, int maxY) {
        return Lua.map("x", x, "y", y, "z", z, "maxSideways", maxXZ, "maxUp", maxY);
    }

    // ---- Absorption hopper ----

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getStatus(TileEntityAbsorptionHopper be) {
        Map<String, Object> m = Lua.status(be);
        int max = 4 + be.getModifierAmount();
        m.put("tank", Lua.tank(be.tank));
        m.put("area", offset(be.getoffsetX(), be.getoffsetY(), be.getoffsetZ(), max, max));
        m.put("showArea", be.showRenderBox);
        m.put("rangeUpgrades", be.getModifierAmount());
        Map<String, Object> sides = new LinkedHashMap<>();
        for (Direction d : Direction.values()) sides.put(d.getName(), sideName(be.getSideStatus(d)));
        m.put("sides", sides);
        return m;
    }

    private static String sideName(TileEntityAbsorptionHopper.EnumStatus s) {
        return switch (s) {
            case STATUS_NONE -> "none";
            case STATUS_OUTPUT_ITEM -> "items";
            case STATUS_OUTPUT_FLUID -> "fluid";
        };
    }

    @LuaFunction(mainThread = true)
    public static void setSideMode(TileEntityAbsorptionHopper be, String side, String mode) throws LuaException {
        Direction d = Lua.side(side);
        if (!List.of("none", "items", "fluid").contains(mode)) throw new LuaException("Unknown side mode '" + mode + "', expected one of: none, items, fluid");
        while (!sideName(be.getSideStatus(d)).equals(mode)) be.toggleMode(d);
        be.updateBlock();
    }

    @LuaFunction(mainThread = true)
    public static void setArea(TileEntityAbsorptionHopper be, int x, int y, int z) throws LuaException {
        int max = 4 + be.getModifierAmount();
        be.offsetX = Lua.between(x, -max, max, "x");
        be.offsetY = Lua.between(y, -max, max, "y");
        be.offsetZ = Lua.between(z, -max, max, "z");
        done(be, be::updateBlock);
    }

    @LuaFunction(mainThread = true)
    public static void setShowArea(TileEntityAbsorptionHopper be, boolean show) {
        if (be.showRenderBox != show) be.toggleRenderBox();
        done(be, be::updateBlock);
    }

    // ---- Entity spawner ----

    @LuaFunction(value = "getStatus", mainThread = true)
    public static Map<String, Object> getSpawnerStatus(TileEntityMGUSpawner be) {
        Map<String, Object> m = Lua.status(be);
        m.put("enabled", be.isOn);
        m.put("progress", be.MAX_SPAWNING_TIME > 0 ? (double) be.getProgress() / be.MAX_SPAWNING_TIME : 0);
        m.put("egg", Lua.item(be.inputSlots.getStackInSlot(0)));
        m.put("fuel", Lua.item(be.fuelSlot.getStackInSlot(0)));
        m.put("upgrades", Lua.map("width", be.getWidthModifierAmount(), "height", be.getHeightModifierAmount(), "speed", be.getSpeedModifierAmount()));
        m.put("area", offset(be.getoffsetX(), be.getoffsetY(), be.getoffsetZ(), 2 + be.getWidthModifierAmount(), 1 + be.getHeightModifierAmount()));
        m.put("showArea", be.showRenderBox);
        return m;
    }

    @LuaFunction(value = "isEnabled", mainThread = true)
    public static boolean isSpawnerEnabled(TileEntityMGUSpawner be) {
        return be.isOn;
    }

    @LuaFunction(value = "setEnabled", mainThread = true)
    public static void setSpawnerEnabled(TileEntityMGUSpawner be, boolean on) {
        if (be.isOn != on) be.toggleOnOff();
        done(be, be::updateBlock);
    }

    @LuaFunction(value = "setArea", mainThread = true)
    public static void setSpawnerArea(TileEntityMGUSpawner be, int x, int y, int z) throws LuaException {
        int side = 2 + be.getWidthModifierAmount(), up = 1 + be.getHeightModifierAmount();
        be.offsetX = Lua.between(x, -side, side, "x");
        be.offsetY = Lua.between(y, -up, up, "y");
        be.offsetZ = Lua.between(z, -side, side, "z");
        done(be, be::updateBlock);
    }

    @LuaFunction(value = "setShowArea", mainThread = true)
    public static void setSpawnerShowArea(TileEntityMGUSpawner be, boolean show) {
        if (be.showRenderBox != show) be.toggleRenderBox();
        done(be, be::updateBlock);
    }

    // ---- XP solidifier ----

    @LuaFunction(value = "getStatus", mainThread = true)
    public static Map<String, Object> getSolidifierStatus(TileEntityXPSolidifier be) {
        Map<String, Object> m = Lua.status(be);
        m.put("enabled", be.isOn);
        m.put("active", be.active);
        m.put("progress", be.MAX_MOULDING_TIME > 0 ? (double) be.getProgress() / be.MAX_MOULDING_TIME : 0);
        m.put("tank", Lua.tank(be.tank));
        m.put("mould", Lua.item(be.inputSlots.getStackInSlot(0)));
        m.put("output", Lua.item(be.outputSlot.getStackInSlot(0)));
        m.put("outputSide", Lua.enumName(be.outputDirection));
        m.put("speedUpgrades", be.getModifierAmount());
        return m;
    }

    @LuaFunction(value = "isEnabled", mainThread = true)
    public static boolean isSolidifierEnabled(TileEntityXPSolidifier be) {
        return be.isOn;
    }

    @LuaFunction(value = "setEnabled", mainThread = true)
    public static void setSolidifierEnabled(TileEntityXPSolidifier be, boolean on) {
        if (be.isOn != on) be.toggleOnOff();
        done(be, be::updateBlock);
    }

    @LuaFunction(mainThread = true)
    public static void setOutputSide(TileEntityXPSolidifier be, String side) throws LuaException {
        be.outputDirection = Lua.parseEnum(TileEntityXPSolidifier.OutputDirection.class, side, "side");
        done(be, be::updateBlock);
    }

    // ---- XP tap ----

    @LuaFunction(value = "getStatus", mainThread = true)
    public static Map<String, Object> getTapStatus(TileEntityXPTap be) {
        Map<String, Object> m = Lua.status(be);
        m.put("enabled", be.active);
        return m;
    }

    @LuaFunction(value = "isEnabled", mainThread = true)
    public static boolean isTapOpen(TileEntityXPTap be) {
        return be.active;
    }

    @LuaFunction(value = "setEnabled", mainThread = true)
    public static void setTapOpen(TileEntityXPTap be, boolean open) {
        Lua.setStateQuietly(be, BlockXPTap.POWERED, open);
        be.setActive(open);
        be.setChanged();
    }

    // ---- Fan and saw. Both follow redstone, so a redstone change next to them overrides the script. ----

    @LuaFunction(value = "getStatus", mainThread = true)
    public static Map<String, Object> getFanStatus(TileEntityFan be) {
        Map<String, Object> m = Lua.status(be);
        m.put("enabled", be.getBlockState().getValue(BlockStateProperties.POWERED));
        m.put("upgrades", Lua.map("width", be.getWidthModifier(), "height", be.getHeightModifier(), "speed", be.getSpeedModifier()));
        m.put("showArea", be.showRenderBox);
        return m;
    }

    @LuaFunction(value = "isEnabled", mainThread = true)
    public static boolean isFanOn(TileEntityFan be) {
        return be.getBlockState().getValue(BlockStateProperties.POWERED);
    }

    @LuaFunction(value = "setEnabled", mainThread = true)
    public static void setFanOn(TileEntityFan be, boolean on) {
        Lua.setStateQuietly(be, BlockStateProperties.POWERED, on);
    }

    @LuaFunction(value = "setShowArea", mainThread = true)
    public static void setFanShowArea(TileEntityFan be, boolean show) {
        if (be.showRenderBox != show) be.toggleRenderBox();
        Lua.sync(be);
    }

    @LuaFunction(value = "getStatus", mainThread = true)
    public static Map<String, Object> getSawStatus(TileEntitySaw be) {
        Map<String, Object> m = Lua.status(be);
        m.put("enabled", be.active);
        List<Object> upgrades = new ArrayList<>();
        for (int i = 0; i < be.getContainerSize(); i++) if (!be.getItem(i).isEmpty()) upgrades.add(Lua.item(be.getItem(i)));
        m.put("upgrades", upgrades);
        return m;
    }

    @LuaFunction(value = "isEnabled", mainThread = true)
    public static boolean isSawOn(TileEntitySaw be) {
        return be.active;
    }

    @LuaFunction(value = "setEnabled", mainThread = true)
    public static void setSawOn(TileEntitySaw be, boolean on) {
        Lua.setStateQuietly(be, BlockStateProperties.POWERED, on);
        be.setActive(on);
        be.setChanged();
    }

    // ---- Tanks ----

    @LuaFunction(value = "getStatus", mainThread = true)
    public static Map<String, Object> getTankStatus(TileEntityTank be) {
        Map<String, Object> m = Lua.status(be);
        m.put("tank", Lua.tank(be.tank));
        return m;
    }

    private static void done(BlockEntity be, Runnable update) {
        be.setChanged();
        update.run();
    }
}
