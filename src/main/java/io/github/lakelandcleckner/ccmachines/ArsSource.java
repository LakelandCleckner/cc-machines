package io.github.lakelandcleckner.ccmachines;

import com.hollingsworth.arsnouveau.api.recipe.CraftingManager;
import com.hollingsworth.arsnouveau.api.ritual.AbstractRitual;
import com.hollingsworth.arsnouveau.api.source.ISourceTile;
import com.hollingsworth.arsnouveau.client.container.StoredItemStack;
import com.hollingsworth.arsnouveau.common.block.tile.*;
import com.hollingsworth.arsnouveau.common.items.RitualTablet;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.GenericPeripheral;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.PeripheralType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.*;

/**
 * Ars Nouveau. Its on/off flags belong to redstone: whatever a script sets stays, and is saved, until a redstone
 * change next to the block sets it again.
 */
public final class ArsSource implements GenericPeripheral {
    @Override
    public String id() {
        return CcMachines.MODID + ":ars_nouveau";
    }

    @Override
    public PeripheralType getType() {
        return PeripheralType.ofAdditional("ars_nouveau");
    }

    // ---- Every block ----

    @LuaFunction(mainThread = true)
    public static Map<String, Object> getStatus(ModdedTile be) {
        Map<String, Object> m = Lua.status(be);
        Boolean off = off(be);
        if (off != null) m.put("enabled", !off);
        if (be instanceof ISourceTile s) m.put("source", Lua.map("stored", s.getSource(), "capacity", s.getMaxSource(), "transferRate", s.getTransferRate()));
        switch (be) {
            case RitualBrazierTile t -> m.put("ritual", ritual(t));
            case EnchantingApparatusTile t -> {
                m.put("crafting", t.isCrafting);
                m.put("item", Lua.item(t.getItem(0)));
                m.put("pedestals", Lua.toLua(t.getPedestalItems()));
            }
            case ImbuementTile t -> {
                m.put("crafting", t.draining);
                m.put("item", Lua.item(t.getStack()));
                m.put("pedestals", Lua.toLua(t.getPedestalItems()));
                var recipe = t.getRecipeNow();
                if (recipe != null) m.put("recipe", recipe.id().toString());
            }
            case WixieCauldronTile t -> {
                m.put("hasWixie", t.hasWixie());
                CraftingManager c = t.craftManager;
                if (c != null) m.put("craft", Lua.map("output", Lua.item(c.outputStack), "needed", Lua.toLua(c.neededItems), "done", c.isCraftCompleted()));
                m.put("needsPotionStorage", t.needsPotionStorage());
                m.put("inventories", Lua.toLua(t.getInventories()));
            }
            case DrygmyTile t -> {
                m.put("progress", (double) t.progress / Math.max(1, t.getMaxProgress()));
                m.put("bonus", t.bonus);
                m.put("needsSource", t.needsMana);
                m.put("animals", t.getNearbyEntities().size());
            }
            case WhirlisprigTile t -> {
                m.put("mood", t.moodScore);
                m.put("diversity", t.diversityScore);
                m.put("progressPoints", t.progress);
            }
            case PotionJarTile t -> {
                m.put("amount", t.getAmount());
                m.put("capacity", t.getMaxFill());
                m.put("locked", t.isLocked);
                List<Object> effects = new ArrayList<>();
                t.getData().getAllEffects().forEach(e -> effects.add(Lua.map("name", Lua.toLua(e.getEffect()), "level", e.getAmplifier() + 1, "duration", e.getDuration() / 20)));
                m.put("effects", effects);
            }
            case PotionMelderTile t -> {
                m.put("from", Lua.toLua(t.fromJars));
                m.put("to", Lua.pos(t.toPos));
            }
            case PotionDiffuserTile t -> {
                m.put("ticksLeft", t.ticksToConsume);
                m.put("jar", Lua.pos(t.boundPos));
            }
            case RelayTile t -> {
                m.put("from", Lua.pos(t.getFromPos()));
                m.put("to", Lua.pos(t.getToPos()));
                m.put("maxDistance", t.getMaxDistance());
            }
            case RotatingTurretTile t -> {
                turret(m, t);
                m.put("rotation", Lua.map("x", t.getRotationX(), "y", t.getRotationY()));
            }
            case TimerSpellTurretTile t -> {
                turret(m, t);
                m.put("interval", interval(t));
                m.put("locked", t.isLocked);
            }
            case BasicSpellTurretTile t -> turret(m, t);
            case RuneTile t -> {
                m.put("charged", t.isCharged);
                m.put("spell", t.spell == null ? null : t.spell.name());
            }
            case ItemDetectorTile t -> {
                m.put("target", Lua.pos(t.connectedPos));
                m.put("filter", Lua.item(t.filterStack));
                m.put("count", t.neededCount);
                m.put("inverted", t.inverted);
                m.put("powered", t.isPowered);
            }
            case SpellSensorTile t -> {
                m.put("duration", t.outputDuration);
                m.put("strength", t.outputStrength);
                m.put("range", t.listenRange);
                m.put("onResolve", t.isOnResolve);
            }
            case ScribesTile t -> {
                m.put("crafting", t.crafting);
                if (t.recipe != null) m.put("recipe", t.recipe.id().toString());
            }
            case MobJarTile t -> {
                Entity e = t.getEntity();
                if (e != null) m.put("mob", Lua.map("type", Lua.toLua(e.getType()), "name", e.getName().getString()));
            }
            default -> { }
        }
        return m;
    }

