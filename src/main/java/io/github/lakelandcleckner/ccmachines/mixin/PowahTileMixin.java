package io.github.lakelandcleckner.ccmachines.mixin;

import io.github.lakelandcleckner.ccmachines.MachineSwitch;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import owmii.powah.lib.block.AbstractTileEntity;

/** Off switch for Powah blocks: they all ask checkRedstone() before working. The flag is saved with the block. */
@Mixin(value = AbstractTileEntity.class, remap = false)
public abstract class PowahTileMixin implements MachineSwitch {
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

    @Inject(method = "checkRedstone", at = @At("HEAD"), cancellable = true, require = 0)
    private void ccmachines$switchedOff(CallbackInfoReturnable<Boolean> cir) {
        if (ccmachines$off) cir.setReturnValue(false);
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"), require = 0)
    private void ccmachines$save(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        if (ccmachines$off) tag.putBoolean(CCMACHINES$TAG, true);
    }

    @Inject(method = "loadAdditional", at = @At("TAIL"), require = 0)
    private void ccmachines$load(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        ccmachines$off = tag.getBoolean(CCMACHINES$TAG);
    }
}
