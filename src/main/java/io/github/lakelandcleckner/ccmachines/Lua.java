package io.github.lakelandcleckner.ccmachines;

import dan200.computercraft.api.lua.LuaException;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.IFluidTank;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.*;

/** Conversions between Java objects and Lua values, shared by every source. */
final class Lua {
    private Lua() {}

    // ---- Java to Lua ----

    static Object toLua(Object o) {
        return toLua(o, 6);
    }

    private static Object toLua(Object o, int depth) {
        if (o == null || depth < 0) return null;
        if (o instanceof Boolean || o instanceof Number) return o;
        if (o instanceof String s) return ChatFormatting.stripFormatting(s);
        if (o instanceof Enum<?> e) return enumName(e);
        if (o instanceof Component c) return c.getString();
        if (o instanceof ResourceLocation || o instanceof UUID || o instanceof Character) return o.toString();
        if (o instanceof ResourceKey<?> k) return k.location().toString();
        if (o instanceof ItemStack s) return item(s);
        if (o instanceof FluidStack s) return fluid(s);
        if (o instanceof IFluidTank t) return tank(t);
        if (o instanceof BlockPos p) return pos(p);
        if (o instanceof GlobalPos p) {
            Map<String, Object> m = pos(p.pos());
            m.put("dimension", p.dimension().location().toString());
            return m;
        }
        if (o instanceof Item i) return BuiltInRegistries.ITEM.getKey(i).toString();
        if (o instanceof Block b) return BuiltInRegistries.BLOCK.getKey(b).toString();
        if (o instanceof Fluid f) return BuiltInRegistries.FLUID.getKey(f).toString();
        if (o instanceof EntityType<?> t) return BuiltInRegistries.ENTITY_TYPE.getKey(t).toString();
        if (o instanceof Holder<?> h) return h.unwrapKey().map(k -> (Object) k.location().toString()).orElse(null);
        if (o instanceof Optional<?> opt) return toLua(opt.orElse(null), depth);
        if (o instanceof Map<?, ?> map) {
            Map<Object, Object> out = new LinkedHashMap<>();
            map.forEach((k, v) -> {
                Object key = toLua(k, 0);
                if (key instanceof String || key instanceof Number) out.put(key, toLua(v, depth - 1));
            });
            return out;
        }
        if (o instanceof Collection<?> c) {
            List<Object> out = new ArrayList<>(c.size());
            for (Object v : c) out.add(toLua(v, depth - 1));
            return out;
        }
        if (o.getClass().isArray()) {
            List<Object> out = new ArrayList<>();
            for (int i = 0; i < Array.getLength(o); i++) out.add(toLua(Array.get(o, i), depth - 1));
            return out;
        }
        if (o instanceof Record r) return record(r, depth);
        return null;
    }

