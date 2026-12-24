package io.github.lakelandcleckner.ccmachines;

import com.enderio.enderio.api.conduits.Conduit;
import com.enderio.enderio.api.conduits.connection.config.ConnectionConfig;
import com.enderio.enderio.api.io.IOMode;
import com.enderio.enderio.api.io.RedstoneControl;
import com.enderio.enderio.api.soul.Soul;
import com.enderio.enderio.api.soul.binding.SoulBindable;
import com.enderio.enderio.content.conduits.bundle.ConduitBundleBlockEntity;
import com.enderio.enderio.content.machines.alloy.AlloySmelterBlockEntity;
import com.enderio.enderio.content.machines.alloy.AlloySmelterMode;
import com.enderio.enderio.content.machines.capacitor_bank.CapacitorBankBlockEntity;
import com.enderio.enderio.content.machines.powered_spawner.PoweredSpawnerBlockEntity;
import com.enderio.enderio.content.machines.powered_spawner.PoweredSpawnerMode;
import com.enderio.enderio.content.machines.vat.VatBlockEntity;
import com.enderio.enderio.content.travel.travel_anchor.TravelAnchorBlockEntity;
import com.enderio.enderio.foundation.attachment.ActionRange;
import com.enderio.enderio.foundation.attachment.RangedActor;
import com.enderio.enderio.foundation.block.entity.MachineBlockEntity;
import com.enderio.enderio.foundation.block.entity.PoweredMachineBlockEntity;
import com.enderio.enderio.foundation.block.entity.legacy.LegacyMachineBlockEntity;
import com.enderio.enderio.foundation.block.entity.legacy.LegacyPoweredMachineBlockEntity;
import com.enderio.enderio.foundation.state.MachineState;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.GenericPeripheral;
import dan200.computercraft.api.peripheral.PeripheralType;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.lang.reflect.RecordComponent;
import java.util.*;

public final class EnderIoSource implements GenericPeripheral {
    @Override
    public String id() {
        return CcMachines.MODID + ":enderio";
    }

    @Override
    public PeripheralType getType() {
        return PeripheralType.ofAdditional("enderio_machine");
    }

    // ---- Every machine. Ender IO has a current and a legacy base class with the same abilities. ----

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getStatus(MachineBlockEntity be) {
        Map<String, Object> m = Lua.status(be);
        m.put("active", be.isActive());
        m.put("canAct", be.canAct());
        m.put("states", states(be.getMachineStates()));
        m.put("redstoneMode", be.supportsRedstoneControl() ? Lua.toLua(be.getRedstoneControl()) : null);
        if (be instanceof PoweredMachineBlockEntity p) {
            m.put("energy", Lua.map("stored", p.getEnergyStorage().getEnergyStored(), "capacity", p.getMaxEnergyStored(), "maxUse", p.getMaxEnergyUse()));
            if (p.supportsCapacitor()) m.put("capacitor", Lua.item(p.getCapacitorItem()));
        }
        common(m, be, MachineBlockEntity.class);
        return m;
    }

    @LuaFunction(value = "getStatus", mainThread = true)
    public static Map<String, Object> getStatusLegacy(LegacyMachineBlockEntity be) {
        Map<String, Object> m = Lua.status(be);
        m.put("canAct", be.canAct());
        m.put("states", states(be.getMachineStates()));
        m.put("redstoneMode", be.supportsRedstoneControl() ? Lua.toLua(be.getRedstoneControl()) : null);
        if (be instanceof LegacyPoweredMachineBlockEntity p) {
            m.put("active", be.getMachineStates().contains(MachineState.ACTIVE));
            m.put("energy", Lua.map("stored", p.getEnergyStorage().getEnergyStored(), "capacity", p.getEnergyStorage().getMaxEnergyStored(),
                "maxUse", p.getEnergyStorage().getMaxEnergyUse()));
            if (p.requiresCapacitor()) m.put("capacitor", Lua.item(p.getCapacitorItem()));
        }
        common(m, be, LegacyMachineBlockEntity.class);
        return m;
    }

