package io.github.lakelandcleckner.ccmachines;

import com.mojang.logging.LogUtils;
import dan200.computercraft.api.ComputerCraftAPI;
import dan200.computercraft.api.lua.GenericSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import org.slf4j.Logger;

import java.util.function.Supplier;

/** Gives ComputerCraft real control of machines from mods that have no CC support of their own. Server side only. */
@Mod(CcMachines.MODID)
public class CcMachines {
    public static final String MODID = "cc_machines";
    public static final Logger LOG = LogUtils.getLogger();

    public CcMachines(IEventBus modBus) {
        modBus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(CcMachines::registerAll));
    }

    private static void registerAll() {
        // Each source lives in its own class, which is only touched when its mod is present.
        register("enderio", () -> new EnderIoSource());
        register("modern_industrialization", () -> new MiSource());
        register("mob_grinding_utils", () -> new MobGrindingSource());
        register("ars_nouveau", () -> new ArsSource());
        register("mcjtylib", () -> new McJtySource());
        register("rftoolsutility", () -> new RfUtilitySource());
        register("rftoolsbuilder", () -> new RfBuilderSource());
        register("rftoolspower", () -> new RfPowerSource());
        register("rftoolsstorage", () -> new RfStorageSource());
        register("xnet", () -> new XNetSource());
        register("supplementaries", () -> new SupplementariesSource());
        register("powah", () -> new PowahSource());
    }

    private static boolean loaded(String mod) {
        return ModList.get().isLoaded(mod);
    }

    private static void register(String mod, Supplier<GenericSource> source) {
        if (!loaded(mod)) return;
        try {
            ComputerCraftAPI.registerGenericSource(source.get());
            LOG.info("ComputerCraft control enabled for {}", mod);
        } catch (Throwable t) {
            // A mod update that breaks one source must not take the server or the other sources down.
            LOG.error("Could not enable ComputerCraft control for {}", mod, t);
        }
    }
}
