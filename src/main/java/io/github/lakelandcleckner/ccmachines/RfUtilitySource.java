package io.github.lakelandcleckner.ccmachines;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.GenericPeripheral;
import mcjty.lib.varia.LevelTools;
import mcjty.rftoolsutility.modules.crafter.CrafterModule;
import mcjty.rftoolsutility.modules.crafter.blocks.CrafterBaseTE;
import mcjty.rftoolsutility.modules.crafter.data.CraftMode;
import mcjty.rftoolsutility.modules.crafter.data.CrafterData;
import mcjty.rftoolsutility.modules.crafter.data.CraftingRecipe;
import mcjty.rftoolsutility.modules.crafter.data.KeepMode;
import mcjty.rftoolsutility.modules.environmental.EnvironmentalModule;
import mcjty.rftoolsutility.modules.environmental.blocks.EnvironmentalControllerTileEntity;
import mcjty.rftoolsutility.modules.spawner.blocks.SpawnerTileEntity;
import mcjty.rftoolsutility.modules.teleporter.TeleportationTools;
import mcjty.rftoolsutility.modules.teleporter.blocks.DialingDeviceTileEntity;
import mcjty.rftoolsutility.modules.teleporter.blocks.MatterTransmitterTileEntity;
import mcjty.rftoolsutility.modules.teleporter.data.TeleportDestination;
import mcjty.rftoolsutility.modules.teleporter.data.TeleportDestinationClientInfo;
import mcjty.rftoolsutility.modules.teleporter.data.TransmitterInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

import java.util.*;

public final class RfUtilitySource implements GenericPeripheral {
    private static final UUID NOBODY = new UUID(0, 0);

    @Override
    public String id() {
        return CcMachines.MODID + ":rftoolsutility";
    }

    // ---- Dialing device. It acts for the player who placed it, so private transmitters and receivers stay private. ----

    private static UUID owner(DialingDeviceTileEntity be) {
        UUID id = be.getOwnerUUID();
        return id == null ? NOBODY : id;
    }

    @LuaFunction(mainThread = true)
    public static List<Object> getTransmitters(DialingDeviceTileEntity be) {
        List<Object> out = new ArrayList<>();
        for (TransmitterInfo t : be.searchTransmitters()) {
            Map<String, Object> m = Lua.map("name", t.name(), "pos", Lua.pos(t.coordinate()));
            TeleportDestination d = t.teleportDestination();
            if (d != null && d.isValid()) m.put("dialed", destination(d));
            out.add(m);
        }
        return out;
    }

    private static Map<String, Object> destination(TeleportDestination d) {
        Map<String, Object> m = Lua.pos(d.getCoordinate());
        m.put("name", d.getName());
        m.put("dimension", d.getDimension().location().toString());
        return m;
    }

    @LuaFunction(mainThread = true)
    public static List<Object> getReceivers(DialingDeviceTileEntity be) throws LuaException {
        List<Object> out = new ArrayList<>();
        var params = McJtySource.typed(Map.of("playerUuid", owner(be).toString(), "player", owner(be).toString()));
        for (Object o : be.executeServerCommandList("rftoolsutility.dialer.getReceivers", null, params, Object.class)) {
            if (o instanceof TeleportDestinationClientInfo i) out.add(destination(i.destination()));
        }
        return out;
    }

    /** Connects a transmitter to a receiver, both as listed by getTransmitters() and getReceivers(). */
    @LuaFunction(mainThread = true)
    public static Map<String, Object> dial(DialingDeviceTileEntity be, Map<?, ?> transmitter, Map<?, ?> receiver, Optional<Boolean> once) throws LuaException {
        BlockPos from = Lua.blockPos(transmitter.get("pos") != null ? transmitter.get("pos") : transmitter, "transmitter");
        BlockPos to = Lua.blockPos(receiver, "receiver");
        ResourceKey<Level> dim = LevelTools.getId(Lua.id(Lua.string(receiver.get("dimension"), "receiver.dimension")));
        if (be.searchTransmitters().stream().noneMatch(t -> t.coordinate().equals(from))) return Lua.fail("No transmitter there in range of this dialing device");
        return result(TeleportationTools.dial(be.getLevel(), be, owner(be), from, be.getLevel().dimension(), to, dim, once.orElse(false)));
    }

