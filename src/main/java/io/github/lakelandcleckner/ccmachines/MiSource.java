package io.github.lakelandcleckner.ccmachines;

import aztech.modern_industrialization.inventory.AbstractConfigurableStack;
import aztech.modern_industrialization.inventory.ConfigurableFluidStack;
import aztech.modern_industrialization.inventory.ConfigurableItemStack;
import aztech.modern_industrialization.machines.MachineBlockEntity;
import aztech.modern_industrialization.machines.blockentities.multiblocks.NuclearReactorMultiblockBlockEntity;
import aztech.modern_industrialization.machines.components.*;
import aztech.modern_industrialization.machines.guicomponents.ShapeSelection;
import aztech.modern_industrialization.machines.multiblocks.MultiblockMachineBlockEntity;
import aztech.modern_industrialization.machines.recipe.MachineRecipe;
import aztech.modern_industrialization.nuclear.NeutronType;
import aztech.modern_industrialization.nuclear.NuclearGrid;
import aztech.modern_industrialization.nuclear.NuclearTile;
import aztech.modern_industrialization.util.Simulation;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.GenericPeripheral;
import dan200.computercraft.api.peripheral.PeripheralType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/** Modern Industrialization and the add-ons built on its machine classes (Extended Industrialization, Industrialization Overdrive). */
public final class MiSource implements GenericPeripheral {
    private static final int MAX_RECIPES = 200;

    @Override
    public String id() {
        return CcMachines.MODID + ":modern_industrialization";
    }

    @Override
    public PeripheralType getType() {
        return PeripheralType.ofAdditional("mi_machine");
    }

    // ---- Reading ----

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getStatus(MachineBlockEntity be) {
        Map<String, Object> m = Lua.status(be);
        var c = be.components;
        m.put("enabled", !MachineSwitch.isOff(be));
        IsActiveComponent active = c.getNullable(IsActiveComponent.class);
        if (active != null) m.put("active", active.isActive);

        long stored = 0, capacity = 0;
        List<EnergyComponent> energy = c.getAll(EnergyComponent.class);
        for (EnergyComponent e : energy) {
            stored += e.getEu();
            capacity += e.getCapacity();
        }
        if (!energy.isEmpty()) m.put("energy", Lua.map("stored", stored, "capacity", capacity, "unit", "EU"));

        CrafterComponent crafter = c.getNullable(CrafterComponent.class);
        if (crafter != null) {
            boolean running = crafter.hasActiveRecipe();
            m.put("progress", running ? crafter.getProgress() : 0);
            m.put("efficiency", Lua.map("ticks", crafter.getEfficiencyTicks(), "max", crafter.getMaxEfficiencyTicks()));
            m.put("recipeType", crafter.getBehavior().recipeType().getId().toString());
            m.put("maxEuPerTick", crafter.getBehavior().getMaxRecipeEu());
            if (running) {
                m.put("euPerTick", crafter.getCurrentRecipeEu());
                if (Lua.field(crafter, CrafterComponent.class, "activeRecipe") instanceof RecipeHolder<?> r) m.put("recipe", r.id().toString());
            }
            m.put("conflictingRecipes", crafter.matchesMultipleRecipes());
        }
        TemperatureComponent temp = c.getNullable(TemperatureComponent.class);
        if (temp != null) m.put("temperature", Lua.map("current", temp.getTemperature(), "max", temp.temperatureMax));
        FuelBurningComponent fuel = c.getNullable(FuelBurningComponent.class);
        if (fuel != null) m.put("fuel", Lua.map("burning", fuel.isBurning(), "remaining", fuel.getBurningProgress(), "maxEuPerTick", fuel.maxEuProduction));
        OverclockComponent overclock = c.getNullable(OverclockComponent.class);
        if (overclock != null) m.put("overclockTicks", overclock.getTicks());
        CasingComponent casing = c.getNullable(CasingComponent.class);
        if (casing != null) m.put("tier", casing.getCableTier().name);
        UpgradeComponent upgrade = c.getNullable(UpgradeComponent.class);
        if (upgrade != null) m.put("upgradeEuPerTick", upgrade.getAddMaxEUPerTick());
        OverdriveComponent overdrive = c.getNullable(OverdriveComponent.class);
        if (overdrive != null) m.put("overdrive", overdrive.shouldOverdrive());
        if (be instanceof MultiblockMachineBlockEntity multi) m.put("formed", multi.isShapeValid());
        return m;
    }

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getSlots(MachineBlockEntity be) {
        List<Object> items = new ArrayList<>(), fluids = new ArrayList<>();
        for (ConfigurableItemStack s : be.getInventory().getItemStacks()) {
            Map<String, Object> m = slot(s);
            if (!s.isEmpty()) m.put("item", Lua.item(s.toStack()));
            m.put("limit", s.getAdjustedCapacity());
            m.put("maxLimit", s.getMaxCapacity());
            m.put("lockedTo", s.getLockedInstance() == null || s.getLockedInstance() == Items.AIR ? null : Lua.toLua(s.getLockedInstance()));
            items.add(m);
        }
        for (ConfigurableFluidStack s : be.getInventory().getFluidStacks()) {
            Map<String, Object> m = slot(s);
            if (!s.isEmpty()) m.put("fluid", Lua.toLua(s.getResource().getObject()));
            m.put("capacity", s.getCapacity());
            m.put("lockedTo", s.getLockedInstance() == null || s.getLockedInstance() == Fluids.EMPTY ? null : Lua.toLua(s.getLockedInstance()));
            fluids.add(m);
        }
        return Lua.map("items", items, "fluids", fluids);
    }

