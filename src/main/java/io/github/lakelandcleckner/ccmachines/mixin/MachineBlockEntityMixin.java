package io.github.lakelandcleckner.ccmachines.mixin;

import aztech.modern_industrialization.machines.MachineBlockEntity;
import io.github.lakelandcleckner.ccmachines.MachineSwitch;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Holds the switched-off flag and saves it with the machine. */
@Mixin(value = MachineBlockEntity.class, remap = false)
public abstract class MachineBlockEntityMixin implements MachineSwitch {
    @Unique
    private static final String CCMACHINES$TAG = "cc_machines_off";
    @Unique
    private volatile boolean ccmachines$off;

    @Override
    public boolean ccmachines$isOff() {
        return ccmachines$off;
    }

    @Override
    public void ccmachines$setOff(boolean off) {
        ccmachines$off = off;
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"))
    private void ccmachines$save(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        if (ccmachines$off) tag.putBoolean(CCMACHINES$TAG, true);
    }

    @Inject(method = "loadAdditional", at = @At("TAIL"))
    private void ccmachines$load(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        ccmachines$off = tag.getBoolean(CCMACHINES$TAG);
    }
}