    /** Ends a transmitter's connection. */
    @LuaFunction(mainThread = true)
    public static Map<String, Object> interrupt(DialingDeviceTileEntity be, Map<?, ?> transmitter) throws LuaException {
        BlockPos from = Lua.blockPos(transmitter.get("pos") != null ? transmitter.get("pos") : transmitter, "transmitter");
        if (be.searchTransmitters().stream().noneMatch(t -> t.coordinate().equals(from))) return Lua.fail("No transmitter there in range of this dialing device");
        return result(TeleportationTools.dial(be.getLevel(), be, owner(be), from, be.getLevel().dimension(), null, null, false));
    }

    private static Map<String, Object> result(int status) {
        if (status == DialingDeviceTileEntity.DIAL_OK || status == DialingDeviceTileEntity.DIAL_INTERRUPTED) return Lua.ok();
        List<String> why = new ArrayList<>();
        reason(why, status, DialingDeviceTileEntity.DIAL_RECEIVER_BLOCKED_MASK, "receiver blocked");
        reason(why, status, DialingDeviceTileEntity.DIAL_TRANSMITTER_BLOCKED_MASK, "transmitter blocked");
        reason(why, status, DialingDeviceTileEntity.DIAL_INVALID_DESTINATION_MASK, "no receiver there");
        reason(why, status, DialingDeviceTileEntity.DIAL_DIALER_POWER_LOW_MASK, "dialing device low on power");
        reason(why, status, DialingDeviceTileEntity.DIAL_RECEIVER_POWER_LOW_MASK, "receiver low on power");
        reason(why, status, DialingDeviceTileEntity.DIAL_TRANSMITTER_NOACCESS, "no access to the transmitter");
        reason(why, status, DialingDeviceTileEntity.DIAL_RECEIVER_NOACCESS, "no access to the receiver");
        reason(why, status, DialingDeviceTileEntity.DIAL_INVALID_SOURCE_MASK, "transmitter not found");
        reason(why, status, DialingDeviceTileEntity.DIAL_DIMENSION_POWER_LOW_MASK, "dimension low on power");
        reason(why, status, DialingDeviceTileEntity.DIAL_INVALID_TRANSMITTER, "transmitter not found");
        return Lua.fail(why.isEmpty() ? "Dialing failed (" + status + ")" : String.join(", ", why));
    }

    private static void reason(List<String> why, int status, int mask, String text) {
        if ((status & mask) != 0 && !why.contains(text)) why.add(text);
    }

    @LuaFunction(mainThread = true)
    public static Object getDestination(MatterTransmitterTileEntity be) {
        TeleportDestination d = be.getTeleportDestination();
        return be.isDialed() && d != null && d.isValid() ? destination(d) : null;
    }

    // ---- Crafter ----

    @LuaFunction(mainThread = true)
    public static List<Object> getRecipes(CrafterBaseTE be) {
        List<Object> out = new ArrayList<>();
        for (int i = 0; i < be.getSupportedRecipes(); i++) {
            CraftingRecipe r = be.getRecipe(i);
            Map<String, Object> m = Lua.map("slot", i + 1, "result", Lua.item(r.getResult()), "mode", r.getCraftMode().getName(), "keep", r.getKeepOne().getName());
            Map<Integer, Object> grid = new TreeMap<>();
            List<ItemStack> items = r.convertTo3x3Grid();
            for (int g = 0; g < items.size(); g++) if (!items.get(g).isEmpty()) grid.put(g + 1, Lua.toLua(items.get(g).getItem()));
            m.put("grid", grid);
            out.add(m);
        }
        return out;
    }