    private static void common(Map<String, Object> m, BlockEntity be, Class<?> base) {
        Map<String, Object> details = Lua.details(be, base);
        for (String key : List.of("craftingProgress", "chargeProgress", "burnProgress", "spawnProgress")) {
            if (details.get(key) instanceof Number n) m.putIfAbsent("progress", n);
        }
        if (be instanceof RangedActor r) {
            m.put("range", Lua.map("range", r.getRange(), "max", r.getMaxRange(), "visible", r.isRangeVisible()));
        }
        if (be instanceof SoulBindable s) {
            Soul soul = s.getBoundSoul();
            m.put("soul", soul != null && soul.hasEntity() ? Lua.toLua(soul.entityTypeId()) : null);
        }
        m.put("details", details);
    }

    private static List<Object> states(Set<MachineState> states) {
        List<Object> out = new ArrayList<>();
        for (MachineState s : states) out.add(Lua.map("type", Lua.toLua(s.type()), "text", s.component().getString()));
        return out;
    }

    private static RedstoneControl redstone(String mode) throws LuaException {
        return Lua.parseEnum(RedstoneControl.class, mode, "redstone mode");
    }

    private static void needRedstone(boolean supported) throws LuaException {
        if (!supported) throw new LuaException("This machine has no redstone control");
    }

    @LuaFunction(mainThread = true)
    public static Object getRedstoneMode(MachineBlockEntity be) {
        return be.supportsRedstoneControl() ? Lua.toLua(be.getRedstoneControl()) : null;
    }

    @LuaFunction(value = "getRedstoneMode", mainThread = true)
    public static Object getRedstoneModeLegacy(LegacyMachineBlockEntity be) {
        return be.supportsRedstoneControl() ? Lua.toLua(be.getRedstoneControl()) : null;
    }

    @LuaFunction(mainThread = true)
    public static void setRedstoneMode(MachineBlockEntity be, String mode) throws LuaException {
        needRedstone(be.supportsRedstoneControl());
        be.setRedstoneControl(redstone(mode));
    }

    @LuaFunction(value = "setRedstoneMode", mainThread = true)
    public static void setRedstoneModeLegacy(LegacyMachineBlockEntity be, String mode) throws LuaException {
        needRedstone(be.supportsRedstoneControl());
        be.setRedstoneControl(redstone(mode));
    }

    @LuaFunction(mainThread = true)
    public static boolean isEnabled(MachineBlockEntity be) {
        return !be.supportsRedstoneControl() || be.getRedstoneControl() != RedstoneControl.NEVER_ACTIVE;
    }

    @LuaFunction(value = "isEnabled", mainThread = true)
    public static boolean isEnabledLegacy(LegacyMachineBlockEntity be) {
        return !be.supportsRedstoneControl() || be.getRedstoneControl() != RedstoneControl.NEVER_ACTIVE;
    }

    /** Off is the machine's own "never active" mode. On is "always active", unless it already is in another working mode. */
    @LuaFunction(mainThread = true)
    public static void setEnabled(MachineBlockEntity be, boolean on) throws LuaException {
        needRedstone(be.supportsRedstoneControl());
        if (on != isEnabled(be)) be.setRedstoneControl(on ? RedstoneControl.ALWAYS_ACTIVE : RedstoneControl.NEVER_ACTIVE);
    }