    // ---- On and off ----

    /** The block's own "switched off by redstone" flag, or null when it has none. */
    private static Boolean off(ModdedTile be) {
        return switch (be) {
            case RitualBrazierTile t -> t.isOff;
            case SummoningTile t -> t.isOff;
            case PotionDiffuserTile t -> t.isOff;
            case PotionMelderTile t -> t.isOff;
            case TimerSpellTurretTile t -> t.isOff;
            case RelayTile t -> t.disabled;
            case RuneTile t -> t.disabled;
            case SourcelinkTile t -> t.isDisabled;
            default -> null;
        };
    }

    @LuaFunction(mainThread = true)
    public static boolean isEnabled(ModdedTile be) {
        return !Boolean.TRUE.equals(off(be));
    }

    @LuaFunction(mainThread = true)
    public static void setEnabled(ModdedTile be, boolean on) throws LuaException {
        if (off(be) == null) throw new LuaException("This block can't be switched on and off");
        if (isEnabled(be) == on) return;
        switch (be) {
            case RitualBrazierTile t -> {
                t.isOff = !on;
                if (t.ritual != null) t.ritual.onStatusChanged(!on);
            }
            case SummoningTile t -> t.isOff = !on;
            case PotionDiffuserTile t -> t.isOff = !on;
            case PotionMelderTile t -> t.isOff = !on;
            case TimerSpellTurretTile t -> t.isOff = !on;
            case RelayTile t -> t.disabled = !on;
            case RuneTile t -> t.disabled = !on;
            case SourcelinkTile t -> t.isDisabled = !on;
            default -> { }
        }
        done(be);
    }

    private static void done(ModdedTile be) {
        be.setChanged();
        be.updateBlock();
    }

    // ---- Rituals ----

    private static Map<String, Object> ritual(RitualBrazierTile be) {
        AbstractRitual r = be.ritual;
        if (r == null) return null;
        return Lua.map("id", r.getRegistryName().toString(), "name", r.getName(), "running", r.isRunning(), "done", r.isDone(), "progress", r.getProgress(),
            "sourceCost", r.getSourceCost(), "needsSource", r.needsSourceNow(), "canStart", !r.isRunning() && be.canRitualStart(),
            "burned", Lua.toLua(r.getConsumedItems()));
    }