    private static Map<String, Object> record(Record r, int depth) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (var c : r.getClass().getRecordComponents()) {
            try {
                Method a = c.getAccessor();
                a.setAccessible(true);
                m.put(c.getName(), toLua(a.invoke(r), depth - 1));
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Leave out what can't be read.
            }
        }
        return m;
    }

    static String enumName(Enum<?> e) {
        return e instanceof StringRepresentable s ? s.getSerializedName().toLowerCase(Locale.ROOT) : e.name().toLowerCase(Locale.ROOT);
    }

    static Map<String, Object> item(ItemStack s) {
        if (s == null || s.isEmpty()) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
        m.put("count", s.getCount());
        m.put("displayName", s.getHoverName().getString());
        return m;
    }

    static Map<String, Object> fluid(FluidStack s) {
        if (s == null || s.isEmpty()) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", BuiltInRegistries.FLUID.getKey(s.getFluid()).toString());
        m.put("amount", s.getAmount());
        m.put("displayName", s.getHoverName().getString());
        return m;
    }

    static Map<String, Object> tank(IFluidTank t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fluid", fluid(t.getFluid()));
        m.put("amount", t.getFluidAmount());
        m.put("capacity", t.getCapacity());
        return m;
    }

    static Map<String, Object> pos(BlockPos p) {
        if (p == null) return null;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("x", p.getX());
        m.put("y", p.getY());
        m.put("z", p.getZ());
        return m;
    }

    static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    /** Status table every machine starts from. */
    static Map<String, Object> status(BlockEntity be) {
        return map("block", BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).toString(), "pos", pos(be.getBlockPos()));
    }

    static Map<String, Object> ok() {
        return map("ok", true);
    }

    static Map<String, Object> fail(String error) {
        return map("ok", false, "error", error);
    }

    // ---- Lua to Java ----

    static <E extends Enum<E>> E parseEnum(Class<E> type, String name, String what) throws LuaException {
        return parseEnum(type.getEnumConstants(), name, what);
    }

    static <E extends Enum<?>> E parseEnum(E[] values, String name, String what) throws LuaException {
        for (E e : values) {
            if (enumName(e).equalsIgnoreCase(name) || e.name().equalsIgnoreCase(name)) return e;
        }
        List<String> options = new ArrayList<>();
        for (E e : values) options.add(enumName(e));
        throw new LuaException("Unknown " + what + " '" + name + "', expected one of: " + String.join(", ", options));
    }

    static Direction side(String name) throws LuaException {
        return parseEnum(Direction.class, name, "side");
    }

    static int integer(Object v, String what) throws LuaException {
        if (v instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue())) return n.intValue();
        throw new LuaException(what + " must be a whole number");
    }

    static boolean bool(Object v, String what) throws LuaException {
        if (v instanceof Boolean b) return b;
        throw new LuaException(what + " must be true or false");
    }

    static String string(Object v, String what) throws LuaException {
        if (v instanceof String s) return s;
        throw new LuaException(what + " must be a string");
    }

    static BlockPos blockPos(Object v, String what) throws LuaException {
        if (v instanceof Map<?, ?> m && m.get("x") instanceof Number && m.get("y") instanceof Number && m.get("z") instanceof Number) {
            return new BlockPos(integer(m.get("x"), "x"), integer(m.get("y"), "y"), integer(m.get("z"), "z"));
        }
        throw new LuaException(what + " must be a table with x, y and z");
    }

    static ResourceLocation id(String name) throws LuaException {
        ResourceLocation id = ResourceLocation.tryParse(name);
        if (id == null) throw new LuaException("'" + name + "' is not a valid id");
        return id;
    }

    static Item item(String name) throws LuaException {
        Item item = BuiltInRegistries.ITEM.getOptional(id(name)).orElse(null);
        if (item == null || item == net.minecraft.world.item.Items.AIR) throw new LuaException("Unknown item '" + name + "'");
        return item;
    }

    static Fluid fluid(String name) throws LuaException {
        Fluid fluid = BuiltInRegistries.FLUID.getOptional(id(name)).orElse(null);
        if (fluid == null || fluid == Fluids.EMPTY) throw new LuaException("Unknown fluid '" + name + "'");
        return fluid;
    }

    static int between(int value, int min, int max, String what) throws LuaException {
        if (value < min || value > max) throw new LuaException(what + " must be between " + min + " and " + max);
        return value;
    }

    // ---- Reflection, for state a mod keeps private ----

    static Object field(Object owner, Class<?> declaring, String name) {
        try {
            Field f = declaring.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(owner);
        } catch (ReflectiveOperationException | RuntimeException e) {
            CcMachines.LOG.debug("Can't read {}.{}", declaring.getName(), name, e);
            return null;
        }
    }

    private static final Map<Class<?>, List<Method>> GETTERS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Set<String> SKIP = Set.of("getClass", "getType", "getBlockPos", "getBlockState", "getLevel", "hasLevel", "isRemoved",
        "getUpdateTag", "getModelData", "getOrCalculateID", "getUpdatePacket", "getCurrentLevelClientSide", "getDirection",
        "getOwner", "getOwnerUUID", "getOwnerName", "getMachineOwner", "getMachineOwnerOrRandom", "getCurrentUser", "getPersistentData",
        "getContainerSize", "getMaxStackSize", "isEmpty", "getRenderBoundingBox", "getAABBForRender");

    /** Simple values from the public no-argument getters a machine adds below {@code base}. */
    static Map<String, Object> details(Object target, Class<?> base) {
        Map<String, Object> out = new TreeMap<>();
        for (Method m : GETTERS.computeIfAbsent(target.getClass(), c -> findGetters(c, base))) {
            try {
                Object v = toLua(m.invoke(target), 1);
                if (v != null) out.put(propertyName(m.getName()), v);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                // A getter that needs state this machine doesn't have right now.
            }
        }
        return out;
    }

    private static List<Method> findGetters(Class<?> c, Class<?> base) {
        List<Method> out = new ArrayList<>();
        Set<String> seen = new HashSet<>(SKIP);
        for (; c != null && c != base && c != Object.class && c != BlockEntity.class; c = c.getSuperclass()) {
            Method[] methods;
            try {
                methods = c.getDeclaredMethods();
            } catch (LinkageError | RuntimeException e) {
                continue; // Refers to client-only classes; the named methods still work.
            }
            for (Method m : methods) {
                int mod = m.getModifiers();
                if (!Modifier.isPublic(mod) || Modifier.isStatic(mod) || m.isSynthetic() || m.getParameterCount() != 0) continue;
                String n = m.getName();
                boolean getter = prefix(n, "get") || prefix(n, "is") || prefix(n, "has") || prefix(n, "supports") || prefix(n, "requires");
                if (!getter || !simple(m.getReturnType()) || !seen.add(n)) continue;
                try {
                    m.setAccessible(true);
                    out.add(m);
                } catch (RuntimeException ignored) {
                    // Not accessible, skip.
                }
            }
        }
        return out;
    }

    private static boolean prefix(String name, String p) {
        return name.length() > p.length() && name.startsWith(p) && Character.isUpperCase(name.charAt(p.length()));
    }

    private static boolean simple(Class<?> t) {
        return t.isPrimitive() && t != void.class || Number.class.isAssignableFrom(t) || t == Boolean.class || t == String.class || t.isEnum()
            || t == BlockPos.class || t == ResourceLocation.class || t == EntityType.class || IFluidTank.class.isAssignableFrom(t);
    }

    private static String propertyName(String n) {
        if (!n.startsWith("get")) return n;
        n = n.substring(3);
        return Character.toLowerCase(n.charAt(0)) + n.substring(1);
    }

    /** Sets a boolean blockstate and tells clients. */
    static void setState(BlockEntity be, BooleanProperty property, boolean value) {
        BlockState state = be.getBlockState();
        if (state.getValue(property) != value) be.getLevel().setBlock(be.getBlockPos(), state.setValue(property, value), 3);
    }

    /** Without telling the neighbours: fans and saws go back to their redstone state on any neighbour update, so a row would switch itself off. */
    static void setStateQuietly(BlockEntity be, BooleanProperty property, boolean value) {
        BlockState state = be.getBlockState();
        if (state.getValue(property) != value) be.getLevel().setBlock(be.getBlockPos(), state.setValue(property, value), 2);
    }

    /** Saves the block entity and resends it to clients. */
    static void sync(BlockEntity be) {
        be.setChanged();
        be.getLevel().sendBlockUpdated(be.getBlockPos(), be.getBlockState(), be.getBlockState(), 3);
    }
}
