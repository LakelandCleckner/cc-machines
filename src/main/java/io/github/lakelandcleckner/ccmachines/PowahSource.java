package io.github.lakelandcleckner.ccmachines;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.GenericPeripheral;
import dan200.computercraft.api.peripheral.PeripheralType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import owmii.powah.Powah;
import owmii.powah.api.PowahAPI;
import owmii.powah.api.SolidCoolantConfig;
import owmii.powah.block.Tier;
import owmii.powah.block.cable.CableTile;
import owmii.powah.block.ender.AbstractEnderTile;
import owmii.powah.block.ender.EnderNetwork;
import owmii.powah.block.energizing.EnergizingOrbTile;
import owmii.powah.block.energizing.EnergizingRecipe;
import owmii.powah.block.energizing.EnergizingRodTile;
import owmii.powah.block.furnator.FurnatorTile;
import owmii.powah.block.magmator.MagmatorTile;
import owmii.powah.block.reactor.ReactorPartTile;
import owmii.powah.block.reactor.ReactorTile;
import owmii.powah.block.solar.SolarTile;
import owmii.powah.block.thermo.ThermoTile;
import owmii.powah.lib.block.AbstractEnergyProvider;
import owmii.powah.lib.block.AbstractEnergyStorage;
import owmii.powah.lib.block.AbstractTileEntity;
import owmii.powah.lib.block.ITankHolder;
import owmii.powah.lib.logistics.Redstone;
import owmii.powah.lib.logistics.Transfer;
import owmii.powah.lib.logistics.energy.Energy;
import owmii.powah.lib.logistics.inventory.Inventory;
import owmii.powah.recipe.ReactorFuel;
import owmii.powah.recipe.Recipes;
import owmii.powah.util.Ticker;

import java.util.*;

/** Powah. A reactor answers at every one of its blocks, always for the whole reactor. */
public final class PowahSource implements GenericPeripheral {
    @Override
    public String id() {
        return CcMachines.MODID + ":powah";
    }

    @Override
    public PeripheralType getType() {
        return PeripheralType.ofAdditional("powah_machine");
    }

    /** The reactor for one of its outer blocks, everything else is itself. */
    private static AbstractTileEntity<?, ?> main(AbstractTileEntity<?, ?> be) {
        return be instanceof ReactorPartTile part ? part.core().<AbstractTileEntity<?, ?>>map(r -> r).orElse(be) : be;
    }