    @LuaFunction(mainThread = true)
    public static Map<String, Object> startRitual(RitualBrazierTile be) {
        if (be.ritual == null) return Lua.fail("There is no ritual in the brazier");
        if (be.ritual.isRunning()) return Lua.fail("The ritual is already running");
        if (!be.canRitualStart()) return Lua.fail("The ritual can't start yet");
        be.startRitual(null);
        done(be);
        return Lua.ok();
    }

    /** Puts one item from another inventory into the brazier: a ritual tablet, or something the loaded ritual burns. */
    @LuaFunction(mainThread = true)
    public static Map<String, Object> addItem(RitualBrazierTile be, IComputerAccess computer, String from, int slot) throws LuaException {
        IItemHandler inv = Items.inventory(computer, from);
        ItemStack stack = Items.peek(inv, slot, 1);
        if (stack.isEmpty()) return Lua.fail("That slot is empty");
        if (stack.getItem() instanceof RitualTablet tablet) {
            if (!be.canTakeAnotherRitual()) return Lua.fail("The brazier already holds a ritual that hasn't started");
            if (inv.extractItem(slot - 1, 1, false).isEmpty()) return Lua.fail("Could not take the item");
            be.setRitual(tablet.ritual.getRegistryName());
        } else {
            if (be.ritual == null) return Lua.fail("Put a ritual tablet in first");
            if (be.ritual.isRunning() || !be.ritual.canConsumeItem(stack)) return Lua.fail("The ritual doesn't take that item now");
            ItemStack taken = inv.extractItem(slot - 1, 1, false);
            if (taken.isEmpty()) return Lua.fail("Could not take the item");
            be.tryBurnStack(taken);
        }
        done(be);
        return Lua.ok();
    }

    // ---- Turrets ----

    private static void turret(Map<String, Object> m, BasicSpellTurretTile t) {
        var caster = t.getCapability(t, null);
        if (caster != null && !caster.getSpell().isEmpty()) {
            List<Object> glyphs = new ArrayList<>();
            caster.getSpell().serializeRecipe().forEach(g -> glyphs.add(g.toString()));
            m.put("spell", Lua.map("name", caster.getSpell().name(), "glyphs", glyphs, "sourceCost", t.getManaCost()));
        }
    }

    /** Casts once, for the normal source cost. A timer turret that is switched off won't cast. */
    @LuaFunction(mainThread = true)
    public static void cast(BasicSpellTurretTile be) throws LuaException {
        if (!isEnabled(be)) throw new LuaException("The turret is switched off");
        be.getBlockState().tick((net.minecraft.server.level.ServerLevel) be.getLevel(), be.getBlockPos(), be.getLevel().random);
    }

    private static int interval(TimerSpellTurretTile t) {
        return Lua.field(t, TimerSpellTurretTile.class, "ticksPerSignal") instanceof Integer i ? i : 0;
    }

    /** Time between casts, in ticks. */
    @LuaFunction(mainThread = true)
    public static void setInterval(TimerSpellTurretTile be, int ticks) throws LuaException {
        Lua.between(ticks, 1, 20 * 60 * 60, "Interval");
        be.addTime(ticks - interval(be));
        be.setChanged();
    }

    /** Same formula the turret uses when aimed with a dominion wand. */
    @LuaFunction(mainThread = true)
    public static void aimAt(RotatingTurretTile be, double x, double y, double z) {
        double dx = x - (be.getBlockPos().getX() + 0.5), dy = y - (be.getBlockPos().getY() + 0.5), dz = z - (be.getBlockPos().getZ() + 0.5);
        be.neededRotationX = (float) (Math.toDegrees(Math.atan2(dx, dz)) + 90);
        be.neededRotationY = (float) Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        done(be);
    }

    // ---- Sensors ----

    /** {count=64, inverted=false, filter="minecraft:diamond"}; an empty filter text counts everything. */
    @LuaFunction(mainThread = true)
    public static void setDetector(ItemDetectorTile be, Map<?, ?> t) throws LuaException {
        if (t.get("count") != null) be.neededCount = Lua.between(Lua.integer(t.get("count"), "count"), 0, Integer.MAX_VALUE, "count");
        if (t.get("inverted") != null) be.inverted = Lua.bool(t.get("inverted"), "inverted");
        if (t.get("filter") != null) {
            String f = Lua.string(t.get("filter"), "filter");
            be.setFilterStack(f.isEmpty() ? ItemStack.EMPTY : new ItemStack(Lua.item(f)));
        }
        done(be);
    }