    /** Sets a crafter slot from a table of item names by grid position 1 to 9. Fails when it isn't a real recipe. */
    @LuaFunction(mainThread = true)
    public static Map<String, Object> setRecipe(CrafterBaseTE be, int slot, Map<?, ?> grid, Optional<Map<?, ?>> options) throws LuaException {
        Lua.between(slot, 1, be.getSupportedRecipes(), "Slot");
        CraftMode mode = null;
        KeepMode keep = null;
        if (options.isPresent()) {
            Object m = options.get().get("mode"), k = options.get().get("keep");
            if (m != null) mode = named(CraftMode.values(), Lua.string(m, "mode"), "mode");
            if (k != null) keep = named(KeepMode.values(), Lua.string(k, "keep"), "keep");
        }
        ItemStack[] items = new ItemStack[9];
        for (int i = 0; i < 9; i++) {
            Object name = grid.get((double) (i + 1));
            items[i] = name == null ? ItemStack.EMPTY : new ItemStack(Lua.item(Lua.string(name, "grid[" + (i + 1) + "]")));
        }
        CraftingInput input = CraftingInput.of(3, 3, NonNullList.of(ItemStack.EMPTY, items));
        Level level = be.getLevel();
        ItemStack result = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).map(RecipeHolder::value)
            .map(r -> r.assemble(input, level.registryAccess())).orElse(ItemStack.EMPTY);
        if (result.isEmpty()) return Lua.fail("Those items don't make anything");
        CrafterData data = be.getData(CrafterModule.CRAFTER_DATA);
        CraftingRecipe recipe = data.getRecipeSafe(slot - 1).copy();
        recipe.setRecipe(items, result);
        if (mode != null) recipe.setCraftMode(mode);
        if (keep != null) recipe.setKeepOne(keep);
        store(be, data, slot, recipe);
        Map<String, Object> ok = Lua.ok();
        ok.put("result", Lua.item(result));
        return ok;
    }

    private static <T extends Enum<T> & mcjty.lib.varia.NamedEnum<T>> T named(T[] values, String name, String what) throws LuaException {
        List<String> options = new ArrayList<>();
        for (T v : values) {
            if (v.getName().equalsIgnoreCase(name)) return v;
            options.add(v.getName());
        }
        throw new LuaException("Unknown " + what + " '" + name + "', expected one of: " + String.join(", ", options));
    }

    @LuaFunction(mainThread = true)
    public static void clearRecipe(CrafterBaseTE be, int slot) throws LuaException {
        Lua.between(slot, 1, be.getSupportedRecipes(), "Slot");
        store(be, be.getData(CrafterModule.CRAFTER_DATA), slot, new CraftingRecipe());
    }

    private static void store(CrafterBaseTE be, CrafterData data, int slot, CraftingRecipe recipe) {
        be.setData(CrafterModule.CRAFTER_DATA, data.setRecipeSafe(slot - 1, recipe));
        be.noRecipesWork = false;
        be.markDirtyClient();
    }

    // ---- Spawner and environmental controller ----

    @LuaFunction(mainThread = true)
    public static List<Object> getMatter(SpawnerTileEntity be) {
        return List.of(be.getMatter(0), be.getMatter(1), be.getMatter(2));
    }

    /** The whole player list, as names. The mod's own env.addPlayer fails on a controller that has no players yet. */
    @LuaFunction(mainThread = true)
    public static void setPlayers(EnvironmentalControllerTileEntity be, Map<?, ?> names) throws LuaException {
        Set<String> players = new HashSet<>();
        for (Object o : names.values()) players.add(Lua.string(o, "player"));
        be.setData(EnvironmentalModule.ENVIRONMENTAL_DATA, be.getData(EnvironmentalModule.ENVIRONMENTAL_DATA).withPlayers(players));
        be.setChanged();
    }

    @LuaFunction(mainThread = true)
    public static List<Object> getModules(EnvironmentalControllerTileEntity be) {
        List<Object> out = new ArrayList<>();
        for (var m : be.getEnvironmentModules()) out.add(Lua.map("name", m.getClass().getSimpleName(), "rfPerTick", m.getRfPerTick()));
        return out;
    }
}