    private static boolean switchable(AbstractTileEntity<?, ?> be) {
        return be instanceof MachineSwitch && be instanceof AbstractEnergyStorage && !(be instanceof EnergizingRodTile);
    }

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getStatus(AbstractTileEntity<?, ?> target) {
        AbstractTileEntity<?, ?> be = main(target);
        Map<String, Object> m = Lua.status(be);
        if (be instanceof ReactorPartTile) {
            m.put("built", false);
            return m;
        }
        if (be.getVariant() instanceof Tier t) m.put("tier", t.name().toLowerCase(Locale.ROOT));
        boolean allowed = be.checkRedstone();
        m.put("allowed", allowed);
        if (switchable(be)) {
            m.put("enabled", !MachineSwitch.isOff(be));
            m.put("redstoneMode", redstoneName(be.getRedstoneMode()));
            m.put("redstoneSignal", be.getLevel().getBestNeighborSignal(be.getBlockPos()));
        }
        if (be instanceof AbstractEnergyStorage<?, ?> s && !(be instanceof CableTile)) {
            Energy e = s.getEnergy();
            m.put("energy", Lua.map("stored", e.getStored(), "capacity", e.getCapacity()));
        }
        Inventory inv = be.getInventory();
        if (!inv.isBlank()) {
            Map<Object, Object> slots = new LinkedHashMap<>();
            for (int i = 0; i < inv.getSlots(); i++) {
                Object item = Lua.item(inv.getStackInSlot(i));
                if (item != null) slots.put(i + 1, item);
            }
            m.put("items", slots);
        }
        if (be instanceof ITankHolder h) {
            var t = h.getTank();
            m.put("tank", Lua.map("fluid", Lua.fluid(t.getFluid()), "amount", t.getFluidAmount(), "capacity", t.getCapacity()));
        }
        if (be instanceof AbstractEnergyProvider<?> p) m.put("maxGeneration", p.getGeneration());
        boolean room = be instanceof AbstractEnergyStorage<?, ?> s && !s.getEnergy().isFull();

        // Powah leaves "burning" and "generating" as they were when redstone stops a generator, so both are checked here.
        if (be instanceof ReactorTile r) {
            boolean on = r.isRunning() && allowed;
            m.put("built", r.isBuilt());
            m.put("active", on);
            m.put("generation", on ? Math.max(0, (long) r.calcProduction()) : 0);
            m.put("fuelPerTick", on ? r.calcConsumption() : 0);
            m.put("temperature", r.temp.getTicks());
            m.put("fuel", ticker(r.fuel));
            m.put("carbon", ticker(r.carbon));
            m.put("redstone", ticker(r.redstone));
            m.put("solidCoolant", ticker(r.solidCoolant));
            m.put("saveFuel", r.isGenModeOn());
        } else if (be instanceof FurnatorTile f) {
            boolean on = f.isBurning() && allowed && room;
            m.put("active", on);
            m.put("generation", on ? f.getGeneration() : 0);
            m.put("fuel", ticker(f.getCarbon()));
        } else if (be instanceof MagmatorTile g) {
            boolean on = g.isBurning() && allowed && room;
            m.put("active", on);
            m.put("generation", on ? g.getGeneration() : 0);
        } else if (be instanceof ThermoTile t) {
            int heat = PowahAPI.getHeatSource(be.getLevel().getBlockState(be.getBlockPos().below()));
            boolean on = allowed && room && heat != 0 && !t.getTank().isEmpty() && t.generating > 0;
            m.put("active", on);
            m.put("generation", on ? t.generating : 0);
            m.put("heat", heat);
        } else if (be instanceof SolarTile s) {
            Level level = be.getLevel();
            boolean sky = s.canSeeSky() || s.hasLensOfEnder();
            boolean day = level.dimensionType().hasSkyLight() && level.getSkyDarken() < 4;
            boolean on = allowed && room && sky && day;
            m.put("active", on);
            m.put("generation", on ? s.getGeneration() : 0);
            m.put("canSeeSky", s.canSeeSky());
            m.put("lensOfEnder", s.hasLensOfEnder());
            m.put("daylight", day);
        } else if (be instanceof AbstractEnderTile<?> e) {
            m.put("channel", e.getChannel().get());
            m.put("maxChannels", e.getMaxChannels());
            m.put("owner", e.getOwner() == null ? null : e.getOwner().getName());
        } else if (be instanceof EnergizingRodTile r) {
            m.put("linked", r.hasOrb());
            if (r.hasOrb()) m.put("orb", Lua.pos(r.getOrbPos()));
        } else if (be instanceof EnergizingOrbTile o) {
            RecipeHolder<EnergizingRecipe> recipe = o.containRecipe() ? o.currRecipe() : null;
            Energy b = o.getBuffer();
            m.put("active", recipe != null && b.getStored() > 0);
            m.put("recipe", recipe == null ? null : recipe.id().toString());
            m.put("making", recipe == null ? null : Lua.item(recipe.value().getResultItem()));
            m.put("progress", b.getCapacity() > 0 ? (double) b.getStored() / b.getCapacity() : 0);
            m.put("energyNeeded", b.getCapacity());
            List<EnergizingRodTile> rods = rods(o);
            long stored = 0;
            for (EnergizingRodTile r : rods) stored += r.getEnergy().getStored();
            m.put("rods", rods.size());
            m.put("rodEnergy", stored);
        }
        return m;
    }