    private static Map<String, Object> slot(AbstractConfigurableStack<?, ?> s) {
        return Lua.map("amount", s.getAmount(), "kind", s.canPipesInsert() ? "input" : s.canPipesExtract() ? "output" : "internal",
            "locked", s.isPlayerLocked(), "lockable", s.canPlayerLock());
    }

    // ---- On and off ----

    @LuaFunction(mainThread = true)
    public static boolean isEnabled(MachineBlockEntity be) {
        return !MachineSwitch.isOff(be);
    }

    @LuaFunction(mainThread = true)
    public static void setEnabled(MachineBlockEntity be, boolean on) throws LuaException {
        if (!on && be.components.getNullable(CrafterComponent.class) == null && be.components.getNullable(RedstoneControlComponent.class) == null) {
            throw new LuaException("This block can't be switched off");
        }
        if (!((Object) be instanceof MachineSwitch s)) throw new LuaException("Switching isn't available with this version of Modern Industrialization");
        s.ccmachines$setOff(!on);
        be.setChanged();
    }

    // ---- Output side and auto-output ----

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getOutput(MachineBlockEntity be) {
        OrientationComponent o = be.orientation;
        return Lua.map("facing", o.params.hasFacing ? o.facingDirection.getName() : null, "side", o.params.hasOutput ? o.outputDirection.getName() : null,
            "autoItems", o.params.hasExtractItems ? o.extractItems : null, "autoFluids", o.params.hasExtractFluids ? o.extractFluids : null);
    }

    /** {side="north", autoItems=true, autoFluids=false}; only what the table names is changed. */
    @LuaFunction(mainThread = true)
    public static void setOutput(MachineBlockEntity be, Map<?, ?> t) throws LuaException {
        OrientationComponent o = be.orientation;
        Direction side = t.get("side") == null ? null : Lua.side(Lua.string(t.get("side"), "side"));
        Boolean items = t.get("autoItems") == null ? null : Lua.bool(t.get("autoItems"), "autoItems");
        Boolean fluids = t.get("autoFluids") == null ? null : Lua.bool(t.get("autoFluids"), "autoFluids");
        if (side != null && !o.params.hasOutput) throw new LuaException("This machine has no output side");
        if (items != null && !o.params.hasExtractItems) throw new LuaException("This machine can't auto-output items");
        if (fluids != null && !o.params.hasExtractFluids) throw new LuaException("This machine can't auto-output fluids");
        if (side != null) {
            o.outputDirection = side;
            be.invalidateCapabilities();
        }
        if (items != null) o.extractItems = items;
        if (fluids != null) o.extractFluids = fluids;
        be.setChanged();
        be.sync();
    }

    // ---- Slot locks and limits ----

    private static <T> T get(List<T> list, int slot) throws LuaException {
        if (list.isEmpty()) throw new LuaException("This machine has no such slots");
        return list.get(Lua.between(slot, 1, list.size(), "Slot") - 1);
    }

    /** Locks an item slot to an item, or unlocks it when no item is given. */
    @LuaFunction(mainThread = true)
    public static Map<String, Object> lockItemSlot(MachineBlockEntity be, int slot, Optional<String> item) throws LuaException {
        ConfigurableItemStack s = get(be.getInventory().getItemStacks(), slot);
        return lock(be, s, item.isPresent() ? Lua.item(item.get()) : null);
    }

    @LuaFunction(mainThread = true)
    public static Map<String, Object> lockFluidSlot(MachineBlockEntity be, int slot, Optional<String> fluid) throws LuaException {
        ConfigurableFluidStack s = get(be.getInventory().getFluidStacks(), slot);
        return lock(be, s, fluid.isPresent() ? Lua.fluid(fluid.get()) : null);
    }

