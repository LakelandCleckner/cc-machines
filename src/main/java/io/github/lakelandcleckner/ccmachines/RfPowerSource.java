package io.github.lakelandcleckner.ccmachines;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.GenericPeripheral;
import mcjty.rftoolspower.modules.dimensionalcell.blocks.DimensionalCellTileEntity;
import mcjty.rftoolspower.modules.powercell.blocks.PowerCellTileEntity;
import mcjty.rftoolspower.modules.powercell.data.SideType;
import net.minecraft.core.Direction;

import java.util.LinkedHashMap;
import java.util.Map;

public final class RfPowerSource implements GenericPeripheral {
    @Override
    public String id() {
        return CcMachines.MODID + ":rftoolspower";
    }

    /** The whole connected power cell multiblock. */
    @LuaFunction(mainThread = true)
    public static Map<String, Object> getNetwork(PowerCellTileEntity be) {
        var net = be.getNetwork();
        if (net == null || !net.isValid()) return Lua.map("stored", be.getLocalEnergy(), "capacity", be.getLocalMaxEnergy(), "blocks", 1);
        return Lua.map("stored", net.getEnergy(), "capacity", net.getMaxEnergy(), "blocks", net.getPositions().size(), "inserted", net.getInserted(),
            "extracted", net.getExtracted());
    }

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getSideModes(PowerCellTileEntity be) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Direction d : Direction.values()) m.put(d.getName(), Lua.enumName(be.getMode(d)));
        return m;
    }

    @LuaFunction(mainThread = true)
    public static void setSideMode(PowerCellTileEntity be, String side, String mode) throws LuaException {
        Direction d = Lua.side(side);
        SideType wanted = Lua.parseEnum(SideType.class, mode, "side mode");
        for (int i = 0; i < 3 && be.getMode(d) != wanted; i++) be.toggleMode(d);
        be.setChanged();
    }

    @LuaFunction(value = "getNetwork", mainThread = true)
    public static Map<String, Object> getDimensionalNetwork(DimensionalCellTileEntity be) {
        var net = be.getNetwork();
        if (net == null) return Lua.map("linked", false);
        return Lua.map("linked", true, "id", be.getNetworkId(), "stored", net.getEnergy(), "capacity", net.calculateMaximumEnergy(), "blocks", net.getBlockCount(),
            "positions", Lua.toLua(net.getBlocks()), "inserted", net.getTotalInserted(), "extracted", net.getTotalExtracted());
    }

    @LuaFunction(value = "getSideModes", mainThread = true)
    public static Map<String, Object> getDimensionalSideModes(DimensionalCellTileEntity be) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Direction d : Direction.values()) m.put(d.getName(), Lua.enumName(be.getMode(d)));
        return m;
    }

    @LuaFunction(value = "setSideMode", mainThread = true)
    public static void setDimensionalSideMode(DimensionalCellTileEntity be, String side, String mode) throws LuaException {
        Direction d = Lua.side(side);
        var wanted = Lua.parseEnum(DimensionalCellTileEntity.Mode.class, mode, "side mode");
        for (int i = 0; i < 3 && be.getMode(d) != wanted; i++) be.toggleMode(d);
        be.setChanged();
    }
}