    private static List<EnergizingRodTile> rods(EnergizingOrbTile orb) {
        List<EnergizingRodTile> out = new ArrayList<>();
        int range = Powah.config().general.energizing_range;
        BlockPos p = orb.getBlockPos();
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-range, -range, -range), p.offset(range, range, range))) {
            if (orb.getLevel().isLoaded(q) && orb.getLevel().getBlockEntity(q) instanceof EnergizingRodTile r && p.equals(r.getOrbPos())) out.add(r);
        }
        return out;
    }

    private static Map<String, Object> ticker(Ticker t) {
        return Lua.map("amount", t.getTicks(), "max", t.getMax());
    }

    // ---- On, off and redstone ----

    private static AbstractTileEntity<?, ?> needSwitch(AbstractTileEntity<?, ?> target) throws LuaException {
        AbstractTileEntity<?, ?> be = main(target);
        if (be instanceof ReactorPartTile) throw new LuaException("This reactor isn't finished");
        if (!switchable(be)) throw new LuaException("This block has nothing to switch off");
        return be;
    }

    @LuaFunction(mainThread = true)
    public static boolean isEnabled(AbstractTileEntity<?, ?> be) {
        return !MachineSwitch.isOff(main(be));
    }

    @LuaFunction(mainThread = true)
    public static void setEnabled(AbstractTileEntity<?, ?> target, boolean on) throws LuaException {
        AbstractTileEntity<?, ?> be = needSwitch(target);
        ((MachineSwitch) be).ccmachines$setOff(!on);
        be.sync();
    }

    private static String redstoneName(Redstone r) {
        return r == Redstone.IGNORE ? "ignored" : r.name().toLowerCase(Locale.ROOT);
    }

    @LuaFunction(mainThread = true)
    public static String getRedstoneMode(AbstractTileEntity<?, ?> be) {
        return redstoneName(main(be).getRedstoneMode());
    }

    @LuaFunction(mainThread = true)
    public static void setRedstoneMode(AbstractTileEntity<?, ?> target, String mode) throws LuaException {
        AbstractTileEntity<?, ?> be = needSwitch(target);
        for (Redstone r : Redstone.values()) {
            if (redstoneName(r).equals(mode)) {
                be.setRedstoneMode(r);
                be.sync();
                return;
            }
        }
        throw new LuaException("Unknown redstone mode '" + mode + "', expected one of: ignored, on, off");
    }

    // ---- Sides ----

    private static AbstractEnergyStorage<?, ?> needSides(AbstractTileEntity<?, ?> target) throws LuaException {
        if (main(target) instanceof AbstractEnergyStorage<?, ?> s && s.getTransferType() != Transfer.NONE) return s;
        throw new LuaException("This block has no side settings");
    }

    private static boolean hasSide(AbstractEnergyStorage<?, ?> s, Direction d) {
        return s.isEnergyPresent(d) && !(s instanceof ReactorTile && d == Direction.DOWN);
    }

    /** Only the sides that can carry power. */
    @LuaFunction(mainThread = true)
    public static Map<String, Object> getSideModes(AbstractTileEntity<?, ?> be) throws LuaException {
        AbstractEnergyStorage<?, ?> s = needSides(be);
        Map<String, Object> m = new LinkedHashMap<>();
        for (Direction d : Direction.values()) if (hasSide(s, d)) m.put(d.getName(), Lua.enumName(s.getSideConfig().getType(d)));
        return m;
    }

    @LuaFunction(mainThread = true)
    public static List<String> getSideOptions(AbstractTileEntity<?, ?> be) throws LuaException {
        List<String> out = new ArrayList<>();
        for (Transfer t : options(needSides(be))) out.add(Lua.enumName(t));
        return out;
    }

    /** The ones a click in Powah's own screen goes through. */
    private static List<Transfer> options(AbstractEnergyStorage<?, ?> s) {
        Transfer all = s.getTransferType();
        return all == Transfer.ALL ? List.of(Transfer.values()) : List.of(all, Transfer.NONE);
    }

    @LuaFunction(mainThread = true)
    public static void setSideMode(AbstractTileEntity<?, ?> be, String side, String mode) throws LuaException {
        AbstractEnergyStorage<?, ?> s = needSides(be);
        Direction d = Lua.side(side);
        if (!hasSide(s, d)) throw new LuaException("No power goes through the " + side + " side of this block");
        s.getSideConfig().setType(d, Lua.parseEnum(options(s).toArray(new Transfer[0]), mode, "side mode"));
        s.sync();
    }

    // ---- Reactor ----

    /** Powah's own "Auto Mode": stop when the reactor's buffer is full, go on at 70%. */
    @LuaFunction(mainThread = true)
    public static void setSaveFuel(ReactorTile r, boolean on) throws LuaException {
        // Powah only looks at its "stopped, buffer full" flag while the mode is on, so switching it off then would stop the reactor for good.
        if (!on && r.isGenModeOn()) setGenerate(r);
        r.setGenModeOn(on);
    }

    @LuaFunction(value = "setSaveFuel", mainThread = true)
    public static void setSaveFuelPart(ReactorPartTile be, boolean on) throws LuaException {
        if (!(main(be) instanceof ReactorTile r)) throw new LuaException("This reactor isn't finished");
        setSaveFuel(r, on);
    }

    private static void setGenerate(ReactorTile r) throws LuaException {
        try {
            var f = ReactorTile.class.getDeclaredField("generate");
            f.setAccessible(true);
            f.setBoolean(r, true);
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new LuaException("Can't switch that on this version of Powah");
        }
    }

    // ---- Ender cells and gates ----

    /** Channels count from 0 here, as in Advanced Peripherals. Powah's screen shows them from 1. */
    @LuaFunction(mainThread = true)
    public static void setEnderChannel(AbstractEnderTile<?> e, int channel) throws LuaException {
        e.getChannel().set(Lua.between(channel, 0, e.getMaxChannels() - 1, "Channel"));
        e.sync();
    }

    @LuaFunction(mainThread = true)
    public static List<Object> getEnderChannels(AbstractEnderTile<?> e) {
        List<Object> out = new ArrayList<>();
        if (e.getOwner() == null || !(e.getLevel() instanceof ServerLevel level)) return out;
        EnderNetwork net = EnderNetwork.get(level);
        for (int i = 0; i < e.getMaxChannels(); i++) {
            Energy x = net.getEnergy(e.getOwner().getId(), i);
            out.add(Lua.map("channel", i, "stored", x.getStored(), "capacity", x.getCapacity()));
        }
        return out;
    }

    // ---- What goes in ----

    /** Everything Powah burns or cools with, as this pack has it set up. */
    @LuaFunction(mainThread = true)
    public static Map<String, Object> getFuels(AbstractTileEntity<?, ?> be) {
        List<Object> fuel = new ArrayList<>(), cold = new ArrayList<>(), coolant = new ArrayList<>(), hot = new ArrayList<>();
        for (Item i : BuiltInRegistries.ITEM) {
            ReactorFuel f = ReactorFuel.getFuel(i);
            if (f != null) fuel.add(Lua.map("name", Lua.toLua(i), "amount", f.fuelAmount(), "temperature", f.temperature()));
            SolidCoolantConfig c = PowahAPI.getSolidCoolant(i);
            if (c.amount() > 0 && c.temperature() < 2) cold.add(Lua.map("name", Lua.toLua(i), "amount", c.amount(), "temperature", c.temperature()));
        }
        for (Fluid f : BuiltInRegistries.FLUID) {
            if (!f.isSource(f.defaultFluidState())) continue;
            OptionalInt t = PowahAPI.getCoolant(f);
            if (t.isPresent()) coolant.add(Lua.map("name", Lua.toLua(f), "temperature", t.getAsInt()));
            int e = PowahAPI.getMagmaticFluidEnergyProduced(f);
            if (e > 0) hot.add(Lua.map("name", Lua.toLua(f), "energy", e));
        }
        return Lua.map("reactorFuel", fuel, "solidCoolant", cold, "coolant", coolant, "magmatorFuel", hot);
    }

    // ---- Energizing orb ----

    /** Recipes whose id, result or an ingredient contains the text, 200 at most. */
    @LuaFunction(mainThread = true)
    public static Map<String, Object> getRecipes(EnergizingOrbTile be, Optional<String> search) {
        String s = search.orElse("").toLowerCase(Locale.ROOT);
        List<Object> out = new ArrayList<>();
        int total = 0;
        List<RecipeHolder<EnergizingRecipe>> all = new ArrayList<>(be.getLevel().getRecipeManager().getAllRecipesFor(Recipes.ENERGIZING.get()));
        all.sort(Comparator.comparing(h -> h.id().toString()));
        for (RecipeHolder<EnergizingRecipe> h : all) {
            ItemStack result = h.value().getResultItem();
            Map<String, Map<String, Object>> in = new LinkedHashMap<>();
            boolean hit = s.isEmpty() || h.id().toString().contains(s) || matches(result, s);
            for (Ingredient i : h.value().getIngredients()) {
                List<Object> options = new ArrayList<>();
                for (ItemStack o : i.getItems()) {
                    hit |= matches(o, s);
                    if (options.size() < 32) options.add(BuiltInRegistries.ITEM.getKey(o.getItem()).toString());
                }
                Map<String, Object> e = in.get(options.toString());
                if (e == null) in.put(options.toString(), Lua.map("items", options, "count", 1));
                else e.put("count", (Integer) e.get("count") + 1);
            }
            if (!hit || result.isEmpty()) continue;
            total++;
            if (out.size() < 200) {
                out.add(Lua.map("id", h.id().toString(), "output", Lua.item(result), "energy", h.value().getScaledEnergy(), "inputs", new ArrayList<Object>(in.values())));
            }
        }
        return Lua.map("total", total, "recipes", out);
    }

    private static boolean matches(ItemStack stack, String s) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().contains(s) || stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains(s);
    }
}
