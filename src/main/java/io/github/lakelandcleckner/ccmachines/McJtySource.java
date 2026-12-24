package io.github.lakelandcleckner.ccmachines;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.GenericPeripheral;
import dan200.computercraft.api.peripheral.PeripheralType;
import mcjty.lib.tileentity.AnnotationHolder;
import mcjty.lib.tileentity.GenericTileEntity;
import mcjty.lib.tileentity.ValueHolder;
import mcjty.lib.typed.Key;
import mcjty.lib.typed.Type;
import mcjty.lib.typed.TypedMap;
import mcjty.lib.varia.NamedEnum;
import mcjty.lib.varia.RedstoneMode;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;

/** All RFTools and XNet blocks share one base class that lists their screen's settings and buttons by name. */
public final class McJtySource implements GenericPeripheral {
    @Override
    public String id() {
        return CcMachines.MODID + ":mcjtylib";
    }

    @Override
    public PeripheralType getType() {
        return PeripheralType.ofAdditional("rftools_machine");
    }

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getStatus(GenericTileEntity be) {
        Map<String, Object> m = Lua.status(be);
        if (hasRedstoneMode(be)) {
            m.put("redstoneMode", redstoneName(be.getRSMode()));
            m.put("enabled", be.isMachineEnabled());
        }
        m.put("settings", getSettings(be));
        m.put("details", Lua.details(be, GenericTileEntity.class));
        return m;
    }