    private static <T> Map<String, Object> lock(MachineBlockEntity be, AbstractConfigurableStack<T, ?> s, T to) {
        if (!s.canPlayerLock()) return Lua.fail("That slot can't be locked");
        if (to == null) {
            if (s.isPlayerLocked()) s.togglePlayerLock();
        } else {
            if (s.isMachineLocked() && !s.isLockedTo(to)) return Lua.fail("The machine is using that slot for its current recipe");
            if (!s.playerLock(to, Simulation.ACT)) return Lua.fail("That slot holds something else");
        }
        be.setChanged();
        be.sync();
        return Lua.ok();
    }

    @LuaFunction(mainThread = true)
    public static void setItemSlotLimit(MachineBlockEntity be, int slot, int limit) throws LuaException {
        ConfigurableItemStack s = get(be.getInventory().getItemStacks(), slot);
        Lua.between(limit, 0, s.getMaxCapacity(), "Limit");
        while (s.getAdjustedCapacity() != limit) s.adjustCapacity(s.getAdjustedCapacity() < limit, Math.abs(s.getAdjustedCapacity() - limit) >= 8);
        be.setChanged();
    }

    // ---- Recipes ----

    private static CrafterComponent crafter(MachineBlockEntity be) throws LuaException {
        CrafterComponent c = be.components.getNullable(CrafterComponent.class);
        if (c == null) throw new LuaException("This machine doesn't use recipes");
        return c;
    }

    /** Recipes this machine can run, optionally only those whose id, inputs or outputs contain the text. At most 200. */
    @LuaFunction(mainThread = true)
    public static Map<String, Object> getRecipes(MachineBlockEntity be, Optional<String> search) throws LuaException {
        CrafterComponent c = crafter(be);
        String text = search.orElse("").toLowerCase(Locale.ROOT);
        List<Object> out = new ArrayList<>();
        int total = 0;
        List<RecipeHolder<MachineRecipe>> all = new ArrayList<>(c.getBehavior().recipeType().getRecipesWithCache((ServerLevel) be.getLevel()));
        all.sort(Comparator.comparing(r -> r.id().toString()));
        for (RecipeHolder<MachineRecipe> r : all) {
            if (!text.isEmpty() && !matches(r, text)) continue;
            if (total++ < MAX_RECIPES) out.add(recipe(r, c.getBehavior().getMaxRecipeEu()));
        }
        return Lua.map("total", total, "recipes", out);
    }

    private static boolean matches(RecipeHolder<MachineRecipe> r, String text) {
        if (r.id().toString().contains(text)) return true;
        MachineRecipe m = r.value();
        for (var o : m.itemOutputs) if (BuiltInRegistries.ITEM.getKey(o.variant().getItem()).toString().contains(text)) return true;
        for (var o : m.fluidOutputs) if (BuiltInRegistries.FLUID.getKey(o.fluid()).toString().contains(text)) return true;
        for (var i : m.itemInputs) for (var item : i.getInputItems()) if (BuiltInRegistries.ITEM.getKey(item).toString().contains(text)) return true;
        for (var i : m.fluidInputs) for (var f : i.getInputFluids()) if (BuiltInRegistries.FLUID.getKey(f).toString().contains(text)) return true;
        return false;
    }

    private static Map<String, Object> recipe(RecipeHolder<MachineRecipe> r, long maxEu) {
        MachineRecipe m = r.value();
        List<Object> inputs = new ArrayList<>(), outputs = new ArrayList<>();
        for (var i : m.itemInputs) inputs.add(Lua.map("items", Lua.toLua(i.getInputItems()), "count", i.amount(), "chance", i.probability()));
        for (var i : m.fluidInputs) inputs.add(Lua.map("fluids", Lua.toLua(i.getInputFluids()), "amount", i.amount(), "chance", i.probability()));
        for (var o : m.itemOutputs) outputs.add(Lua.map("item", Lua.toLua(o.variant().getItem()), "count", o.amount(), "chance", o.probability()));
        for (var o : m.fluidOutputs) outputs.add(Lua.map("fluid", Lua.toLua(o.fluid()), "amount", o.amount(), "chance", o.probability()));
        return Lua.map("id", r.id().toString(), "eu", m.eu, "duration", m.duration, "tooPowerful", m.eu > maxEu, "inputs", inputs, "outputs", outputs);
    }