    @LuaFunction(value = "setEnabled", mainThread = true)
    public static void setEnabledLegacy(LegacyMachineBlockEntity be, boolean on) throws LuaException {
        needRedstone(be.supportsRedstoneControl());
        if (on != isEnabledLegacy(be)) be.setRedstoneControl(on ? RedstoneControl.ALWAYS_ACTIVE : RedstoneControl.NEVER_ACTIVE);
    }

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getSideModes(MachineBlockEntity be) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Direction d : Direction.values()) m.put(d.getName(), Lua.toLua(be.getIOMode(d)));
        return m;
    }

    @LuaFunction(value = "getSideModes", mainThread = true)
    public static Map<String, Object> getSideModesLegacy(LegacyMachineBlockEntity be) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Direction d : Direction.values()) m.put(d.getName(), Lua.toLua(be.getIOMode(d)));
        return m;
    }

    @LuaFunction(mainThread = true)
    public static void setSideMode(MachineBlockEntity be, String side, String mode) throws LuaException {
        Direction d = Lua.side(side);
        IOMode io = Lua.parseEnum(IOMode.class, mode, "side mode");
        if (!be.isIOConfigMutable() || !be.supportsIOMode(d, io)) throw new LuaException("This machine doesn't allow '" + mode + "' on that side");
        be.setIOMode(d, io);
    }

    @LuaFunction(value = "setSideMode", mainThread = true)
    public static void setSideModeLegacy(LegacyMachineBlockEntity be, String side, String mode) throws LuaException {
        Direction d = Lua.side(side);
        IOMode io = Lua.parseEnum(IOMode.class, mode, "side mode");
        if (!be.isIOConfigMutable() || !be.supportsIOMode(d, io)) throw new LuaException("This machine doesn't allow '" + mode + "' on that side");
        be.setIOMode(d, io);
    }

    // ---- Machine-specific settings ----

    @LuaFunction(mainThread = true)
    public static void setRange(RangedActor be, int range, Optional<Boolean> visible) throws LuaException {
        Lua.between(range, 0, be.getMaxRange(), "Range");
        be.setActionRange(new ActionRange(range, visible.orElse(be.isRangeVisible())));
    }

    @LuaFunction(mainThread = true)
    public static Object getMode(AlloySmelterBlockEntity be) {
        return Lua.toLua(be.getMode());
    }

    @LuaFunction(mainThread = true)
    public static void setMode(AlloySmelterBlockEntity be, String mode) throws LuaException {
        be.setMode(Lua.parseEnum(AlloySmelterMode.class, mode, "mode"));
        be.setChanged();
    }

    @LuaFunction(value = "getMode", mainThread = true)
    public static Object getSpawnerMode(PoweredSpawnerBlockEntity be) {
        return Lua.toLua(be.getMode());
    }

    @LuaFunction(value = "setMode", mainThread = true)
    public static void setSpawnerMode(PoweredSpawnerBlockEntity be, String mode) throws LuaException {
        be.setMode(Lua.parseEnum(PoweredSpawnerMode.class, mode, "mode"));
        be.setChanged();
    }

    /** The two buttons in the Vat's own screen. */
    @LuaFunction(mainThread = true)
    public static void moveToOutput(VatBlockEntity be) {
        be.moveFluidToOutputTank();
    }

    @LuaFunction(mainThread = true)
    public static void dumpOutput(VatBlockEntity be) {
        be.dumpOutputTank();
    }

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getAnchor(TravelAnchorBlockEntity be) {
        return Lua.map("name", be.getName(), "icon", Lua.toLua(be.getIcon()), "visible", be.isVisible());
    }

    @LuaFunction(mainThread = true)
    public static void setAnchor(TravelAnchorBlockEntity be, Map<?, ?> t) throws LuaException {
        if (t.get("name") != null) be.setName(Lua.string(t.get("name"), "name"));
        if (t.get("icon") != null) be.setIcon(Lua.item(Lua.string(t.get("icon"), "icon")));
        if (t.get("visible") != null) be.setIsVisible(Lua.bool(t.get("visible"), "visible"));
    }

    // ---- Capacitor bank (the whole connected bank) ----

    @LuaFunction(value = "getStatus", mainThread = true)
    public static Map<String, Object> getBankStatus(CapacitorBankBlockEntity be) {
        Map<String, Object> m = Lua.status(be);
        var net = be.getNetwork();
        m.put("tier", Lua.toLua(be.tier()));
        if (net != null) {
            m.put("energy", Lua.map("stored", net.getTotalEnergyStored(), "capacity", net.getTotalMaxEnergyStored(),
                "input", net.getAddedEnergy(), "output", net.getSendEnergy()));
            m.put("blocks", net.positions().size());
        }
        m.put("redstoneMode", Lua.toLua(be.getRedstoneControl()));
        return m;
    }

    @LuaFunction(value = "setRedstoneMode", mainThread = true)
    public static void setBankRedstoneMode(CapacitorBankBlockEntity be, String mode) throws LuaException {
        be.setNetworkRedstoneControl(redstone(mode));
    }

    @LuaFunction(value = "setEnabled", mainThread = true)
    public static void setBankEnabled(CapacitorBankBlockEntity be, boolean on) {
        if (on != isBankEnabled(be)) be.setNetworkRedstoneControl(on ? RedstoneControl.ALWAYS_ACTIVE : RedstoneControl.NEVER_ACTIVE);
    }

    @LuaFunction(value = "isEnabled", mainThread = true)
    public static boolean isBankEnabled(CapacitorBankBlockEntity be) {
        return be.getRedstoneControl() != RedstoneControl.NEVER_ACTIVE;
    }

    @LuaFunction(value = "getSideModes", mainThread = true)
    public static Map<String, Object> getBankSideModes(CapacitorBankBlockEntity be) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Direction d : Direction.values()) m.put(d.getName(), Lua.toLua(be.getIOMode(d)));
        return m;
    }

    @LuaFunction(value = "setSideMode", mainThread = true)
    public static void setBankSideMode(CapacitorBankBlockEntity be, String side, String mode) throws LuaException {
        Direction d = Lua.side(side);
        IOMode io = Lua.parseEnum(IOMode.class, mode, "side mode");
        if (!be.supportsIOMode(d, io)) throw new LuaException("The capacitor bank doesn't allow '" + mode + "' on that side");
        be.setIOMode(d, io);
    }

    // ---- Conduits ----

    /** Every conduit in this block, with the settings of each side that connects to a machine. */
    @LuaFunction(mainThread = true)
    public static List<Object> getConduits(ConduitBundleBlockEntity be) {
        List<Object> out = new ArrayList<>();
        for (Holder<Conduit<?, ?>> c : be.getConduits()) {
            Map<String, Object> sides = new LinkedHashMap<>();
            for (Direction d : Direction.values()) {
                Map<String, Object> side = Lua.map("status", Lua.toLua(be.getConnectionStatus(c, d)));
                if (be.getConnectionStatus(c, d).toString().equalsIgnoreCase("CONNECTED_BLOCK")) side.put("config", Lua.toLua(be.getConnectionConfig(c, d)));
                sides.put(d.getName(), side);
            }
            out.add(Lua.map("name", Lua.toLua(c), "sides", sides));
        }
        return out;
    }

    /** Changes only the settings named in the table, the same ones getConduits() shows. */
    @LuaFunction(mainThread = true)
    public static Object setConduitConfig(ConduitBundleBlockEntity be, String conduit, String side, Map<?, ?> changes) throws LuaException {
        Direction d = Lua.side(side);
        Holder<Conduit<?, ?>> holder = null;
        for (Holder<Conduit<?, ?>> c : be.getConduits()) if (conduit.equals(Lua.toLua(c))) holder = c;
        if (holder == null) throw new LuaException("There is no conduit '" + conduit + "' here");
        if (!be.getConnectionStatus(holder, d).toString().equalsIgnoreCase("CONNECTED_BLOCK")) {
            throw new LuaException("That conduit isn't connected to a machine on the " + d.getName() + " side");
        }
        ConnectionConfig config = withChanges(be.getConnectionConfig(holder, d), changes);
        // Same as the conduit screen: switching both directions off disconnects, so refuse and keep the side reachable.
        if (!config.isConnected()) throw new LuaException("That would disconnect the conduit; leave insert or extract on");
        be.setConnectionConfig(holder, d, config);
        return Lua.toLua(be.getConnectionConfig(holder, d));
    }

    private static ConnectionConfig withChanges(ConnectionConfig config, Map<?, ?> changes) throws LuaException {
        RecordComponent[] parts = config.getClass().getRecordComponents();
        if (parts == null) throw new LuaException("This conduit's settings can't be changed");
        Set<Object> unused = new HashSet<>(changes.keySet());
        Class<?>[] types = new Class<?>[parts.length];
        Object[] values = new Object[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) {
                String name = parts[i].getName();
                types[i] = parts[i].getType();
                Object v = changes.get(name);
                values[i] = v == null ? parts[i].getAccessor().invoke(config) : value(types[i], v, name);
                unused.remove(name);
            }
            if (!unused.isEmpty()) throw new LuaException("Unknown setting '" + unused.iterator().next() + "' for this conduit");
            return (ConnectionConfig) config.getClass().getDeclaredConstructor(types).newInstance(values);
        } catch (ReflectiveOperationException e) {
            throw new LuaException("Could not change the settings: " + (e.getCause() != null ? e.getCause().getMessage() : e.getMessage()));
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object value(Class<?> type, Object v, String name) throws LuaException {
        if (type == boolean.class) return Lua.bool(v, name);
        if (type == int.class) return Lua.integer(v, name);
        if (type.isEnum()) return Lua.parseEnum((Class) type, Lua.string(v, name), name);
        throw new LuaException("'" + name + "' can't be changed");
    }
}