    // ---- Storage lectern ----

    /** Everything in the lectern's linked storage, optionally filtered by text. */
    @LuaFunction(mainThread = true)
    public static List<Object> listItems(CraftingLecternTile be, Optional<String> search) {
        String text = search.orElse("").toLowerCase(Locale.ROOT);
        List<Object> out = new ArrayList<>();
        CraftingLecternTile main = main(be);
        main.updateItems();
        for (var e : main.getStacks(null).entrySet()) {
            ItemStack stack = e.getKey().getStack();
            Map<String, Object> m = Lua.item(stack);
            if (m == null || !(m.get("name") + " " + m.get("displayName")).toLowerCase(Locale.ROOT).contains(text)) continue;
            m.put("count", e.getValue());
            out.add(m);
        }
        return out;
    }

    private static CraftingLecternTile main(CraftingLecternTile be) {
        CraftingLecternTile main = be.getMainLectern();
        return main == null ? be : main;
    }

    /** Moves up to {@code count} of an item from the lectern's storage into another inventory; returns how many moved. */
    @LuaFunction(mainThread = true)
    public static int pushItem(CraftingLecternTile be, IComputerAccess computer, String to, String item, int count) throws LuaException {
        IItemHandler inv = Items.inventory(computer, to);
        Item wanted = Lua.item(item);
        CraftingLecternTile main = main(be);
        int moved = 0;
        for (StoredItemStack stored : List.copyOf(main.getStacks(null).keySet())) {
            while (stored.getStack().is(wanted) && moved < count) {
                ItemStack probe = stored.getStack().copyWithCount(Math.min(count - moved, stored.getStack().getMaxStackSize()));
                int fits = probe.getCount() - ItemHandlerHelper.insertItem(inv, probe, true).getCount();
                if (fits <= 0) return moved;
                StoredItemStack pulled = main.pullStack(stored, fits, null);
                if (pulled == null || pulled.getActualStack().isEmpty()) break;
                ItemStack got = pulled.getActualStack();
                ItemStack rest = ItemHandlerHelper.insertItem(inv, got, false);
                moved += got.getCount() - rest.getCount();
                if (!rest.isEmpty()) {
                    main.pushOrDrop(rest, null);
                    return moved;
                }
            }
        }
        return moved;
    }

    /** Moves items from a slot of another inventory into the lectern's storage; returns how many moved. */
    @LuaFunction(mainThread = true)
    public static int pullItem(CraftingLecternTile be, IComputerAccess computer, String from, int slot, Optional<Integer> count) throws LuaException {
        IItemHandler inv = Items.inventory(computer, from);
        CraftingLecternTile main = main(be);
        ItemStack stack = Items.peek(inv, slot, count.orElse(64));
        if (stack.isEmpty()) return 0;
        int fits = stack.getCount() - main.pushStack(stack.copy(), null, true).getCount();
        if (fits <= 0) return 0;
        ItemStack taken = inv.extractItem(slot - 1, fits, false);
        int n = taken.getCount();
        ItemStack rest = main.pushStack(taken, null);
        if (!rest.isEmpty()) {
            n -= rest.getCount();
            main.pushOrDrop(rest, null);
        }
        return n;
    }

    /** What the Scribe's Table still needs for the glyph it is making. */
    @LuaFunction(mainThread = true)
    public static List<Object> getNeeded(ScribesTile be) {
        List<Object> out = new ArrayList<>();
        if (be.recipe == null) return out;
        be.getRemainingRequired().forEach(i -> {
            List<Object> options = new ArrayList<>();
            for (ItemStack s : i.getItems()) options.add(BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
            out.add(options);
        });
        return out;
    }
}