    // ---- Settings ----

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getSettings(GenericTileEntity be) {
        Map<String, Object> out = new TreeMap<>();
        be.getValueMap().forEach((name, holder) -> {
            if (name.equals("rsmode")) return; // Covered by get/setRedstoneMode.
            try {
                out.put(name, Lua.toLua(read(be, holder)));
            } catch (RuntimeException ignored) {
                // Not readable in this state.
            }
        });
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Object read(GenericTileEntity be, ValueHolder<?, ?> holder) {
        return ((ValueHolder<GenericTileEntity, Object>) holder).getter().apply(be);
    }

    /** The type of each setting, and the allowed values when it is a choice. */
    @LuaFunction(mainThread = true)
    public static Map<String, Object> getSettingOptions(GenericTileEntity be) {
        Map<String, Object> out = new TreeMap<>();
        be.getValueMap().forEach((name, holder) -> {
            if (name.equals("rsmode")) return;
            Map<String, Object> m = Lua.map("type", typeName(holder.key().type()));
            List<String> options = options(holder);
            if (options != null) m.put("options", options);
            out.put(name, m);
        });
        return out;
    }

    private static String typeName(Type<?> t) {
        if (t == Type.BOOLEAN) return "boolean";
        if (t == Type.INTEGER || t == Type.LONG || t == Type.FLOAT || t == Type.DOUBLE) return "number";
        return t == Type.BLOCKPOS ? "position" : t == Type.STRING ? "string" : t.getType().getSimpleName().toLowerCase(Locale.ROOT);
    }

    private static List<String> options(ValueHolder<?, ?> holder) {
        NamedEnum<?>[] values = findOptions(holder.setter(), 3);
        if (values == null) return null;
        List<String> out = new ArrayList<>();
        for (NamedEnum<?> v : values) out.add(v.getName());
        return out;
    }

    /** The setter of a choice is a lambda that holds the list of choices; there is no public way to ask for it. */
    private static NamedEnum<?>[] findOptions(Object o, int depth) {
        if (o == null || depth == 0) return null;
        if (o instanceof NamedEnum<?>[] values) return values;
        if (!o.getClass().isHidden()) return null;
        for (Field f : o.getClass().getDeclaredFields()) {
            try {
                f.setAccessible(true);
                NamedEnum<?>[] found = findOptions(f.get(o), depth - 1);
                if (found != null) return found;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Then the options stay unknown and setSetting checks by reading back.
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    @LuaFunction(mainThread = true)
    public static Object setSetting(GenericTileEntity be, String name, Object value) throws LuaException {
        ValueHolder<GenericTileEntity, Object> holder = (ValueHolder<GenericTileEntity, Object>) be.getValueMap().get(name);
        if (holder == null || name.equals("rsmode")) {
            throw new LuaException("Unknown setting '" + name + "', this block has: " + String.join(", ", getSettings(be).keySet()));
        }
        Object converted = convert(holder.key().type(), value, name);
        List<String> options = options(holder);
        if (options != null) {
            String match = null;
            for (String o : options) if (o.equalsIgnoreCase(converted.toString())) match = o;
            if (match == null) throw new LuaException("'" + name + "' must be one of: " + String.join(", ", options));
            converted = match;
        }
        Object before = holder.getter().apply(be);
        try {
            holder.setter().accept(be, converted);
            Object after = holder.getter().apply(be);
            be.setChanged();
            be.markDirtyClient();
            return Lua.toLua(after);
        } catch (RuntimeException e) {
            holder.setter().accept(be, before);
            throw new LuaException("'" + name + "' doesn't accept that value");
        }
    }

    private static Object convert(Type<?> type, Object v, String name) throws LuaException {
        if (type == Type.BOOLEAN) return Lua.bool(v, name);
        if (type == Type.STRING) return Lua.string(v, name);
        if (type == Type.INTEGER) return Lua.integer(v, name);
        if (type == Type.BLOCKPOS) return Lua.blockPos(v, name);
        if (v instanceof Number n) {
            if (type == Type.LONG) return n.longValue();
            if (type == Type.FLOAT) return n.floatValue();
            if (type == Type.DOUBLE) return n.doubleValue();
        }
        throw new LuaException("'" + name + "' can't be set to that kind of value");
    }

    // ---- Redstone mode ----

    private static boolean hasRedstoneMode(GenericTileEntity be) {
        try {
            for (Class<?> c = be.getClass(); c != null; c = c.getSuperclass()) {
                for (Method m : c.getDeclaredMethods()) {
                    if (m.getName().equals("needsRedstoneMode") && m.getParameterCount() == 0) {
                        m.setAccessible(true);
                        return (Boolean) m.invoke(be);
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // Treat as not supported.
        }
        return false;
    }

    private static String redstoneName(RedstoneMode mode) {
        return switch (mode) {
            case REDSTONE_IGNORED -> "ignored";
            case REDSTONE_OFFREQUIRED -> "off";
            case REDSTONE_ONREQUIRED -> "on";
        };
    }

    @LuaFunction(mainThread = true)
    public static Object getRedstoneMode(GenericTileEntity be) {
        return hasRedstoneMode(be) ? redstoneName(be.getRSMode()) : null;
    }

    @LuaFunction(mainThread = true)
    public static void setRedstoneMode(GenericTileEntity be, String mode) throws LuaException {
        if (!hasRedstoneMode(be)) throw new LuaException("This block has no redstone mode");
        for (RedstoneMode r : RedstoneMode.values()) {
            if (redstoneName(r).equals(mode)) {
                be.setRSMode(r);
                return;
            }
        }
        throw new LuaException("Unknown redstone mode '" + mode + "', expected one of: ignored, off, on");
    }

    @LuaFunction(mainThread = true)
    public static boolean isEnabled(GenericTileEntity be) {
        return !hasRedstoneMode(be) || be.isMachineEnabled();
    }

    /** RFTools has no plain off switch, so off picks the redstone mode that the current signal doesn't satisfy. */
    @LuaFunction(mainThread = true)
    public static void setEnabled(GenericTileEntity be, boolean on) throws LuaException {
        if (!hasRedstoneMode(be)) throw new LuaException("This block can't be switched on and off");
        if (on == be.isMachineEnabled()) return;
        be.setRSMode(on ? RedstoneMode.REDSTONE_IGNORED : be.getPowerLevel() > 0 ? RedstoneMode.REDSTONE_OFFREQUIRED : RedstoneMode.REDSTONE_ONREQUIRED);
    }

    // ---- Screen buttons ----

    private static Set<String> commands(GenericTileEntity be, String kind) {
        AnnotationHolder holder = AnnotationHolder.annotations.get(be.getClass());
        Object map = holder == null ? null : Lua.field(holder, AnnotationHolder.class, kind);
        Set<String> out = new TreeSet<>();
        if (map instanceof Map<?, ?> m) for (Object k : m.keySet()) out.add(k.toString());
        return out;
    }

    @LuaFunction(mainThread = true)
    public static List<String> getCommands(GenericTileEntity be) {
        Set<String> all = commands(be, "serverCommands");
        all.addAll(commands(be, "serverCommandsWithResult"));
        all.addAll(commands(be, "serverCommandsWithListResult"));
        all.remove("generic.syncBinding");
        all.remove("mcjtylib.setRsMode");
        return new ArrayList<>(all);
    }

    /** Presses a button of the block's screen. Parameters are a table of names to values. */
    @LuaFunction(mainThread = true)
    public static Object runCommand(GenericTileEntity be, String command, Optional<Map<?, ?>> params) throws LuaException {
        if (!getCommands(be).contains(command)) throw new LuaException("Unknown command '" + command + "', see getCommands()");
        TypedMap map = typed(params.orElse(Map.of()));
        Player player = FakePlayerFactory.getMinecraft((ServerLevel) be.getLevel());
        try {
            if (commands(be, "serverCommands").contains(command)) {
                be.executeServerCommand(command, player, map);
                return true;
            }
            if (commands(be, "serverCommandsWithResult").contains(command)) return fromTyped(be.executeServerCommandWR(command, player, map));
            List<Object> out = new ArrayList<>();
            for (Object o : be.executeServerCommandList(command, player, map, Object.class)) out.add(Lua.toLua(o));
            return out;
        } catch (RuntimeException e) {
            throw new LuaException("The block refused '" + command + "', check its parameters (" + e.getClass().getSimpleName() + ")");
        }
    }

    static Map<String, Object> fromTyped(TypedMap map) {
        if (map == null) return null;
        Map<String, Object> out = new TreeMap<>();
        map.map().forEach((k, v) -> out.put(k.name(), Lua.toLua(v)));
        return out;
    }

    /** McJtyLib looks parameters up by name and type, so each value is stored under every type it could stand for. */
    static TypedMap typed(Map<?, ?> params) throws LuaException {
        Map<Key<?>, Object> out = new HashMap<>();
        for (var e : params.entrySet()) {
            String name = e.getKey().toString();
            Object v = e.getValue();
            if (v instanceof Number n) {
                out.put(new Key<>(name, Type.INTEGER), n.intValue());
                out.put(new Key<>(name, Type.LONG), n.longValue());
                out.put(new Key<>(name, Type.FLOAT), n.floatValue());
                out.put(new Key<>(name, Type.DOUBLE), n.doubleValue());
            } else if (v instanceof Boolean) {
                out.put(new Key<>(name, Type.BOOLEAN), v);
            } else if (v instanceof String s) {
                out.put(new Key<>(name, Type.STRING), s);
                try {
                    out.put(new Key<>(name, Type.UUID), UUID.fromString(s));
                } catch (IllegalArgumentException ignored) {
                    // Just text.
                }
            } else if (v instanceof Map<?, ?> m && m.get("name") instanceof String item) {
                out.put(new Key<>(name, Type.ITEMSTACK), new ItemStack(Lua.item(item), m.get("count") instanceof Number c ? c.intValue() : 1));
            } else {
                BlockPos pos = Lua.blockPos(v, name);
                out.put(new Key<>(name, Type.BLOCKPOS), pos);
            }
        }
        return new TypedMap(out);
    }
}
