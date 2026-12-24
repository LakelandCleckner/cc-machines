package io.github.lakelandcleckner.ccmachines;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.GenericPeripheral;
import dan200.computercraft.api.peripheral.PeripheralType;
import mcjty.lib.varia.JSonTools;
import mcjty.lib.varia.OrientationTools;
import mcjty.rftoolsbase.api.xnet.channels.IConnectorSettings;
import mcjty.rftoolsbase.api.xnet.keys.SidedConsumer;
import mcjty.xnet.XNet;
import mcjty.xnet.client.ConnectedBlockClientInfo;
import mcjty.xnet.modules.controller.ChannelInfo;
import mcjty.xnet.client.ConnectorInfo;
import mcjty.xnet.modules.cables.blocks.ConnectorBlock;
import mcjty.xnet.modules.cables.blocks.ConnectorTileEntity;
import mcjty.xnet.modules.controller.blocks.TileEntityController;
import mcjty.rftoolsbase.api.xnet.keys.SidedPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** XNet: channels and connectors, with the same settings the controller's screen has. */
public final class XNetSource implements GenericPeripheral {
    @Override
    public String id() {
        return CcMachines.MODID + ":xnet";
    }

    @Override
    public PeripheralType getType() {
        return PeripheralType.ofAdditional("xnet");
    }

    // ---- Reading ----

    /** The block types this XNet can route, such as "xnet.item" or "xnet.energy". */
    @LuaFunction(mainThread = true)
    public static List<String> getChannelTypes(TileEntityController be) {
        return new ArrayList<>(new TreeSet<>(XNet.xNetApi.getChannels().keySet()));
    }

    /** Every machine a connector touches. Pass one of these tables to the connector functions. */
    @LuaFunction(mainThread = true)
    public static List<Object> getConnectedBlocks(TileEntityController be) throws LuaException {
        List<Object> out = new ArrayList<>();
        for (ConnectedBlockClientInfo i : be.executeServerCommandList("xnet.controller.getConnectedBlocks", null, McJtySource.typed(Map.of()), ConnectedBlockClientInfo.class)) {
            Map<String, Object> m = position(i.getPos());
            m.put("name", i.getName());
            m.put("block", be.getLevel().getBlockState(i.getPos().pos()).getBlock().getName().getString());
            out.add(m);
        }
        return out;
    }

    private static Map<String, Object> position(SidedPos p) {
        Map<String, Object> m = Lua.pos(p.pos());
        m.put("side", p.side().getName());
        return m;
    }

    @LuaFunction(mainThread = true)
    public static List<Object> getChannels(TileEntityController be) {
        List<Object> out = new ArrayList<>();
        List<ChannelInfo> channels = be.getChannels();
        for (int i = 0; i < channels.size(); i++) {
            ChannelInfo c = channels.get(i);
            if (c == null || c.isEmpty()) continue;
            Map<String, Object> m = Lua.map("channel", i + 1, "type", c.getType().getID(), "name", c.getChannelName(), "enabled", c.isEnabled(),
                "settings", fromJson(c.getChannelSettings().writeToJson()));
            List<Object> connectors = new ArrayList<>();
            for (ConnectorInfo info : c.getConnectors().values()) {
                SidedPos p = position(be, info.getId());
                if (p == null) continue;
                Map<String, Object> k = position(p);
                k.put("advanced", info.isAdvanced());
                k.put("settings", fromJson(info.getConnectorSettings().writeToJson()));
                connectors.add(k);
            }
            m.put("connectors", connectors);
            out.add(m);
        }
        return out;
    }

    private static SidedPos position(TileEntityController be, SidedConsumer id) {
        BlockPos connector = be.findConsumerPosition(id.consumerId());
        return connector == null ? null : new SidedPos(connector.relative(id.side()), id.side().getOpposite());
    }

    // ---- Channels ----

    private static int index(int channel) throws LuaException {
        return Lua.between(channel, 1, ChannelInfo.MAX_CHANNELS, "Channel") - 1;
    }

    private static ChannelInfo channel(TileEntityController be, int channel) throws LuaException {
        ChannelInfo c = be.getChannels().get(index(channel));
        if (c == null || c.isEmpty()) throw new LuaException("Channel " + channel + " is empty");
        return c;
    }

    @LuaFunction(mainThread = true)
    public static void createChannel(TileEntityController be, int channel, String type, Optional<String> name) throws LuaException {
        int i = index(channel);
        ChannelInfo old = be.getChannels().get(i);
        if (old != null && !old.isEmpty()) throw new LuaException("Channel " + channel + " is in use; remove it first");
        if (!getChannelTypes(be).contains(type)) throw new LuaException("Unknown channel type '" + type + "', expected one of: " + String.join(", ", getChannelTypes(be)));
        be.executeServerCommand("controller.createChannel", null, McJtySource.typed(Map.of("index", i, "type", type)));
        if (name.isPresent()) channel(be, channel).setChannelName(name.get());
        be.markAsDirty();
    }