    /** Locks the machine's slots to one recipe, like the recipe viewer's button. Existing locks are cleared first. */
    @LuaFunction(mainThread = true)
    public static Map<String, Object> lockRecipe(MachineBlockEntity be, String recipe) throws LuaException {
        CrafterComponent c = crafter(be);
        ServerLevel level = (ServerLevel) be.getLevel();
        ResourceLocation id = Lua.id(recipe);
        if (c.getBehavior().recipeType().getRecipesWithCache(level).stream().noneMatch(r -> r.id().equals(id))) {
            return Lua.fail("This machine has no recipe '" + recipe + "'");
        }
        unlockAll(c);
        c.lockRecipe(id, FakePlayerFactory.getMinecraft(level).getInventory());
        be.setChanged();
        be.sync();
        return Lua.ok();
    }

    @LuaFunction(mainThread = true)
    public static void unlockRecipe(MachineBlockEntity be) throws LuaException {
        unlockAll(crafter(be));
        be.setChanged();
        be.sync();
    }

    private static void unlockAll(CrafterComponent c) {
        List<AbstractConfigurableStack<?, ?>> slots = new ArrayList<>();
        slots.addAll(c.getInventory().getItemInputs());
        slots.addAll(c.getInventory().getItemOutputs());
        slots.addAll(c.getInventory().getFluidInputs());
        slots.addAll(c.getInventory().getFluidOutputs());
        for (var s : slots) if (s.isPlayerLocked()) s.togglePlayerLock();
    }

    // ---- Multiblocks ----

    /** The choices on the multiblock's shape panel, such as size or coil type. */
    @LuaFunction(mainThread = true)
    public static List<Object> getShapes(MultiblockMachineBlockEntity be) {
        List<Object> out = new ArrayList<>();
        ShapeSelection s = be.guiComponents.getNullable(ShapeSelection.class);
        if (s == null) return out;
        for (int i = 0; i < s.getParams().size(); i++) {
            out.add(Lua.map("options", Lua.toLua(s.getParams().get(i).translations()), "selected", s.behavior.getCurrentIndex(i) + 1));
        }
        return out;
    }

    @LuaFunction(mainThread = true)
    public static void setShape(MultiblockMachineBlockEntity be, int line, int option) throws LuaException {
        ShapeSelection s = be.guiComponents.getNullable(ShapeSelection.class);
        if (s == null) throw new LuaException("This multiblock has only one shape");
        ShapeSelection.LineInfo info = get(s.getParams(), line);
        Lua.between(option, 1, info.numValues(), "Option");
        int delta = option - 1 - s.behavior.getCurrentIndex(line - 1);
        for (int i = 0; i < Math.abs(delta); i++) s.behavior.handleClick(line - 1, Integer.signum(delta));
        be.setChanged();
        be.sync();
    }

    /** Heat, neutrons and power of every rod and fluid channel. */
    @LuaFunction(mainThread = true)
    public static Map<String, Object> getReactor(NuclearReactorMultiblockBlockEntity be) {
        if (!be.isShapeValid() || !(Lua.field(be, NuclearReactorMultiblockBlockEntity.class, "nuclearGrid") instanceof NuclearGrid grid)) {
            return Lua.map("formed", false);
        }
        Map<String, Object> out = Lua.map("formed", true, "width", grid.getSizeX(), "height", grid.getSizeY());
        NuclearEfficiencyHistoryComponent history = be.components.getNullable(NuclearEfficiencyHistoryComponent.class);
        if (history != null) {
            out.put("euPerTick", history.getAverage(NuclearEfficiencyHistoryComponent.Type.euProduction));
            out.put("fuelEuPerTick", history.getAverage(NuclearEfficiencyHistoryComponent.Type.euFuelConsumption));
        }
        double hottest = 0;
        List<Object> tiles = new ArrayList<>();
        for (int x = 0; x < grid.getSizeX(); x++) {
            for (int y = 0; y < grid.getSizeY(); y++) {
                NuclearTile t = grid.getNuclearTile(x, y);
                if (t == null) continue;
                hottest = Math.max(hottest, t.getTemperature());
                Map<String, Object> m = Lua.map("x", x + 1, "y", y + 1, "temperature", t.getTemperature(), "euPerTick", t.getMeanEuGeneration(),
                    "neutronsFast", t.getMeanNeutronFlux(NeutronType.FAST), "neutronsThermal", t.getMeanNeutronFlux(NeutronType.THERMAL),
                    "neutronsMade", t.getMeanNeutronGeneration(), "fluid", t.isFluid(), "amount", t.getVariantAmount());
                if (!t.getVariant().isBlank()) m.put("content", Lua.toLua(t.getVariant().getObject()));
                if (t instanceof net.minecraft.world.level.block.entity.BlockEntity hatch) m.put("pos", Lua.pos(hatch.getBlockPos()));
                tiles.add(m);
            }
        }
        out.put("hottest", hottest);
        out.put("tiles", tiles);
        return out;
    }
}