    @LuaFunction(mainThread = true)
    public static void removeChannel(TileEntityController be, int channel) throws LuaException {
        channel(be, channel);
        be.executeServerCommand("controller.removeChannel", null, McJtySource.typed(Map.of("index", index(channel))));
        be.markAsDirty();
    }

    /** {enabled=true, name="Ores", settings={...}}; only what the table names is changed. */
    @LuaFunction(mainThread = true)
    public static void setChannel(TileEntityController be, int channel, Map<?, ?> t) throws LuaException {
        ChannelInfo c = channel(be, channel);
        if (t.get("settings") instanceof Map<?, ?> s) {
            var cs = c.getChannelSettings();
            apply(cs, cs::writeToJson, cs::readFromJson, s, true);
        }
        if (t.get("enabled") != null) c.setEnabled(Lua.bool(t.get("enabled"), "enabled"));
        if (t.get("name") != null) c.setChannelName(Lua.string(t.get("name"), "name"));
        be.markAsDirty();
    }

    // ---- Connectors ----

    private static SidedPos sided(Map<?, ?> t) throws LuaException {
        return new SidedPos(Lua.blockPos(t, "block"), Lua.side(Lua.string(t.get("side"), "block.side")));
    }

    private static ConnectorInfo connector(TileEntityController be, int channel, SidedPos pos) throws LuaException {
        for (ConnectorInfo info : channel(be, channel).getConnectors().values()) if (pos.equals(position(be, info.getId()))) return info;
        return null;
    }

    private static Map<String, Object> params(int channel, SidedPos pos) throws LuaException {
        int side = Arrays.asList(OrientationTools.DIRECTION_VALUES).indexOf(pos.side());
        return Map.of("channel", index(channel), "pos", Lua.pos(pos.pos()), "side", side);
    }

    /** Adds the block to a channel, or changes its settings there. Settings use the names getChannels() shows. */
    @LuaFunction(mainThread = true)
    public static Object setConnector(TileEntityController be, int channel, Map<?, ?> block, Optional<Map<?, ?>> settings) throws LuaException {
        SidedPos pos = sided(block);
        ConnectorInfo info = connector(be, channel, pos);
        if (info == null) {
            if (!be.getConnectedBlockPositions().contains(pos)) throw new LuaException("That block isn't connected to this controller, see getConnectedBlocks()");
            be.executeServerCommand("controller.createConnector", null, McJtySource.typed(params(channel, pos)));
            info = connector(be, channel, pos);
            if (info == null) throw new LuaException("The connector could not be created");
        }
        IConnectorSettings s = info.getConnectorSettings();
        if (settings.isPresent()) {
            boolean advanced = ConnectorBlock.isAdvancedConnector(be.getLevel(), pos.pos().relative(pos.side()));
            apply(s, s::writeToJson, s::readFromJson, settings.get(), advanced);
        }
        be.markAsDirty();
        return fromJson(s.writeToJson());
    }

    @LuaFunction(mainThread = true)
    public static void removeConnector(TileEntityController be, int channel, Map<?, ?> block) throws LuaException {
        SidedPos pos = sided(block);
        if (connector(be, channel, pos) == null) throw new LuaException("That block isn't on channel " + channel);
        be.executeServerCommand("controller.removeConnector", null, McJtySource.typed(params(channel, pos)));
        be.markAsDirty();
    }

    /** Names the connector that touches a block, or allows or stops it connecting on that side. */
    @LuaFunction(mainThread = true)
    public static void nameConnector(TileEntityController be, Map<?, ?> block, String name) throws LuaException {
        SidedPos pos = sided(block);
        if (!be.getConnectedBlockPositions().contains(pos) || !(be.getLevel().getBlockEntity(pos.pos().relative(pos.side())) instanceof ConnectorTileEntity c)) {
            throw new LuaException("That block isn't connected to this controller, see getConnectedBlocks()");
        }
        c.setConnectorName(name);
        c.setChanged();
        c.markDirtyClient();
    }

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getSides(ConnectorTileEntity be) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Direction d : Direction.values()) m.put(d.getName(), be.isEnabled(d));
        return m;
    }

    @LuaFunction(mainThread = true)
    public static void setSide(ConnectorTileEntity be, String side, boolean enabled) throws LuaException {
        be.setEnabled(Lua.side(side), enabled);
    }

    // ---- JSON, which is how XNet copies channels ----

    /** Unknown names are refused, because XNet would silently ignore them. */
    /**
     * Changes some settings through XNet's own copy/paste format. XNet quietly drops what it doesn't understand, so the
     * result is read back, and the old settings are restored if a change didn't stick.
     */
    private static void apply(Object target, Supplier<JsonObject> write, Consumer<JsonObject> read, Map<?, ?> changes, boolean advanced) throws LuaException {
        JsonObject before = write.get();
        if (before == null) throw new LuaException("This type has no settings");
        LuaException problem = null;
        try {
            JsonObject wanted = merge(before.deepCopy(), changes);
            read.accept(wanted);
            JsonObject after = write.get();
            for (Object key : changes.keySet()) {
                String k = key.toString();
                JsonElement want = wanted.get(k), got = after.get(k);
                boolean same = want == null || k.matches("flt\\d*") && got != null || matches(want, got);
                if (!same) problem = new LuaException("Unknown setting or value for '" + k + "'" + allowed(target, k));
            }
            if (!advanced && problem == null && (after.has("advancedneeded") && after.get("advancedneeded").getAsBoolean()
                || !Objects.equals(before.get("facingoverride"), after.get("facingoverride")))) {
                problem = new LuaException("Only an advanced connector can do that");
            }
        } catch (RuntimeException e) {
            problem = new LuaException("Those settings aren't accepted");
        }
        if (problem != null) read.accept(before);
        // The compiled item filter is only cleared by XNet's own screen
        Field matcher = field(target, "matcher");
        if (matcher != null) {
            try {
                matcher.set(target, null);
            } catch (ReflectiveOperationException e) {
                throw new LuaException("Settings changed, but the filter could not be refreshed");
            }
        }
        if (problem != null) throw problem;
    }

    /** Whether everything asked for was taken over. A value XNet doesn't know would be left empty, and crash the server when it saves. */
    private static boolean matches(JsonElement want, JsonElement got) {
        if (got == null) return false;
        if (want instanceof JsonObject w) {
            return got instanceof JsonObject g && w.entrySet().stream().allMatch(e -> e.getKey().equals("filter") ? g.has("filter") : matches(e.getValue(), g.get(e.getKey())));
        }
        if (want instanceof JsonArray w) {
            if (!(got instanceof JsonArray g) || w.size() != g.size()) return false;
            for (int i = 0; i < w.size(); i++) if (!matches(w.get(i), g.get(i))) return false;
            return true;
        }
        if (!(want instanceof JsonPrimitive w) || !(got instanceof JsonPrimitive g)) return false;
        return w.isNumber() && g.isNumber() ? w.getAsDouble() == g.getAsDouble() : w.getAsString().equals(g.getAsString());
    }

    private static Field field(Object target, String name) {
        for (Class<?> c = target.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getName().equalsIgnoreCase(name)) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        return null;
    }

    private static String allowed(Object target, String key) {
        Field f = field(target, key);
        if (f == null || !f.getType().isEnum()) return "";
        return ", expected one of " + Arrays.stream(f.getType().getEnumConstants()).map(e -> ((Enum<?>) e).name()).collect(Collectors.joining(", "));
    }

    /** The number boxes that may be left empty. */
    private static final Set<String> OPTIONAL = Set.of("priority", "count", "extractAmount", "rate", "minmax");

    private static JsonObject merge(JsonObject now, Map<?, ?> changes) throws LuaException {
        for (var e : changes.entrySet()) {
            String k = e.getKey().toString();
            Object v = e.getValue();
            boolean filter = k.matches("flt\\d*");
            if (filter && v instanceof String item) {
                if (item.isEmpty()) now.remove(k);
                else now.add(k, JSonTools.itemStackToJson(new ItemStack(Lua.item(item))));
            } else if ("".equals(v) && OPTIONAL.contains(k)) {
                now.remove(k); // no limit
            } else {
                now.add(k, toJson(v));
            }
        }
        return now;
    }

    private static JsonElement toJson(Object v) throws LuaException {
        if (v instanceof Boolean b) return new JsonPrimitive(b);
        if (v instanceof Double d && d == Math.rint(d)) return new JsonPrimitive(d.longValue());
        if (v instanceof Number n) return new JsonPrimitive(n);
        if (v instanceof Map<?, ?> m) {
            if (m.get(1.0) != null) { // a list, such as the sensors of a logic connector
                JsonArray a = new JsonArray();
                for (int i = 1; m.get((double) i) != null; i++) a.add(toJson(m.get((double) i)));
                return a;
            }
            JsonObject o = new JsonObject();
            for (var e : m.entrySet()) {
                String k = e.getKey().toString();
                if (e.getValue() instanceof String t) {
                    if (!k.equals("filter")) o.add(k, new JsonPrimitive(t));
                    else if (!t.isEmpty()) o.add(k, JSonTools.itemStackToJson(new ItemStack(Lua.item(t))));
                } else {
                    o.add(k, toJson(e.getValue()));
                }
            }
            return o;
        }
        return new JsonPrimitive(String.valueOf(v).toUpperCase(Locale.ROOT)); // the only text settings are option names
    }

    private static Object fromJson(JsonElement e) {
        if (e == null || e.isJsonNull()) return null;
        if (e instanceof JsonObject o) {
            Map<String, Object> m = new TreeMap<>();
            o.entrySet().forEach(x -> m.put(x.getKey(), fromJson(x.getValue())));
            return m;
        }
        if (e instanceof JsonArray a) {
            List<Object> l = new ArrayList<>();
            a.forEach(x -> l.add(fromJson(x)));
            return l;
        }
        JsonPrimitive p = e.getAsJsonPrimitive();
        return p.isBoolean() ? (Object) p.getAsBoolean() : p.isNumber() ? (Object) p.getAsDouble() : p.getAsString();
    }
}
